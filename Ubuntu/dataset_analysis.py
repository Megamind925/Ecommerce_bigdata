"""BATCH 2: Phân tích dataset đã ETL và lưu kết quả xuống HDFS.

Đọc dataset/processed/2019-Oct, tạo tổng quan, funnel và các bảng xếp hạng.
BATCH 3 sẽ đọc các kết quả này để đưa vào MySQL.
"""
from pyspark.sql.functions import (
    approx_count_distinct,
    coalesce,
    col,
    count,
    lit,
    max as spark_max,
    round as spark_round,
    struct,
    sum as spark_sum,
    when,
)

from runtime_config import hdfs_path, spark_session


def top_products(events):
    """Mỗi productId có đúng một dòng, dù hãng/danh mục thay đổi trong lịch sử."""
    return (
        events
        .groupBy("productId")
        .agg(
            # Lấy metadata ở thời điểm mới nhất, nhưng cộng toàn bộ lịch sử.
            spark_max(
                struct("event_time", "brand", "categoryCode")
            ).alias("_metadata"),
            spark_sum(
                when(col("eventType") == "VIEW", 1).otherwise(0)
            ).alias("views"),
            spark_sum(
                when(col("eventType") == "ADD_TO_CART", 1).otherwise(0)
            ).alias("carts"),
            spark_sum(
                when(col("eventType") == "PURCHASE", 1).otherwise(0)
            ).alias("purchases"),
        )
        .withColumn("brand", col("_metadata.brand"))
        .withColumn("categoryCode", col("_metadata.categoryCode"))
        .drop("_metadata")
        .orderBy(col("purchases").desc(), col("views").desc())
        .limit(50)
    )


def main():
    # 1. KHỞI TẠO SPARK VÀ ĐỌC PARQUET ĐÃ ETL
    spark = spark_session("EcommerceDatasetAnalysis", timezone="UTC")
    spark.sparkContext.setLogLevel("WARN")

    input_path = hdfs_path(spark, "dataset/processed/2019-Oct")
    output_base = hdfs_path(spark, "analytics/dataset_2019_oct")

    print("INPUT :", input_path)
    print("OUTPUT:", output_base)

    events = spark.read.parquet(input_path)
    print("\n===== SCHEMA =====")
    events.printSchema()

    # 2. TỔNG QUAN DATASET
    # approx_count_distinct đếm gần đúng số người, sản phẩm và danh mục khác nhau.
    overview = events.agg(
        count("*").alias("total_events"),
        approx_count_distinct("userId").alias("unique_users"),
        approx_count_distinct("productId").alias("unique_products"),
        approx_count_distinct("categoryId").alias("unique_categories"),
    )
    print("\n===== TỔNG QUAN DATASET =====")
    overview.show(truncate=False)

    # 3. SỐ LƯỢNG TỪNG LOẠI HÀNH VI
    event_summary = (
        events
        .groupBy("eventType")
        .count()
        .withColumnRenamed("count", "event_count")
        .orderBy(col("event_count").desc())
    )
    print("\n===== EVENT SUMMARY =====")
    event_summary.show(truncate=False)

    # 4. FUNNEL: VIEW → CART → PURCHASE
    # Tỷ lệ dưới đây so sánh số sự kiện, không ghép hành trình của từng người.
    funnel = (
        events
        .agg(
            spark_sum(
                when(col("eventType") == "VIEW", 1).otherwise(0)
            ).alias("views"),
            spark_sum(
                when(col("eventType") == "ADD_TO_CART", 1).otherwise(0)
            ).alias("carts"),
            spark_sum(
                when(col("eventType") == "PURCHASE", 1).otherwise(0)
            ).alias("purchases"),
        )
        .withColumn(
            "view_to_cart_rate",
            spark_round(
                when(col("views") > 0, col("carts") / col("views") * 100)
                .otherwise(0),
                2,
            ),
        )
        .withColumn(
            "cart_to_purchase_rate",
            spark_round(
                when(col("carts") > 0, col("purchases") / col("carts") * 100)
                .otherwise(0),
                2,
            ),
        )
        .withColumn(
            "view_to_purchase_rate",
            spark_round(
                when(col("views") > 0, col("purchases") / col("views") * 100)
                .otherwise(0),
                2,
            ),
        )
    )
    print("\n===== FUNNEL =====")
    funnel.show(truncate=False)

    # 5. TOP 20 HÃNG
    valid_brand_events = events.filter(
        col("brand").isNotNull() & (col("brand") != "")
    )
    top_brands = (
        valid_brand_events
        .groupBy("brand")
        .agg(
            spark_sum(
                when(col("eventType") == "VIEW", 1).otherwise(0)
            ).alias("views"),
            spark_sum(
                when(col("eventType") == "ADD_TO_CART", 1).otherwise(0)
            ).alias("carts"),
            spark_sum(
                when(col("eventType") == "PURCHASE", 1).otherwise(0)
            ).alias("purchases"),
            spark_sum(
                when(col("eventType") == "PURCHASE", col("price")).otherwise(0)
            ).alias("purchase_revenue"),
        )
        .orderBy(col("purchases").desc(), col("views").desc())
        .limit(20)
    )
    print("\n===== TOP 20 BRAND =====")
    top_brands.show(20, truncate=False)

    # 6. TOP 20 DANH MỤC
    category_events = events.withColumn(
        "category",
        coalesce(
            col("categoryCode"),
            col("categoryId").cast("string"),
            lit("UNKNOWN"),
        ),
    )
    top_categories = (
        category_events
        .groupBy("category")
        .agg(
            spark_sum(
                when(col("eventType") == "VIEW", 1).otherwise(0)
            ).alias("views"),
            spark_sum(
                when(col("eventType") == "ADD_TO_CART", 1).otherwise(0)
            ).alias("carts"),
            spark_sum(
                when(col("eventType") == "PURCHASE", 1).otherwise(0)
            ).alias("purchases"),
        )
        .orderBy(col("purchases").desc(), col("views").desc())
        .limit(20)
    )
    print("\n===== TOP 20 CATEGORY =====")
    top_categories.show(20, truncate=False)

    # 7. TOP 50 SẢN PHẨM
    product_summary = top_products(events)
    print("\n===== TOP 50 PRODUCT =====")
    product_summary.show(20, truncate=False)

    # 8. GHI SÁU KẾT QUẢ XUỐNG HDFS
    # Chạy lại batch sẽ thay kết quả phân tích dataset trước đó.
    overview.write.mode("overwrite").parquet(f"{output_base}/overview")
    event_summary.write.mode("overwrite").parquet(f"{output_base}/event_summary")
    funnel.write.mode("overwrite").parquet(f"{output_base}/funnel")
    top_brands.write.mode("overwrite").parquet(f"{output_base}/top_brands")
    top_categories.write.mode("overwrite").parquet(f"{output_base}/top_categories")
    product_summary.write.mode("overwrite").parquet(f"{output_base}/top_products")

    print("\nPHÂN TÍCH DATASET HOÀN THÀNH")
    print(output_base)
    spark.stop()


if __name__ == "__main__":
    main()
