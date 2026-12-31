"""Cấu hình kết nối dùng chung cho các bài Spark.

Docker Compose truyền các biến môi trường vào container.
Các job dùng chung file này để kết nối cùng Kafka, HDFS và MySQL.
"""
import os

from pyspark.sql import SparkSession


# 1. THÔNG TIN KẾT NỐI
# Giá trị phía sau os.getenv là mặc định khi chạy ngoài Docker.
MYSQL_URL = os.getenv(
    "MYSQL_JDBC_URL",
    "jdbc:mysql://localhost:3307/ecommerce_bigdata"
    "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Ho_Chi_Minh",
)
MYSQL_USER = os.getenv("MYSQL_USER", "spark_user")
MYSQL_PASSWORD = os.getenv("MYSQL_PASSWORD", "spark123")

KAFKA_SERVERS = os.getenv("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092")
KAFKA_TOPIC = os.getenv("KAFKA_TOPIC", "ecommerce-events")


# 2. KHỞI TẠO SPARK
def spark_session(name, timezone="Asia/Ho_Chi_Minh"):
    builder = (
        SparkSession.builder
        .appName(name)
        .config("spark.sql.session.timeZone", timezone)
    )

    # Trong Docker, HDFS_DEFAULT_FS trỏ đến hdfs://namenode:9000.
    if os.getenv("HDFS_DEFAULT_FS"):
        builder = builder.config(
            "spark.hadoop.fs.defaultFS",
            os.environ["HDFS_DEFAULT_FS"],
        )

    builder = builder.config(
        "spark.hadoop.dfs.client.use.datanode.hostname",
        "true",
    )
    builder = builder.config(
        "spark.hadoop.dfs.replication",
        os.getenv("HDFS_REPLICATION", "1"),
    )
    return builder.getOrCreate()


# 3. TẠO ĐƯỜNG DẪN HDFS
def hdfs_path(spark, suffix):
    """Ví dụ: hdfs_path(spark, "events") trả về thư mục sự kiện trên HDFS."""
    default_fs = (
        spark.sparkContext
        ._jsc.hadoopConfiguration()
        .get("fs.defaultFS")
    )
    base = os.getenv("HDFS_BASE_PATH", "/bigdata/ecommerce").strip("/")

    return f"{default_fs.rstrip('/')}/{base}/{suffix.lstrip('/')}"
