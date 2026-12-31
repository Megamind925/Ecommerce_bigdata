"""BATCH: Huấn luyện ALS trên sự kiện của shop và công bố gợi ý vào MySQL.

Đầu vào: HDFS /bigdata/ecommerce/events (do kafka_to_hdfs.py ghi)
Đầu ra: user_recommendations, product_recommendations và một dòng recommendation_runs.
Chạy một lần rồi thoát; run_analytics.sh recommend-loop lặp lại theo chu kỳ.
"""
import os
import sys
from datetime import datetime

from pyspark.errors import AnalysisException
from pyspark.sql.functions import countDistinct, lit

from analytics_streaming_to_mysql import EVENT_SCHEMA
from mysql_snapshot import publish_snapshots
from recommendation_core import (
    ALS_PARAMS,
    DEFAULT_WEIGHTS,
    StageTimer,
    clean_shop_events,
    drop_out_of_range_ids,
    drop_removed_carts,
    interaction_scores,
    similar_items,
    top_n_for_users,
    train_als,
)
from recommendation_store import append_run, latest_dataset_config, run_row
from runtime_config import hdfs_path, spark_session

TOP_N = 20
DEFAULT_ALPHA = 40.0


def enough_data(scores, min_interactions):
    """ALS cần ít nhất 2 user, 2 sản phẩm và đủ số cặp tương tác."""
    row = scores.agg(countDistinct("user").alias("users"), countDistinct("item").alias("items")).first()
    return row.users >= 2 and row.items >= 2 and scores.count() >= min_interactions


def _config_fields(weights, alpha):
    return dict(
        weight_view=weights["VIEW"],
        weight_cart=weights["ADD_TO_CART"],
        weight_purchase=weights["PURCHASE"],
        weight_cancel=weights["ORDER_CANCELLED"],
        alpha=alpha,
        rank_param=ALS_PARAMS["rank"],
        reg_param=ALS_PARAMS["regParam"],
    )


def run(spark, events_path, now):
    started = datetime.now()
    timer = StageTimer()
    min_interactions = int(os.getenv("ALS_SHOP_MIN_INTERACTIONS", "10"))
    exact_max_items = int(os.getenv("ALS_SHOP_EXACT_MAX_ITEMS", "5000"))
    half_life_days = float(os.getenv("ALS_HALF_LIFE_DAYS", "30"))

    # 1. CẤU HÌNH: trọng số và alpha từ lần chạy dataset gần nhất, nếu có
    config = latest_dataset_config(spark) or {"weights": DEFAULT_WEIGHTS, "alpha": DEFAULT_ALPHA}
    config_fields = _config_fields(config["weights"], config["alpha"])

    def finish(status, **fields):
        row = run_row("SHOP", status, started, **config_fields, **fields)
        append_run(spark, row)
        print(f"recommend_shop: {status} {fields.get('error_message') or ''}".strip())
        return row

    # 2. ĐỌC SỰ KIỆN VÀ TÍNH ĐIỂM QUAN TÂM
    # Schema cố định: file Parquet cũ thiếu eventId/orderId sẽ nhận giá trị null.
    try:
        raw = spark.read.schema(EVENT_SCHEMA).parquet(events_path)
    except AnalysisException as error:
        if "PATH_NOT_FOUND" in str(error) or "Path does not exist" in str(error):
            return finish("SKIPPED", error_message="Chưa có sự kiện nào trên HDFS.")
        raise

    with timer.stage("read"):
        input_events = raw.count()
        partitions = raw.rdd.getNumPartitions()
        events, dropped = drop_out_of_range_ids(clean_shop_events(raw))
        if dropped:
            print(f"recommend_shop: bỏ {dropped} sự kiện có ID vượt int32")
        scores = interaction_scores(
            drop_removed_carts(events), config["weights"], now=now, half_life_days=half_life_days
        ).cache()
        interactions = scores.count()
        sizes = scores.agg(countDistinct("user").alias("users"), countDistinct("item").alias("items")).first()

    size_fields = dict(
        input_events=input_events,
        interactions=interactions,
        users=sizes.users,
        items=sizes.items,
        partitions=partitions,
        read_ms=timer.ms["read"],
    )

    # 3. KIỂM TRA ĐỦ DỮ LIỆU; nếu chưa đủ thì giữ nguyên gợi ý cũ
    if not enough_data(scores, min_interactions):
        return finish("SKIPPED", error_message="Chưa đủ dữ liệu để huấn luyện.", **size_fields)

    # 4. HUẤN LUYỆN ALS
    with timer.stage("train"):
        model = train_als(scores, alpha=config["alpha"])
        model.itemFactors.count()

    # 5-6. TOP-N CHO USER VÀ SẢN PHẨM TƯƠNG TỰ
    generated_at = lit(now).cast("timestamp")
    with timer.stage("recommend"):
        user_recs = top_n_for_users(model, TOP_N).withColumn("generated_at", generated_at).cache()
        product_recs = (
            similar_items(model, TOP_N, exact_max_items=exact_max_items)
            .withColumn("generated_at", generated_at)
            .cache()
        )
        user_recs.count()
        product_recs.count()

    # 7. CÔNG BỐ HAI BẢNG TRONG CÙNG MỘT LẦN ĐỔI TÊN
    with timer.stage("write"):
        publish_snapshots(spark, [
            ("user_recommendations", user_recs),
            ("product_recommendations", product_recs),
        ])

    # 8. GHI LỊCH SỬ
    return finish(
        "SUCCESS",
        train_ms=timer.ms["train"],
        recommend_ms=timer.ms["recommend"],
        write_ms=timer.ms["write"],
        **size_fields,
    )


def main():
    spark = spark_session("EcommerceRecommendShop")
    spark.sparkContext.setLogLevel("WARN")
    started = datetime.now()
    try:
        run(spark, hdfs_path(spark, "events"), datetime.now())
    except Exception as error:
        message = f"{type(error).__name__}: {error}"
        print(f"recommend_shop: FAILED {message}", file=sys.stderr)
        try:
            append_run(spark, run_row("SHOP", "FAILED", started, error_message=message))
        except Exception as store_error:
            print(f"recommend_shop: không ghi được lịch sử: {store_error}", file=sys.stderr)
        sys.exit(1)
    finally:
        spark.stop()


if __name__ == "__main__":
    main()
