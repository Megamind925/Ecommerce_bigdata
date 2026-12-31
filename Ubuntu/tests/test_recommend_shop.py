import shutil
import tempfile
import uuid
from datetime import datetime, timedelta
from unittest.mock import patch

from recommend_shop import enough_data, run
from recommendation_store import RUN_COLUMNS, run_dataframe, run_row
from tests.spark_case import SparkCase

T0 = datetime(2026, 11, 1, 12, 0, 0)
EVENT_SCHEMA = (
    "userId long, productId long, eventType string, quantity int, "
    "event_time timestamp, eventId string, orderId long"
)


class RunStoreTests(SparkCase):
    def test_run_row_has_every_column_and_truncates_error(self):
        row = run_row("SHOP", "FAILED", T0, error_message="x" * 900)
        self.assertEqual(set(row), set(RUN_COLUMNS))
        self.assertEqual(len(row["error_message"]), 500)
        self.assertIsNotNone(row["finished_at"])

    def test_run_row_rejects_unknown_field(self):
        with self.assertRaises(ValueError):
            run_row("SHOP", "SUCCESS", T0, not_a_column=1)

    def test_run_dataframe_handles_nulls(self):
        df = run_dataframe(self.spark, run_row("SHOP", "SKIPPED", T0))
        self.assertEqual(df.count(), 1)
        self.assertEqual(df.columns, RUN_COLUMNS)
        self.assertEqual(dict(df.dtypes)["read_ms"], "bigint")


class ShopJobTests(SparkCase):
    def setUp(self):
        self.tmp = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.tmp, ignore_errors=True)

    def scores(self, pairs):
        return self.spark.createDataFrame([(u, i, 1.0) for u, i in pairs], "user int, item int, rating double")

    def test_enough_data(self):
        self.assertFalse(enough_data(self.scores([(1, 1), (1, 2)]), 1))
        four = self.scores([(1, 1), (1, 2), (2, 1), (2, 2)])
        self.assertFalse(enough_data(four, 10))
        self.assertTrue(enough_data(four, 4))

    def write_events(self):
        rows = []
        for user in range(1, 9):
            items = (1, 2, 3) if user <= 4 else (4, 5, 6)
            for item in items:
                rows.append((user, item, "VIEW", 1, T0 - timedelta(days=1), str(uuid.uuid4()), None))
        rows.append((None, 1, "VIEW", 1, T0, str(uuid.uuid4()), None))
        path = f"{self.tmp}/events"
        self.spark.createDataFrame(rows, EVENT_SCHEMA).write.parquet(path)
        return path

    def test_removed_carts_do_not_reach_training(self):
        path = self.write_events()
        self.spark.createDataFrame([
            (1, 99, "ADD_TO_CART", 1, T0 - timedelta(hours=2), str(uuid.uuid4()), None),
            (1, 99, "REMOVE_FROM_CART", 1, T0 - timedelta(hours=1), str(uuid.uuid4()), None),
        ], EVENT_SCHEMA).write.mode("append").parquet(path)
        with patch("recommend_shop.append_run"), patch("recommend_shop.publish_snapshots"),                 patch("recommend_shop.latest_dataset_config", return_value=None):
            row = run(self.spark, path, T0)
        self.assertEqual((row["status"], row["items"], row["interactions"]), ("SUCCESS", 6, 24))

    def test_missing_events_path_is_skipped(self):
        with patch("recommend_shop.append_run") as append, \
                patch("recommend_shop.latest_dataset_config", return_value=None):
            row = run(self.spark, f"{self.tmp}/does-not-exist", T0)
        self.assertEqual(row["status"], "SKIPPED")
        append.assert_called_once()

    def test_not_enough_data_is_skipped(self):
        path = f"{self.tmp}/few"
        self.spark.createDataFrame(
            [(1, 1, "VIEW", 1, T0, str(uuid.uuid4()), None)], EVENT_SCHEMA
        ).write.parquet(path)
        with patch("recommend_shop.append_run"), patch("recommend_shop.publish_snapshots") as publish, \
                patch("recommend_shop.latest_dataset_config", return_value=None):
            row = run(self.spark, path, T0)
        self.assertEqual(row["status"], "SKIPPED")
        publish.assert_not_called()

    def test_run_publishes_both_tables_together(self):
        with patch("recommend_shop.publish_snapshots") as publish, \
                patch("recommend_shop.append_run") as append, \
                patch("recommend_shop.latest_dataset_config", return_value=None):
            row = run(self.spark, self.write_events(), T0)
        self.assertEqual(row["status"], "SUCCESS")
        self.assertEqual(publish.call_count, 1)
        tables = dict(publish.call_args.args[1])
        self.assertEqual(list(tables), ["user_recommendations", "product_recommendations"])
        self.assertIn("generated_at", tables["user_recommendations"].columns)
        self.assertEqual(tables["user_recommendations"].where("rank_no > 20").count(), 0)
        self.assertEqual((row["users"], row["items"], row["interactions"]), (8, 6, 24))
        self.assertEqual(row["input_events"], 25)
        self.assertEqual(row["weight_purchase"], 5.0)
        self.assertIsNotNone(row["train_ms"])
        append.assert_called_once()

    def test_reads_legacy_files_without_event_id(self):
        # File Parquet ghi trước khi có eventId/orderId: không có hai cột này.
        legacy = [(u, i, "VIEW", 1, T0) for u in range(1, 9) for i in ((1, 2, 3) if u <= 4 else (4, 5, 6))]
        legacy.append((1, 1, "VIEW", 1, T0))  # xem lại lần hai: phải được tính, không bị gộp
        path = f"{self.tmp}/legacy"
        self.spark.createDataFrame(
            legacy, "userId long, productId long, eventType string, quantity int, event_time timestamp"
        ).write.parquet(path)
        with patch("recommend_shop.publish_snapshots"), patch("recommend_shop.append_run"), \
                patch("recommend_shop.latest_dataset_config", return_value=None):
            row = run(self.spark, path, T0)
        self.assertEqual(row["status"], "SUCCESS")
        self.assertEqual(row["input_events"], 25)
        self.assertEqual((row["users"], row["interactions"]), (8, 24))

    def test_run_uses_dataset_config(self):
        config = {"weights": {"VIEW": 1.0, "ADD_TO_CART": 2.0, "PURCHASE": 9.0, "ORDER_CANCELLED": -9.0}, "alpha": 15.0}
        with patch("recommend_shop.publish_snapshots"), patch("recommend_shop.append_run"), \
                patch("recommend_shop.latest_dataset_config", return_value=config):
            row = run(self.spark, self.write_events(), T0)
        self.assertEqual((row["weight_purchase"], row["alpha"]), (9.0, 15.0))
