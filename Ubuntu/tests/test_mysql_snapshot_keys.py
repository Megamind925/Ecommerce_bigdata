from mysql_snapshot import key_columns, validate_snapshot
from tests.spark_case import SparkCase


class SnapshotKeyTests(SparkCase):
    def test_single_key_unchanged(self):
        self.assertEqual(key_columns("product_statistics"), ["product_id"])

    def test_composite_key_allows_repeated_first_column(self):
        df = self.spark.createDataFrame([(1, 1), (1, 2)], ["user_id", "rank_no"])
        validate_snapshot("user_recommendations", df)

    def test_composite_key_duplicate_rejected(self):
        df = self.spark.createDataFrame([(1, 1), (1, 1)], ["user_id", "rank_no"])
        with self.assertRaisesRegex(ValueError, "Duplicate snapshot key"):
            validate_snapshot("user_recommendations", df)

    def test_composite_key_null_rejected(self):
        df = self.spark.createDataFrame([(1, None)], "user_id long, rank_no int")
        with self.assertRaisesRegex(ValueError, "Null snapshot key"):
            validate_snapshot("user_recommendations", df)

    def test_unknown_table_rejected(self):
        with self.assertRaises(ValueError):
            key_columns("users")
