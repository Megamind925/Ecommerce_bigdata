import shutil
import tempfile
from datetime import datetime, timedelta
from unittest.mock import patch

from pyspark.sql.functions import col, lit

from recommend_dataset import SPLIT_AT, main_with_path, run, similar_samples, split_by_time, test_truth
from recommendation_core import conversion_weights, interaction_scores, train_als
from tests.spark_case import SparkCase

SCHEMA = (
    "userId long, productId long, eventType string, quantity int, event_time timestamp, "
    "categoryId long, categoryCode string, brand string, price double"
)
BEFORE = SPLIT_AT - timedelta(days=3)
AFTER = SPLIT_AT + timedelta(days=2)


def dataset_rows():
    """30 user, 12 sản phẩm, hai nhóm gu; có sự kiện trước và sau ngày chia."""
    rows = []
    for user in range(1, 31):
        group = range(1, 7) if user <= 15 else range(7, 13)
        brand, category = ("samsung", "electronics.smartphone") if user <= 15 else ("lg", "appliances.tv")
        for item in group:
            rows.append((user, item, "VIEW", 1, BEFORE, 1, category, brand, 100.0))
        first = group[0]
        rows.append((user, first, "ADD_TO_CART", 1, BEFORE, 1, category, brand, 100.0))
        if user % 3 == 0:
            rows.append((user, first, "PURCHASE", 1, BEFORE, 1, category, brand, 100.0))
        rows.append((user, group[user % 6], "ADD_TO_CART", 1, AFTER, 1, category, brand, 100.0))
    return rows


