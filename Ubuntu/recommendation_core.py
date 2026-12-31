"""Hàm dùng chung cho hệ thống khuyến nghị ALS.

File này không có main(). Mỗi hàm nhận và trả về DataFrame nên kiểm thử được
mà không cần HDFS hay MySQL. Hai job recommend_shop.py và recommend_dataset.py
gọi các hàm ở đây theo cùng một thứ tự: làm sạch → tính điểm → huấn luyện → gợi ý.
"""
import math
import time
from contextlib import contextmanager

from pyspark.ml.evaluation import RankingEvaluator
from pyspark.ml.feature import BucketedRandomProjectionLSH
from pyspark.ml.linalg import Vectors, VectorUDT
from pyspark.ml.recommendation import ALS
from pyspark.sql import Window
from pyspark.sql.functions import (
    approx_count_distinct,
    array,
    coalesce,
    col,
    collect_list,
    count,
    desc,
    expr,
    greatest,
    least,
    lit,
    log1p,
    max as spark_max,
    pmod,
    posexplode,
    pow as spark_pow,
    rand,
    row_number,
    sort_array,
    struct,
    sum as spark_sum,
    udf,
    unix_timestamp,
    when,
    xxhash64,
)

# pyspark.ml.functions.array_to_vector cần pandas; UDF này tránh thêm thư viện đó.
_to_vector = udf(lambda values: Vectors.dense(values), VectorUDT())


# 1. TRỌNG SỐ HÀNH VI
# Mặc định khi chưa có lần chạy dataset thành công.
DEFAULT_WEIGHTS = {
    "VIEW": 1.0,
    "ADD_TO_CART": 3.0,
    "PURCHASE": 5.0,
    "ORDER_CANCELLED": -5.0,
}

# ALS dùng ID kiểu int 32-bit.
INT32_MAX = 2147483647


# 2. LÀM SẠCH SỰ KIỆN
def clean_shop_events(events):
    """Bỏ khách chưa đăng nhập và sự kiện gửi trùng.

    Chỉ chống trùng theo eventId khi có ID; sự kiện cũ thiếu eventId được giữ nguyên
    (dropDuplicates sẽ gộp mọi giá trị null thành một dòng).
    """
    logged_in = events.where(col("userId").isNotNull())
    with_id = logged_in.where(col("eventId").isNotNull()).dropDuplicates(["eventId"])
    return with_id.unionByName(logged_in.where(col("eventId").isNull()))


def drop_out_of_range_ids(events):
    """Trả về (sự kiện hợp lệ, số dòng bị bỏ vì ID không nằm trong int32 dương)."""
    in_range = (
        col("userId").between(1, INT32_MAX)
        & col("productId").between(1, INT32_MAX)
    )
    kept = events.where(in_range)
    return kept, events.count() - kept.count()


def drop_removed_carts(events):
    """Bỏ các lượt thêm giỏ diễn ra trước lần khách xóa sản phẩm đó khỏi giỏ gần nhất.

    Không dùng trọng số âm: thêm 2 lần rồi xóa 1 lần sẽ còn dư điểm, và xóa một sản phẩm
    thêm từ lúc chưa đăng nhập sẽ trừ nhầm vào điểm xem, mua. Lượt thêm lại sau đó vẫn tính.
    """
    removals = (
        events
        .where(col("eventType") == "REMOVE_FROM_CART")
        .groupBy("userId", "productId")
        .agg(spark_max("event_time").alias("removed_at"))
    )
    discarded = (col("eventType") == "ADD_TO_CART") & (col("event_time") <= col("removed_at"))
    return (
        events
        .where(col("eventType") != "REMOVE_FROM_CART")
        .join(removals, ["userId", "productId"], "left")
        .where(col("removed_at").isNull() | ~discarded)
        .select(*events.columns)
    )


# 3. TRỌNG SỐ TỪ TỶ LỆ CHUYỂN ĐỔI
def conversion_weights(train_events, max_weight=20.0):
    """Tính trọng số theo tỷ lệ cặp (user, product) có hành vi rồi có mua.

    w_view = 1, w_cart = rate_cart / rate_view, w_purchase = 1 / rate_view.
    Trọng số nằm trong [1, max_weight]; hủy đơn trừ đúng phần của mua hàng.
    """
    pairs = (
        train_events
        .groupBy("userId", "productId")
        .agg(
            spark_max(when(col("eventType") == "VIEW", 1).otherwise(0)).alias("has_view"),
            spark_max(when(col("eventType") == "ADD_TO_CART", 1).otherwise(0)).alias("has_cart"),
            spark_max(when(col("eventType") == "PURCHASE", 1).otherwise(0)).alias("has_purchase"),
        )
    )
    row = pairs.agg(
        spark_sum("has_view").alias("views"),
        spark_sum(col("has_view") * col("has_purchase")).alias("view_buys"),
        spark_sum("has_cart").alias("carts"),
        spark_sum(col("has_cart") * col("has_purchase")).alias("cart_buys"),
    ).first()

    views, carts = row.views or 0, row.carts or 0
    rate_view = (row.view_buys or 0) / views if views else 0.0
    rate_cart = (row.cart_buys or 0) / carts if carts else 0.0
    if rate_view == 0:
        return {
            "weights": dict(DEFAULT_WEIGHTS),
            "view_purchase_rate": 0.0,
            "cart_purchase_rate": rate_cart,
        }

    def bounded(value):
        return max(1.0, min(value, max_weight))

    purchase = bounded(1.0 / rate_view)
    return {
        "weights": {
            "VIEW": 1.0,
            "ADD_TO_CART": bounded(rate_cart / rate_view),
            "PURCHASE": purchase,
            "ORDER_CANCELLED": -purchase,
        },
        "view_purchase_rate": rate_view,
        "cart_purchase_rate": rate_cart,
    }


