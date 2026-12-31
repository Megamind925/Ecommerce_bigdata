"""Đọc cấu hình và ghi lịch sử chạy của hệ thống khuyến nghị trong MySQL.

Bảng recommendation_runs do backend (Hibernate) tạo. Spark chỉ thêm dòng mới,
không ghi đè, nên dashboard xem được toàn bộ lịch sử huấn luyện.
"""
from datetime import datetime

from pyspark.sql.types import (
    DoubleType,
    IntegerType,
    LongType,
    StringType,
    StructField,
    StructType,
    TimestampType,
)

from runtime_config import MYSQL_PASSWORD, MYSQL_URL, MYSQL_USER


# 1. SCHEMA CỐ ĐỊNH CỦA MỘT DÒNG LỊCH SỬ (không gồm run_id tự tăng)
RUN_SCHEMA = StructType([
    StructField("pipeline", StringType()),
    StructField("status", StringType()),
    StructField("started_at", TimestampType()),
    StructField("finished_at", TimestampType()),
    StructField("error_message", StringType()),
    StructField("input_events", LongType()),
    StructField("interactions", LongType()),
    StructField("users", LongType()),
    StructField("items", LongType()),
    StructField("partitions", IntegerType()),
    StructField("read_ms", LongType()),
    StructField("train_ms", LongType()),
    StructField("recommend_ms", LongType()),
    StructField("write_ms", LongType()),
    StructField("weight_view", DoubleType()),
    StructField("weight_cart", DoubleType()),
    StructField("weight_purchase", DoubleType()),
    StructField("weight_cancel", DoubleType()),
    StructField("alpha", DoubleType()),
    StructField("rank_param", IntegerType()),
    StructField("reg_param", DoubleType()),
    StructField("view_purchase_rate", DoubleType()),
    StructField("cart_purchase_rate", DoubleType()),
    StructField("precision_at_10", DoubleType()),
    StructField("baseline_precision_at_10", DoubleType()),
])
RUN_COLUMNS = [field.name for field in RUN_SCHEMA.fields]
_JDBC = {
    "url": MYSQL_URL,
    "user": MYSQL_USER,
    "password": MYSQL_PASSWORD,
    "driver": "com.mysql.cj.jdbc.Driver",
}


# 2. TẠO DÒNG LỊCH SỬ
def run_row(pipeline, status, started_at, **fields):
    unknown = set(fields) - set(RUN_COLUMNS)
    if unknown:
        raise ValueError(f"Unknown run columns: {sorted(unknown)}")
    row = {name: None for name in RUN_COLUMNS}
    row.update(fields)
    row.update(pipeline=pipeline, status=status, started_at=started_at, finished_at=datetime.now())
    if row["error_message"]:
        row["error_message"] = str(row["error_message"])[:500]
    return row


def run_dataframe(spark, row):
    """Schema cố định để giá trị None không làm Spark đoán sai kiểu cột."""
    casts = {LongType: int, IntegerType: int, DoubleType: float}
    values = []
    for field in RUN_SCHEMA.fields:
        value = row[field.name]
        cast = casts.get(type(field.dataType))
        values.append(cast(value) if cast and value is not None else value)
    return spark.createDataFrame([tuple(values)], RUN_SCHEMA)


def append_run(spark, row):
    run_dataframe(spark, row).write.format("jdbc").options(dbtable="recommendation_runs", **_JDBC).mode("append").save()


# 3. CẤU HÌNH TỪ LẦN CHẠY DATASET GẦN NHẤT
def latest_dataset_config(spark):
    query = (
        "SELECT weight_view, weight_cart, weight_purchase, weight_cancel, alpha "
        "FROM recommendation_runs WHERE pipeline = 'DATASET' AND status = 'SUCCESS' "
        "ORDER BY run_id DESC LIMIT 1"
    )
    rows = spark.read.format("jdbc").options(query=query, **_JDBC).load().collect()
    if not rows:
        return None
    row = rows[0]
    return {
        "weights": {
            "VIEW": row.weight_view,
            "ADD_TO_CART": row.weight_cart,
            "PURCHASE": row.weight_purchase,
            "ORDER_CANCELLED": row.weight_cancel,
        },
        "alpha": row.alpha,
    }
