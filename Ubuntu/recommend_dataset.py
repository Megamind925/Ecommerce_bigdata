"""BATCH: Đánh giá ALS trên dataset 2019-Oct và đo hiệu năng xử lý.

Đầu vào: HDFS /bigdata/ecommerce/dataset/processed/2019-Oct (do dataset_etl.py ghi)
Đầu ra: một dòng recommendation_runs (trọng số, precision@10, thời gian từng bước)
        và bảng mẫu bigdata_similar_products.
--scale-run: chỉ đo phần cốt lõi (pipeline = SCALE), không ghi bảng mẫu.
"""
import argparse
import os
import sys
from datetime import datetime

from pyspark.errors import AnalysisException
from pyspark.sql import Window
from pyspark.sql.functions import broadcast, col, count, countDistinct, desc, lit, rand, row_number

from mysql_snapshot import publish_snapshots
from recommendation_core import (
    ALS_PARAMS,
    StageTimer,
    conversion_weights,
    drop_out_of_range_ids,
    interaction_scores,
    k_core,
    popular_baseline,
    precision_at_k,
    sample_users,
    similar_items,
    top_n_for_users,
    train_als,
)
from recommendation_store import append_run, run_row
from runtime_config import hdfs_path, spark_session

SPLIT_AT = datetime(2019, 10, 25)
ALPHA = 40.0
K_CORE = 5
TOP_K = 10
MAX_TEST_USERS = 20000
MISSING_DATASET = "Không tìm thấy dataset đã xử lý trên HDFS. Chạy lệnh dataset trước."


# 1. CHIA THEO THỜI GIAN
def split_by_time(events):
    # Dùng chuỗi cast trong Spark (session UTC) thay vì datetime của Python: datetime naive
    # bị đổi theo TZ của tiến trình (Asia/Ho_Chi_Minh trong container) và lệch 7 giờ.
    before = col("event_time") < lit(SPLIT_AT.strftime("%Y-%m-%d %H:%M:%S")).cast("timestamp")
    return events.where(before), events.where(~before)


# 2. ĐÁP ÁN ĐÚNG CỦA TẬP KIỂM TRA
def test_truth(test_events, train_users, max_users=MAX_TEST_USERS, seed=42):
    """Sản phẩm user (có trong tập huấn luyện) thêm giỏ hoặc mua trong tuần kiểm tra."""
    truth = (
        test_events
        .where(col("eventType").isin("ADD_TO_CART", "PURCHASE"))
        .select(col("userId").alias("user_id"), col("productId").alias("product_id"))
        .distinct()
        .join(train_users.select(col("user").cast("long").alias("user_id")), "user_id")
    )
    chosen = truth.select("user_id").distinct().orderBy(rand(seed)).limit(max_users)
    return truth.join(chosen, "user_id").select("user_id", "product_id")


# 3. MẪU SẢN PHẨM TƯƠNG TỰ CHO DASHBOARD
def similar_samples(model, train_events, top_products=20, n=10):
    """Sản phẩm tương tự cho top_products sản phẩm phổ biến nhất có trong mô hình."""
    in_model = model.itemFactors.select(col("id").alias("item"))
    popular = (
        train_events
        .where(col("eventType").isin("ADD_TO_CART", "PURCHASE"))
        .groupBy(col("productId").cast("int").alias("item"))
        .agg(count("*").alias("n"))
        .join(in_model, "item")
        .orderBy(desc("n"), col("item"))
        .limit(top_products)
        .select("item")
    )
    pairs = similar_items(model, n, exact_max_items=sys.maxsize, query_items=popular).cache()

    # Hãng và danh mục chỉ cho khoảng top_products * (n + 1) sản phẩm cần hiển thị. Gộp
    # first() trên chuỗi cho cả 35 triệu dòng buộc Spark sắp xếp toàn bộ và hết bộ nhớ;
    # đếm theo bộ (sản phẩm, hãng, danh mục) thì gộp bằng bảng băm được.
    shown = (
        pairs.select(col("product_id").alias("productId"))
        .union(pairs.select(col("similar_product_id").alias("productId")))
        .distinct()
    )
    counted = (
        train_events.join(broadcast(shown), "productId")
        .groupBy("productId", "brand", "categoryCode")
        .agg(count("*").alias("n"))
    )
    most_common = Window.partitionBy("productId").orderBy(
        col("brand").isNull(), col("categoryCode").isNull(), desc("n")
    )
    meta = (
        counted.withColumn("pick", row_number().over(most_common))
        .where(col("pick") == 1)
        .select("productId", "brand", col("categoryCode").alias("category"))
    )
    source = meta.select(
        col("productId").alias("product_id"),
        col("brand").alias("product_brand"),
        col("category").alias("product_category"),
    )
    target = meta.select(
        col("productId").alias("similar_product_id"),
        col("brand").alias("similar_brand"),
        col("category").alias("similar_category"),
    )
    return (
        pairs
        .join(source, "product_id", "left")
        .join(target, "similar_product_id", "left")
        .withColumn("generated_at", lit(datetime.now()).cast("timestamp"))
        .select(
            "product_id", "rank_no", "similar_product_id", "score",
            "product_brand", "product_category", "similar_brand", "similar_category", "generated_at",
        )
    )