# 4. ĐIỂM QUAN TÂM CHO ALS
def interaction_scores(events, weights, now=None, half_life_days=None):
    """Gộp sự kiện thành DataFrame[user:int, item:int, rating:double].

    Mỗi sự kiện tính theo số lần (không nhân quantity). Khi có half_life_days,
    tín hiệu giảm một nửa sau mỗi half_life_days ngày tính tới now.
    rating = log(1 + tổng); cặp có tổng <= 0 bị bỏ.
    """
    weight = lit(0.0)
    for event_type, value in weights.items():
        weight = when(col("eventType") == event_type, lit(float(value))).otherwise(weight)

    if half_life_days is not None:
        age_days = (
            lit(now.timestamp()) - unix_timestamp(col("event_time"))
        ) / lit(86400.0)
        weight = weight * spark_pow(lit(0.5), age_days / lit(float(half_life_days)))

    return (
        events
        .withColumn("weight", weight)
        .groupBy(col("userId").cast("int").alias("user"), col("productId").cast("int").alias("item"))
        .agg(spark_sum("weight").alias("total"))
        .where(col("total") > 0)
        .select("user", "item", log1p("total").alias("rating"))
    )


# 5. GIỚI HẠN KÍCH THƯỚC DATASET
def k_core(scores, k=5, rounds=2):
    """Giữ user có ít nhất k item và item có ít nhất k user, lặp rounds vòng."""
    current = scores
    for _ in range(rounds):
        users = current.groupBy("user").agg(count("*").alias("n")).where(col("n") >= k).select("user")
        items = current.groupBy("item").agg(count("*").alias("n")).where(col("n") >= k).select("item")
        current = current.join(users, "user").join(items, "item").select("user", "item", "rating")
    return current


def sample_users(events, max_users, seed=42):
    """Lấy mẫu khoảng max_users user (không vượt quá, cố định seed), giữ mọi sự kiện của họ.

    Mọi phép gộp trên toàn bộ dataset (kể cả distinct userId) làm Spark 768 MB hết bộ nhớ,
    nên user được chọn theo hàm băm của userId: chỉ lọc từng dòng. Tổng số user chỉ cần
    ước lượng bằng HyperLogLog (bộ nhớ cố định). Mẫu sau khi lọc đã nhỏ nên cắt chính xác được.
    """
    estimated = events.agg(approx_count_distinct("userId")).first()[0]
    buckets = max(1, math.ceil(estimated / max_users))
    if buckets > 1:
        events = events.where(pmod(xxhash64(col("userId"), lit(seed)), lit(buckets)) == 0)
    users = events.select("userId").distinct()
    if users.count() <= max_users:
        return events
    chosen = users.orderBy(rand(seed)).limit(max_users)
    return events.join(chosen, "userId").select(*events.columns)


# 6. HUẤN LUYỆN ALS
ALS_PARAMS = {"rank": 32, "regParam": 0.1, "maxIter": 10, "seed": 42}


def train_als(scores, alpha=40.0):
    """ALS implicit: rating được hiểu là độ tin cậy, không phải số sao."""
    als = ALS(
        userCol="user",
        itemCol="item",
        ratingCol="rating",
        implicitPrefs=True,
        alpha=float(alpha),
        coldStartStrategy="drop",
        nonnegative=False,
        **ALS_PARAMS,
    )
    return als.fit(scores)


# 7. TOP-N CHO USER
def top_n_for_users(model, n, users=None):
    """DataFrame[user_id, rank_no, product_id, score], rank_no bắt đầu từ 1."""
    if users is None:
        recommended = model.recommendForAllUsers(n)
    else:
        recommended = model.recommendForUserSubset(users, n)
    return (
        recommended
        .select("user", posexplode("recommendations").alias("pos", "rec"))
        .select(
            col("user").cast("long").alias("user_id"),
            (col("pos") + 1).cast("int").alias("rank_no"),
            col("rec.item").cast("long").alias("product_id"),
            col("rec.rating").cast("double").alias("score"),
        )
    )


# 8. SẢN PHẨM TƯƠNG TỰ TỪ VECTOR SẢN PHẨM
def _unit_factors(model):
    """Chuẩn hóa vector sản phẩm (L2) để tích vô hướng chính là cosine."""
    norm = expr("sqrt(aggregate(transform(features, x -> x * x), 0D, (s, x) -> s + x))")
    return (
        model.itemFactors
        .withColumn("norm", norm)
        .where(col("norm") > 0)
        .select(
            col("id").alias("item"),
            expr("transform(features, x -> x / norm)").alias("unit"),
        )
    )


