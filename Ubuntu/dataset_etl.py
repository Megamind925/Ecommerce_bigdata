"""BATCH 1: Làm sạch dataset 2019-Oct và ghi Parquet theo ngày.

Đầu vào: HDFS /bigdata/ecommerce/dataset/raw/2019-Oct.csv.gz
Đầu ra: HDFS /bigdata/ecommerce/dataset/processed/2019-Oct
"""
from pyspark.sql.functions import (
    col,
    lit,
    lower,
    substring,
    to_date,
    to_timestamp,
    trim,
    when,
)

from runtime_config import hdfs_path, spark_session


def main():
    # 1. KHỞI TẠO SPARK VÀ KHAI BÁO ĐƯỜNG DẪN
    # Timestamp của dataset gốc dùng UTC.
    spark = spark_session("EcommerceDatasetETL", timezone="UTC")
    spark.sparkContext.setLogLevel("WARN")

    input_path = hdfs_path(spark, "dataset/raw/2019-Oct.csv.gz")
    output_path = hdfs_path(spark, "dataset/processed/2019-Oct")

    print("INPUT :", input_path)
    print("OUTPUT:", output_path)

    # 2. ĐỌC CSV VÀ XEM DỮ LIỆU GỐC
    # Đọc chuỗi trước, sau đó mới chuyển từng cột sang kiểu dữ liệu cần dùng.
    raw_df = (
        spark.read
        .option("header", "true")
        .option("mode", "PERMISSIVE")
        .csv(input_path)
    )

    print("\n===== CÁC CỘT ĐỌC ĐƯỢC =====")
    print(raw_df.columns)
    print("\n===== 10 DÒNG RAW =====")
    raw_df.show(10, truncate=False)
    print("\n===== EVENT TYPE GỐC =====")
    raw_df.groupBy("event_type").count().show(truncate=False)

    # 3. CHUẨN HÓA TÊN HÀNH VI, ID, GIÁ VÀ THỜI GIAN
    clean_df = (
        raw_df
        .withColumn("event_type_clean", lower(trim(col("event_type"))))
        .withColumn("userId", col("user_id").cast("long"))
        .withColumn("productId", col("product_id").cast("long"))
        .withColumn("categoryId", col("category_id").cast("long"))
        .withColumn("price_clean", col("price").cast("double"))
        .withColumn(
            "event_time_parsed",
            # Ví dụ chuỗi gốc: 2019-10-01 00:00:00 UTC.
            to_timestamp(
                substring(col("event_time"), 1, 19),
                "yyyy-MM-dd HH:mm:ss",
            ),
        )
    )

    # 4. LỌC DỮ LIỆU VÀ CHUYỂN SANG SCHEMA CỦA HỆ THỐNG
    processed_df = (
        clean_df
        .filter(col("event_type_clean").isin("view", "cart", "purchase"))
        .filter(
            col("userId").isNotNull()
            & col("productId").isNotNull()
            & col("event_time_parsed").isNotNull()
        )
        .withColumn(
            "eventType",
            when(col("event_type_clean") == "view", "VIEW")
            .when(col("event_type_clean") == "cart", "ADD_TO_CART")
            .when(col("event_type_clean") == "purchase", "PURCHASE"),
        )
        # Dataset không có số lượng: mỗi dòng được tính là một hành vi.
        .withColumn("quantity", lit(1))
        .withColumn("event_date", to_date(col("event_time_parsed")))
        .withColumn("source", lit("KAGGLE_2019_OCT"))
        .select(
            "userId",
            "productId",
            "eventType",
            "quantity",
            col("event_time_parsed").alias("event_time"),
            "categoryId",
            col("category_code").alias("categoryCode"),
            "brand",
            col("price_clean").alias("price"),
            col("user_session").alias("userSession"),
            "event_date",
            "source",
        )
    )

    # 5. XEM KẾT QUẢ SAU ETL
    print("\n===== 10 DÒNG SAU ETL =====")
    processed_df.show(10, truncate=False)
    print("\n===== EVENT SAU ETL =====")
    processed_df.groupBy("eventType").count().show(truncate=False)

    # 6. GHI PARQUET, CHIA THƯ MỤC THEO NGÀY
    print("\n===== ĐANG GHI PARQUET =====")
    (
        processed_df.write
        .mode("overwrite")
        .partitionBy("event_date")
        .parquet(output_path)
    )

    print("\nETL HOÀN THÀNH")
    print(output_path)
    spark.stop()


if __name__ == "__main__":
    main()
