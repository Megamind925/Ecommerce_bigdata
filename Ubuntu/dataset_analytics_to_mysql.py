"""BATCH 3: Đọc kết quả phân tích HDFS và công bố sáu bảng MySQL.

File mysql_snapshot.py phụ trách ghi bảng tạm rồi đổi tên đồng thời.
Nếu ghi lỗi, dashboard vẫn đọc được bộ kết quả MySQL trước đó.
"""
from pyspark.sql.functions import current_timestamp, lit

from mysql_snapshot import publish_snapshots
from runtime_config import hdfs_path, spark_session


def main():
    # 1. KHỞI TẠO SPARK VÀ XÁC ĐỊNH THƯ MỤC KẾT QUẢ
    spark = spark_session("DatasetAnalyticsToMySQL", timezone="UTC")
    spark.sparkContext.setLogLevel("WARN")

    analytics_base = hdfs_path(spark, "analytics/dataset_2019_oct")
    print("HDFS Analytics:", analytics_base)

    # 2. ĐỌC TỔNG QUAN
    overview = (
        spark.read.parquet(f"{analytics_base}/overview")
        .withColumn("id", lit(1))
        .withColumn("updated_at", current_timestamp())
        .select(
            "id", "total_events", "unique_users",
            "unique_products", "unique_categories", "updated_at",
        )
    )

    # 3. ĐỌC SỐ LƯỢNG TỪNG LOẠI HÀNH VI
    event_summary = (
        spark.read.parquet(f"{analytics_base}/event_summary")
        .withColumnRenamed("eventType", "event_type")
        .withColumn("updated_at", current_timestamp())
        .select("event_type", "event_count", "updated_at")
    )

    # 4. ĐỌC FUNNEL
    funnel = (
        spark.read.parquet(f"{analytics_base}/funnel")
        .withColumn("id", lit(1))
        .withColumn("updated_at", current_timestamp())
        .select(
            "id", "views", "carts", "purchases",
            "view_to_cart_rate", "cart_to_purchase_rate",
            "view_to_purchase_rate", "updated_at",
        )
    )

    # 5. ĐỌC TOP HÃNG VÀ DANH MỤC
    top_brands = (
        spark.read.parquet(f"{analytics_base}/top_brands")
        .withColumn("updated_at", current_timestamp())
        .select(
            "brand", "views", "carts", "purchases",
            "purchase_revenue", "updated_at",
        )
    )
    top_categories = (
        spark.read.parquet(f"{analytics_base}/top_categories")
        .withColumn("updated_at", current_timestamp())
        .select("category", "views", "carts", "purchases", "updated_at")
    )

    # 6. ĐỌC TOP SẢN PHẨM VÀ ĐỔI TÊN CỘT THEO MYSQL
    top_products = (
        spark.read.parquet(f"{analytics_base}/top_products")
        .withColumnRenamed("productId", "product_id")
        .withColumnRenamed("categoryCode", "category_code")
        .withColumn("updated_at", current_timestamp())
        .select(
            "product_id", "brand", "category_code",
            "views", "carts", "purchases", "updated_at",
        )
    )

    # 7. GHÉP DATAFRAME VỚI TÊN BẢNG ĐÍCH
    tables = [
        ("bigdata_overview", overview),
        ("bigdata_event_summary", event_summary),
        ("bigdata_funnel", funnel),
        ("bigdata_top_brands", top_brands),
        ("bigdata_top_categories", top_categories),
        ("bigdata_top_products", top_products),
    ]

    for table_name, dataframe in tables:
        print(f"\n===== {table_name} =====")
        dataframe.show(20, truncate=False)

    # 8. GHI BẢNG TẠM, SAU ĐÓ CÔNG BỐ CẢ SÁU BẢNG MỘT LẦN
    publish_snapshots(spark, tables)

    print("\nDATASET ANALYTICS → MYSQL HOÀN TẤT")
    spark.stop()


if __name__ == "__main__":
    main()