def _rank_similar(pairs, n):
    """pairs có product_id, similar_product_id, score → giữ n dòng tốt nhất mỗi sản phẩm."""
    window = Window.partitionBy("product_id").orderBy(desc("score"), col("similar_product_id"))
    return (
        pairs
        .withColumn("score", greatest(lit(0.0), least(lit(1.0), col("score"))))
        .withColumn("rank_no", row_number().over(window).cast("int"))
        .where(col("rank_no") <= n)
        .select("product_id", "rank_no", "similar_product_id", "score")
    )


LSH_MIN_COSINE = 0.3
LSH_MAX_DISTANCE = (2 * (1 - LSH_MIN_COSINE)) ** 0.5


def similar_items(model, n, exact_max_items=5000, query_items=None):
    """Cosine giữa vector sản phẩm; tính chính xác khi ít sản phẩm, LSH khi nhiều."""
    factors = _unit_factors(model).cache()
    left = factors if query_items is None else factors.join(query_items.select("item"), "item")

    if factors.count() <= exact_max_items:
        pairs = (
            left.alias("a")
            .crossJoin(factors.alias("b"))
            .where(col("a.item") != col("b.item"))
            .select(
                col("a.item").cast("long").alias("product_id"),
                col("b.item").cast("long").alias("similar_product_id"),
                expr("aggregate(zip_with(a.unit, b.unit, (x, y) -> x * y), 0D, (s, x) -> s + x)").alias("score"),
            )
        )
        return _rank_similar(pairs, n)

    # Vector đơn vị: khoảng cách Euclid d thỏa cosine = 1 - d² / 2.
    # Hình chiếu của vector đơn vị nằm trong [-1, 1]; bucket 0.1 cho khoảng 20 bucket mỗi bảng
    # băm để thật sự loại bớt ứng viên. Ngưỡng d <= sqrt(2 * (1 - 0.3)) giữ cặp có cosine >= 0.3.
    vectors = factors.withColumn("vec", _to_vector("unit"))
    lsh = BucketedRandomProjectionLSH(
        inputCol="vec", outputCol="hashes", bucketLength=0.1, numHashTables=4, seed=42
    ).fit(vectors)
    left_vectors = vectors if query_items is None else vectors.join(query_items.select("item"), "item")
    pairs = (
        lsh.approxSimilarityJoin(left_vectors, vectors, LSH_MAX_DISTANCE, distCol="dist")
        .where(col("datasetA.item") != col("datasetB.item"))
        .select(
            col("datasetA.item").cast("long").alias("product_id"),
            col("datasetB.item").cast("long").alias("similar_product_id"),
            (lit(1.0) - col("dist") * col("dist") / lit(2.0)).alias("score"),
        )
    )
    return _rank_similar(pairs, n)


# 9. ĐÁNH GIÁ
def _ranked_lists(recommended):
    ordered = sort_array(collect_list(struct("rank_no", col("product_id").cast("double").alias("p"))))
    return (
        recommended
        .groupBy("user_id")
        .agg(ordered.alias("ordered"))
        .select("user_id", expr("transform(ordered, x -> x.p)").alias("prediction"))
    )


def precision_at_k(recommended, truth, k=10):
    """Trung bình trên các user có đáp án: số item đúng trong top k chia k."""
    labels = truth.groupBy("user_id").agg(
        collect_list(col("product_id").cast("double")).alias("label")
    )
    data = (
        labels
        .join(_ranked_lists(recommended), "user_id", "left")
        .select(
            coalesce(col("prediction"), array().cast("array<double>")).alias("prediction"),
            "label",
        )
    )
    evaluator = RankingEvaluator(
        predictionCol="prediction", labelCol="label", metricName="precisionAtK", k=k
    )
    return float(evaluator.evaluate(data))


def popular_baseline(train_events, test_users, k=10):
    """Mốc so sánh: k sản phẩm được thêm giỏ hoặc mua nhiều nhất, giống nhau cho mọi user."""
    window = Window.orderBy(desc("n"), col("productId"))
    popular = (
        train_events
        .where(col("eventType").isin("ADD_TO_CART", "PURCHASE"))
        .groupBy("productId")
        .agg(count("*").alias("n"))
        .withColumn("rank_no", row_number().over(window).cast("int"))
        .where(col("rank_no") <= k)
    )
    return (
        test_users.select(col("user_id").cast("long"))
        .crossJoin(popular)
        .select("user_id", "rank_no", col("productId").cast("long").alias("product_id"))
    )


# 10. ĐO THỜI GIAN TỪNG BƯỚC
class StageTimer:
    """with timer.stage("train"): ... ghi số mili giây vào timer.ms["train"]."""

    def __init__(self):
        self.ms = {}

    @contextmanager
    def stage(self, name):
        started = time.perf_counter()
        try:
            yield
        finally:
            self.ms[name] = self.ms.get(name, 0) + int((time.perf_counter() - started) * 1000)