class DatasetJobTests(SparkCase):
    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        cls.tmp = tempfile.mkdtemp()
        cls.events = cls.spark.createDataFrame(dataset_rows(), SCHEMA)
        cls.path = f"{cls.tmp}/processed"
        cls.events.write.parquet(cls.path)

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(cls.tmp, ignore_errors=True)
        super().tearDownClass()

    def test_split_by_time(self):
        train, test = split_by_time(self.events)
        self.assertEqual(train.where(col("event_time") >= lit(SPLIT_AT)).count(), 0)
        self.assertEqual(test.where(col("event_time") < lit(SPLIT_AT)).count(), 0)
        self.assertEqual(train.count() + test.count(), self.events.count())

    def test_split_boundary_is_utc_whatever_process_timezone(self):
        # Container chạy TZ=Asia/Ho_Chi_Minh; dataset dùng UTC nên 24/10 18:00 UTC vẫn thuộc tập huấn luyện.
        import os
        import time
        previous = os.environ.get("TZ")
        os.environ["TZ"] = "Asia/Ho_Chi_Minh"
        time.tzset()
        try:
            # Giống dataset_etl.py: event_time được Spark parse từ chuỗi theo session timezone UTC.
            events = self.spark.createDataFrame(
                [("2019-10-24 18:00:00",), ("2019-10-25 00:00:00",)], "t string"
            ).select(col("t").cast("timestamp").alias("event_time"))
            train, test = split_by_time(events)
            self.assertEqual((train.count(), test.count()), (1, 1))
        finally:
            if previous is None:
                os.environ.pop("TZ", None)
            else:
                os.environ["TZ"] = previous
            time.tzset()

    def test_truth_only_cart_or_purchase_and_known_users(self):
        _, test = split_by_time(self.events)
        extra = self.spark.createDataFrame(
            [(99, 1, "ADD_TO_CART", 1, AFTER, 1, "x", "y", 1.0), (1, 5, "VIEW", 1, AFTER, 1, "x", "y", 1.0)], SCHEMA
        )
        known = self.spark.createDataFrame([(u,) for u in range(1, 31)], "user int")
        truth = test_truth(test.unionByName(extra), known)
        self.assertEqual(truth.columns, ["user_id", "product_id"])
        self.assertEqual(truth.where("user_id = 99").count(), 0)
        self.assertEqual(truth.where("user_id = 1 and product_id = 5").count(), 0)
        self.assertEqual(truth.select("user_id").distinct().count(), 30)

    def test_similar_samples_columns(self):
        train, _ = split_by_time(self.events)
        scores = self.spark.createDataFrame(
            [(r[0], r[1], 1.0) for r in dataset_rows() if r[4] == BEFORE], "user int, item int, rating double"
        ).dropDuplicates(["user", "item"])
        model = train_als(scores)
        samples = similar_samples(model, train, top_products=2, n=2)
        self.assertEqual(set(samples.columns), {
            "product_id", "rank_no", "similar_product_id", "score",
            "product_brand", "product_category", "similar_brand", "similar_category", "generated_at",
        })
        self.assertEqual(samples.select("product_id").distinct().count(), 2)
        self.assertEqual(samples.where("product_brand is null or similar_category is null").count(), 0)

    def test_similar_samples_avoid_sort_aggregate_on_all_events(self):
        # first() trên chuỗi buộc Spark gộp bằng sắp xếp; trên 35 triệu dòng thì hết bộ nhớ.
        train, _ = split_by_time(self.events)
        scores = self.spark.createDataFrame(
            [(r[0], r[1], 1.0) for r in dataset_rows() if r[4] == BEFORE], "user int, item int, rating double"
        ).dropDuplicates(["user", "item"])
        samples = similar_samples(train_als(scores), train, top_products=2, n=2)
        plan = samples._jdf.queryExecution().executedPlan().toString()
        self.assertNotIn("SortAggregate", plan)

    def test_full_run_publishes_samples_and_metrics(self):
        with patch("recommend_dataset.publish_snapshots") as publish, patch("recommend_dataset.append_run") as append:
            row = run(self.spark, self.path, scale_run=False, max_users=100)
        self.assertEqual((row["pipeline"], row["status"]), ("DATASET", "SUCCESS"))
        self.assertEqual([name for name, _ in publish.call_args.args[1]], ["bigdata_similar_products"])
        self.assertGreater(row["view_purchase_rate"], 0)
        self.assertEqual(row["weight_view"], 1.0)
        self.assertEqual(row["alpha"], 40.0)
        self.assertIsNotNone(row["precision_at_10"])
        self.assertIsNotNone(row["write_ms"])
        append.assert_called_once()

    def test_scale_run_skips_samples_and_write(self):
        with patch("recommend_dataset.publish_snapshots") as publish, patch("recommend_dataset.append_run"):
            row = run(self.spark, self.path, scale_run=True, max_users=20)
        publish.assert_not_called()
        self.assertEqual((row["pipeline"], row["write_ms"]), ("SCALE", None))
        self.assertLessEqual(row["users"], 20)
        self.assertIsNotNone(row["precision_at_10"])
        self.assertIsNotNone(row["baseline_precision_at_10"])

    def test_users_are_sampled_before_scoring(self):
        # Tính điểm trên toàn bộ 3,3 triệu user làm Spark hết bộ nhớ; phải lấy mẫu trước.
        seen = []

        def spy(events, weights, **kwargs):
            seen.append(events.select("userId").distinct().count())
            return interaction_scores(events, weights, **kwargs)

        with patch("recommend_dataset.interaction_scores", side_effect=spy), \
                patch("recommend_dataset.publish_snapshots"), patch("recommend_dataset.append_run"):
            run(self.spark, self.path, scale_run=True, max_users=20)
        self.assertEqual(len(seen), 1)
        self.assertTrue(1 <= seen[0] <= 20, seen)

    def test_conversion_rates_use_the_sampled_users(self):
        # Gộp theo cặp (user, sản phẩm) trên toàn bộ tập huấn luyện cũng làm Spark hết bộ nhớ.
        seen = []

        def spy(events, **kwargs):
            seen.append(events.select("userId").distinct().count())
            return conversion_weights(events, **kwargs)

        with patch("recommend_dataset.conversion_weights", side_effect=spy), \
                patch("recommend_dataset.publish_snapshots"), patch("recommend_dataset.append_run"):
            run(self.spark, self.path, scale_run=True, max_users=20)
        self.assertEqual(len(seen), 1)
        self.assertTrue(1 <= seen[0] <= 20, seen)

    def test_missing_processed_dataset_message(self):
        with patch("recommend_dataset.append_run") as append:
            with self.assertRaises(SystemExit):
                main_with_path(self.spark, f"{self.tmp}/missing", scale_run=False)
        row = append.call_args.args[1]
        self.assertEqual(row["status"], "FAILED")
        self.assertIn("Chạy lệnh dataset trước", row["error_message"])
