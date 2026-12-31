"""STREAMING 1: Kafka → kiểm tra dữ liệu → HDFS Parquet.

Sự kiện hợp lệ được lưu trong events.
Sự kiện lỗi được lưu riêng trong events_rejected để kiểm tra lại.
"""
import os

from pyspark.sql.functions import (
    coalesce,
    col,
    concat_ws,
    current_timestamp,
    from_json,
    lit,
    sha2,
    to_timestamp,
)
from pyspark.sql.types import (
    IntegerType,
    LongType,
    StringType,
    StructField,
    StructType,
)

from runtime_config import (
    KAFKA_SERVERS,
    KAFKA_TOPIC,
    hdfs_path,
    spark_session,
)


# 1. SCHEMA MESSAGE JSON DO BACKEND GỬI
schema = StructType([
    StructField("userId", LongType(), True),
    StructField("productId", LongType(), True),
    StructField("eventType", StringType(), True),
    StructField("quantity", IntegerType(), True),
    StructField("timestamp", StringType(), True),
    StructField("eventId", StringType(), True),
    StructField("orderId", LongType(), True),
])


# 2. PARSE JSON VÀ TÁCH SỰ KIỆN HỢP LỆ / KHÔNG HỢP LỆ
def classify_events(kafka_df):
    parsed = (
        kafka_df
        .select(
            col("value").cast("string").alias("raw_value"),
            "topic",
            "partition",
            "offset",
            from_json(col("value").cast("string"), schema).alias("data"),
        )
        .select("raw_value", "topic", "partition", "offset", "data.*")
        .withColumn("event_time", to_timestamp(col("timestamp")))
    )

    # productId, quantity, thời gian và loại hành vi phải hợp lệ.
    # userId được phép null vì khách chưa đăng nhập vẫn có thể xem sản phẩm.
    valid = (
        (col("productId") > 0)
        & (col("quantity") > 0)
        & col("event_time").isNotNull()
        & (col("userId").isNull() | (col("userId") > 0))
        & col("eventType").isin(
            "VIEW", "ADD_TO_CART", "REMOVE_FROM_CART",
            "PURCHASE", "ORDER_CANCELLED",
        )
        & (
            col("eventId").isNull()
            | col("eventId").rlike(
                "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-"
                "[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
            )
        )
        & (
            ~col("eventType").isin("PURCHASE", "ORDER_CANCELLED")
            | col("eventId").isNull()
            | (col("orderId") > 0)
        )
    )

    # JSON lỗi có thể tạo giá trị null. Chuyển null thành false để không bỏ sót.
    valid = coalesce(valid, lit(False))

    accepted = (
        parsed
        .where(valid)
        .withColumn(
            "eventId",
            coalesce(
                col("eventId"),
                # Message cũ thiếu eventId: dùng vị trí Kafka làm mã ổn định.
                sha2(
                    concat_ws(":", col("topic"), col("partition"), col("offset")),
                    256,
                ),
            ),
        )
        .select(
            "userId", "productId", "eventType", "quantity",
            "event_time", "eventId", "orderId",
        )
    )

    rejected = (
        parsed
        .where(~valid)
        .select("raw_value", "topic", "partition", "offset")
        .withColumn("reason", lit("malformed_or_invalid_event"))
        .withColumn("received_at", current_timestamp())
    )

    return accepted, rejected


def main():
    # 3. KHỞI TẠO SPARK VÀ ĐỌC KAFKA LIÊN TỤC
    spark = spark_session("EcommerceKafkaToHDFS")
    spark.sparkContext.setLogLevel("WARN")

    source = (
        spark.readStream
        .format("kafka")
        .option("kafka.bootstrap.servers", KAFKA_SERVERS)
        .option("subscribe", KAFKA_TOPIC)
        .option(
            "startingOffsets",
            os.getenv("KAFKA_STARTING_OFFSETS", "earliest"),
        )
        .option("failOnDataLoss", "true")
        .load()
    )

    accepted, rejected = classify_events(source)

    # 4. GHI PARQUET VỚI CHECKPOINT RIÊNG CHO MỖI NHÁNH
    outputs = [
        (accepted, "events", "events"),
        (rejected, "events_rejected", "events-rejected"),
    ]

    for frame, folder, checkpoint in outputs:
        (
            frame.writeStream
            .format("parquet")
            .outputMode("append")
            .option("path", hdfs_path(spark, folder))
            .option(
                "checkpointLocation",
                hdfs_path(spark, f"checkpoints/{checkpoint}"),
            )
            .trigger(processingTime="10 seconds")
            .start()
        )

    # 5. GIỮ JOB CHẠY ĐỂ TIẾP TỤC NHẬN MESSAGE
    spark.streams.awaitAnyTermination()


if __name__ == "__main__":
    main()
