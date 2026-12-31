"""SparkSession local dùng chung cho các test, không cần HDFS hay MySQL."""
import unittest

from pyspark.sql import SparkSession


class SparkCase(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.spark = (
            SparkSession.builder
            .master("local[1]")
            .appName(cls.__name__)
            .config("spark.sql.shuffle.partitions", "1")
            .config("spark.ui.enabled", "false")
            .config("spark.sql.session.timeZone", "UTC")
            .getOrCreate()
        )
        cls.spark.sparkContext.setLogLevel("ERROR")

    @classmethod
    def tearDownClass(cls):
        # Giữ session cho lớp test sau trong cùng tiến trình; JVM dừng khi tiến trình kết thúc.
        pass