def run(spark, dataset_path, scale_run, max_users):
    started = datetime.now()
    timer = StageTimer()
    pipeline = "SCALE" if scale_run else "DATASET"
    max_weight = float(os.getenv("ALS_MAX_WEIGHT", "20"))

    # 4. ĐỌC DATASET, TÍNH TRỌNG SỐ CHUYỂN ĐỔI, LỌC VÀ LẤY MẪU
    try:
        raw = spark.read.parquet(dataset_path)
    except AnalysisException as error:
        if "PATH_NOT_FOUND" in str(error) or "Path does not exist" in str(error):
            raise FileNotFoundError(MISSING_DATASET) from error
        raise

    with timer.stage("read"):
        input_events = raw.count()
        partitions = raw.rdd.getNumPartitions()
        events, dropped = drop_out_of_range_ids(raw)
        if dropped:
            print(f"recommend_dataset: bỏ {dropped} sự kiện có ID vượt int32")
        train, test = split_by_time(events)
        train = train.cache()
        # Lấy mẫu user trước mọi phép gộp theo cặp (user, sản phẩm): làm trên toàn bộ
        # 3,3 triệu user thì Spark hết bộ nhớ. Tỷ lệ chuyển đổi được ước lượng trên mẫu.
        sampled = sample_users(train, max_users).cache()
        conversion = conversion_weights(sampled, max_weight=max_weight)
        weights = conversion["weights"]
        scores = k_core(interaction_scores(sampled, weights), k=K_CORE).cache()
        interactions = scores.count()
        sizes = scores.agg(countDistinct("user").alias("users"), countDistinct("item").alias("items")).first()

    # 5. HUẤN LUYỆN ALS (một cấu hình cố định)
    with timer.stage("train"):
        model = train_als(scores, alpha=ALPHA)
        model.itemFactors.count()

    # 6-7. PRECISION@10 CỦA ALS VÀ CỦA MỐC "PHỔ BIẾN NHẤT"
    with timer.stage("recommend"):
        truth = test_truth(test, scores.select("user").distinct()).cache()
        precision = baseline_precision = None
        if truth.limit(1).count():
            test_users = truth.select("user_id").distinct()
            recommended = top_n_for_users(
                model, TOP_K, users=test_users.select(col("user_id").cast("int").alias("user"))
            )
            precision = precision_at_k(recommended, truth, k=TOP_K)
            baseline_precision = precision_at_k(popular_baseline(train, test_users, k=TOP_K), truth, k=TOP_K)

    # 8. MẪU SẢN PHẨM TƯƠNG TỰ (bỏ qua khi đo khả năng mở rộng)
    write_ms = None
    if not scale_run:
        with timer.stage("write"):
            samples = similar_samples(model, train).cache()
            samples.count()
            publish_snapshots(spark, [("bigdata_similar_products", samples)])
        write_ms = timer.ms["write"]

    # 9. GHI LỊCH SỬ
    row = run_row(
        pipeline, "SUCCESS", started,
        input_events=input_events,
        interactions=interactions,
        users=sizes.users,
        items=sizes.items,
        partitions=partitions,
        read_ms=timer.ms["read"],
        train_ms=timer.ms["train"],
        recommend_ms=timer.ms["recommend"],
        write_ms=write_ms,
        weight_view=weights["VIEW"],
        weight_cart=weights["ADD_TO_CART"],
        weight_purchase=weights["PURCHASE"],
        weight_cancel=weights["ORDER_CANCELLED"],
        alpha=ALPHA,
        rank_param=ALS_PARAMS["rank"],
        reg_param=ALS_PARAMS["regParam"],
        view_purchase_rate=conversion["view_purchase_rate"],
        cart_purchase_rate=conversion["cart_purchase_rate"],
        precision_at_10=precision,
        baseline_precision_at_10=baseline_precision,
    )
    append_run(spark, row)
    print(f"recommend_dataset: {pipeline} SUCCESS users={sizes.users} precision@10={precision} baseline={baseline_precision}")
    return row


def main_with_path(spark, dataset_path, scale_run):
    started = datetime.now()
    pipeline = "SCALE" if scale_run else "DATASET"
    max_users = int(os.getenv("ALS_DATASET_MAX_USERS", "100000"))
    try:
        return run(spark, dataset_path, scale_run, max_users)
    except Exception as error:
        message = str(error) if isinstance(error, FileNotFoundError) else f"{type(error).__name__}: {error}"
        print(f"recommend_dataset: FAILED {message}", file=sys.stderr)
        try:
            append_run(spark, run_row(pipeline, "FAILED", started, error_message=message))
        except Exception as store_error:
            print(f"recommend_dataset: không ghi được lịch sử: {store_error}", file=sys.stderr)
        sys.exit(1)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--scale-run", action="store_true")
    args = parser.parse_args()

    # Timestamp của dataset gốc dùng UTC, giống dataset_etl.py.
    spark = spark_session("EcommerceRecommendDataset", timezone="UTC")
    spark.sparkContext.setLogLevel("WARN")
    try:
        main_with_path(spark, hdfs_path(spark, "dataset/processed/2019-Oct"), args.scale_run)
    finally:
        spark.stop()


if __name__ == "__main__":
    main()
