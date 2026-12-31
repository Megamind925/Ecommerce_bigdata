# Hệ thống khuyến nghị Spark MLlib (ALS) — Kế hoạch triển khai

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Thêm gợi ý sản phẩm bằng ALS của Spark MLlib: job theo lô ghi gợi ý vào MySQL, backend đọc, lọc và ghép phần dự phòng, frontend hiển thị "Gợi ý cho bạn", "Sản phẩm tương tự" và tab "Khuyến nghị" cho admin.

**Architecture:** Hai job PySpark (`recommend_shop.py` cho sự kiện của shop, `recommend_dataset.py` cho dataset 2019-Oct) dùng chung các hàm thuần trong `recommendation_core.py`. Kết quả được công bố bằng `publish_snapshots` có sẵn, còn lịch sử chạy ghi vào `recommendation_runs`. Spring Boot đọc các bảng do Hibernate tạo, lọc theo tồn kho và đơn hàng, ghép thêm sản phẩm nổi bật hoặc kết quả theo luật cũ. React dùng lại `ProductCard`.

**Tech Stack:** PySpark 3.5.6 (`pyspark.ml`), Python `unittest`, Spring Boot + JPA + JUnit/Mockito/MockMvc, React 19 + Vite, Docker Compose.

**Spec:** `docs/superpowers/specs/2026-11-02-sparkml-recommendation-design.md`

## Global Constraints

- Thư mục **không phải git repository**: bỏ qua các lệnh `git`. Mỗi task kết thúc bằng bước "Checkpoint", tức là chạy lại toàn bộ test của tầng đó.
- Không thêm thư viện mới cho Python, Maven hay npm. Spark chỉ dùng `pyspark` và thư viện chuẩn. Script demo chỉ dùng thư viện chuẩn.
- ALS: `rank=32`, `regParam=0.1`, `maxIter=10`, `seed=42`, `implicitPrefs=True`, `coldStartStrategy="drop"`, `alpha` mặc định `40.0`.
- Trọng số mặc định `VIEW=1, ADD_TO_CART=3, PURCHASE=5, ORDER_CANCELLED=-5`. `ALS_MAX_WEIGHT=20`.
- Chia dataset theo thời gian tại `2019-10-25 00:00:00` UTC; k-core `5`, lặp `2` vòng; `ALS_DATASET_MAX_USERS=100000`; tối đa `20000` user kiểm tra; precision@`10`.
- Shop: `recommendForAllUsers(20)`, top `20` sản phẩm tương tự; `ALS_SHOP_MIN_INTERACTIONS=10`; `ALS_SHOP_EXACT_MAX_ITEMS=5000`; `ALS_HALF_LIFE_DAYS=30`.
- `RECOMMEND_INTERVAL_MINUTES=30`, `RECOMMEND_STALE_MINUTES=90`, `ALS_SCALE_STEPS="10000 50000 100000"`.
- Cột thứ hạng tên `rank_no` (vì `RANK` là từ khoá dành riêng của MySQL 8).
- Giá trị `pipeline`: `SHOP` | `DATASET` | `SCALE`. Giá trị `status`: `SUCCESS` | `FAILED` | `SKIPPED`. Giá trị `source`: `ALS` | `POPULAR` (với `/me`), `ALS` | `RULE` (với `/similar`).
- Chữ hiển thị trên giao diện và thông báo lỗi viết bằng tiếng Việt, đúng câu chữ trong spec.
- Python theo phong cách `Ubuntu/`: docstring đầu file, `main()` chia bước có comment đánh số `# 1. ...`, `if __name__ == "__main__": main()`.
- Java theo phong cách package `com.example.ecommerce` (entity có getter/setter, DTO là `record`, controller nhận header `Authorization` với `required = false`).

**Lệnh test dùng chung**

- Spark (từ thư mục gốc, PowerShell):
  `docker compose --profile bigdata run --rm --no-deps -v "${PWD}/Ubuntu:/opt/ecommerce/Ubuntu" --entrypoint python3 spark-job -m unittest discover -s Ubuntu/tests -t Ubuntu -v`
  Gọi tắt là **SPARK_TEST**. Thêm `-k <tên test>` để chạy một test.
- Backend: `cd backend; .\mvnw.cmd -q test` (một lớp: `.\mvnw.cmd -q test -Dtest=RecommendationTests`). Gọi tắt là **BACKEND_TEST**.
- Frontend: `cd frontend; npm run lint; npm run build`. Gọi tắt là **FRONTEND_CHECK**.

## Review Focus

1. **User có toàn bộ gợi ý ALS đã mua hoặc hết hàng**: `/me` vẫn trả đủ `limit` sản phẩm từ phần dự phòng, không trùng sản phẩm và không có sản phẩm đã mua. Test ở Task 7: `meFillsEntirelyFromPopularWhenAllAlsFiltered`.
2. **Sản phẩm bị ngừng bán (xoá mềm) sau lần huấn luyện** nhưng vẫn còn trong `product_recommendations`, hoặc chính sản phẩm đang xem bị ngừng bán: `/similar` không trả về sản phẩm ngừng bán. Test ở Task 8: `similarSkipsInactiveAlsCandidates`.
3. **Cài mới, chưa có thư mục HDFS `events/`**: `recommend_shop.py` ghi `SKIPPED` và thoát với mã 0, không ghi `FAILED`. Test ở Task 5: `test_missing_events_path_is_skipped`.
4. **Chạy `recommend-dataset` trước khi chạy `dataset`**: job ghi `FAILED` với `error_message` chứa `"Chạy lệnh dataset trước"` và thoát với mã khác 0. Test ở Task 6: `test_missing_processed_dataset_message`.
5. **Giỏ hàng có hơn 50 sản phẩm hoặc có ID trùng**: frontend gửi tối đa 50 ID khác nhau; backend cắt còn 50 nếu nhận nhiều hơn. Test ở Task 7: `meCapsExcludeAtFifty`; Task 10 có hàm `excludeParam` kèm kiểm tra tay.

---

### Task 1: Hạ tầng test Spark và khoá ghép trong `mysql_snapshot`

**Files:**
- Create: `Ubuntu/tests/__init__.py` (rỗng), `Ubuntu/tests/spark_case.py`, `Ubuntu/tests/test_mysql_snapshot_keys.py`
- Modify: `Ubuntu/mysql_snapshot.py:15-23` (`KEYS`), `Ubuntu/mysql_snapshot.py:59-63` (kiểm tra null và trùng)

**Interfaces:**
- Produces: `tests.spark_case.SparkCase`, một `unittest.TestCase` có `cls.spark` là `SparkSession` `local[1]` dùng chung cho cả lớp (`spark.sql.shuffle.partitions=1`, `spark.ui.enabled=false`, timezone `UTC`), dừng ở `tearDownClass`.
- Produces: `mysql_snapshot.key_columns(table_name: str) -> list[str]` (báo `ValueError("Unsupported snapshot table")` nếu không có trong `KEYS`) và `mysql_snapshot.validate_snapshot(table_name: str, dataframe) -> None` (báo `ValueError(f"Null snapshot key: {table}")` hoặc `ValueError(f"Duplicate snapshot key: {table}")`). `publish_snapshots` gọi hàm này thay cho đoạn kiểm tra inline hiện tại.
- `KEYS` thêm: `"user_recommendations": ("user_id", "rank_no")`, `"product_recommendations": ("product_id", "rank_no")`, `"bigdata_similar_products": ("product_id", "rank_no")`.

- [ ] **Step 1: Viết test lỗi**

```python
class SnapshotKeyTests(SparkCase):
    def test_single_key_unchanged(self):
        self.assertEqual(key_columns("product_statistics"), ["product_id"])

    def test_composite_key_allows_repeated_first_column(self):
        df = self.spark.createDataFrame([(1, 1), (1, 2)], ["user_id", "rank_no"])
        validate_snapshot("user_recommendations", df)  # không báo lỗi

    def test_composite_key_duplicate_rejected(self):
        df = self.spark.createDataFrame([(1, 1), (1, 1)], ["user_id", "rank_no"])
        with self.assertRaisesRegex(ValueError, "Duplicate snapshot key"):
            validate_snapshot("user_recommendations", df)

    def test_composite_key_null_rejected(self):
        df = self.spark.createDataFrame([(1, None)], "user_id long, rank_no int")
        with self.assertRaisesRegex(ValueError, "Null snapshot key"):
            validate_snapshot("user_recommendations", df)

    def test_unknown_table_rejected(self):
        with self.assertRaises(ValueError):
            key_columns("users")
```

- [ ] **Step 2: Chạy test để thấy lỗi**: SPARK_TEST `-k SnapshotKeyTests`. Mong đợi: lỗi `ImportError: cannot import name 'key_columns'`.
- [ ] **Step 3: Cài đặt** `key_columns`, `validate_snapshot` và các khoá trong `KEYS`. Giá trị chuỗi được chuẩn hoá thành `[chuỗi]`. Kiểm tra null bằng `reduce(or_, [col(c).isNull() ...])`; kiểm tra trùng bằng `groupBy(*cols)`.
- [ ] **Step 4: Chạy SPARK_TEST**. Mong đợi: 5 test PASS.
- [ ] **Step 5: Checkpoint**: `docker compose --profile bigdata run --rm spark-job realtime` vẫn chạy xong không lỗi, vì streaming cũng gọi `publish_snapshots`.

---

### Task 2: `recommendation_core`: tính điểm, trọng số chuyển đổi, k-core

**Files:**
- Create: `Ubuntu/recommendation_core.py`, `Ubuntu/tests/test_recommendation_scoring.py`

**Interfaces:**
- Produces (đều là hàm thuần trên DataFrame; cột đầu vào theo schema Parquet: `userId`, `productId`, `eventType`, `event_time`, và `eventId` nếu có):
  - `DEFAULT_WEIGHTS: dict[str, float] = {"VIEW": 1.0, "ADD_TO_CART": 3.0, "PURCHASE": 5.0, "ORDER_CANCELLED": -5.0}`
  - `INT32_MAX = 2147483647`
  - `clean_shop_events(events) -> DataFrame`: bỏ `userId` null, `dropDuplicates(["eventId"])`.
  - `drop_out_of_range_ids(events) -> tuple[DataFrame, int]`: bỏ dòng có `userId` hoặc `productId` không nằm trong `[1, INT32_MAX]`, trả về kèm số dòng đã bỏ.
  - `conversion_weights(train_events, max_weight: float = 20.0) -> dict`: trả về `{"weights": {VIEW, ADD_TO_CART, PURCHASE, ORDER_CANCELLED}, "view_purchase_rate": float, "cart_purchase_rate": float}` theo công thức ở spec mục 3.2. Nếu `rate_view == 0` thì trả `DEFAULT_WEIGHTS`, các tỷ lệ là `0.0`.
  - `interaction_scores(events, weights: dict, now=None, half_life_days: float | None = None) -> DataFrame[user:int, item:int, rating:double]`: theo spec mục 3.3. `now` là `datetime`, chỉ dùng khi `half_life_days` khác `None`.
  - `k_core(scores, k: int = 5, rounds: int = 2) -> DataFrame`
  - `sample_users(scores, max_users: int, seed: int = 42) -> DataFrame`

- [ ] **Step 1: Viết test lỗi**

```python
T0 = datetime(2026, 11, 1)

def test_weighted_sum_and_log(self):
    # u1/p1: VIEW + ADD_TO_CART + PURCHASE = 9
    scores = interaction_scores(events([(1,1,"VIEW"),(1,1,"ADD_TO_CART"),(1,1,"PURCHASE")]), DEFAULT_WEIGHTS)
    self.assertAlmostEqual(scores.first().rating, math.log1p(9.0))

def test_purchase_then_cancel_dropped(self):   # 5 - 5 = 0 nên bị bỏ
    self.assertEqual(interaction_scores(events([(1,1,"PURCHASE"),(1,1,"ORDER_CANCELLED")]), DEFAULT_WEIGHTS).count(), 0)

def test_quantity_ignored(self): ...           # một PURCHASE có quantity=10 vẫn chỉ tính 5

def test_duplicate_event_id_counted_once(self):
    df = clean_shop_events(events([(1,1,"VIEW","e1"),(1,1,"VIEW","e1")]))
    self.assertEqual(df.count(), 1)

def test_null_user_dropped(self): ...

def test_half_life(self):  # VIEW cách đây đúng 30 ngày → tổng 0.5
    s = interaction_scores(events([(1,1,"VIEW", T0 - timedelta(days=30))]), DEFAULT_WEIGHTS, now=T0, half_life_days=30)
    self.assertAlmostEqual(s.first().rating, math.log1p(0.5), places=6)

def test_out_of_range_ids(self):
    kept, dropped = drop_out_of_range_ids(events([(1,1,"VIEW"),(2**31,1,"VIEW")]))
    self.assertEqual((kept.count(), dropped), (1, 1))

def test_conversion_weights(self):
    # 10 cặp có VIEW, 2 cặp trong đó có PURCHASE → rate_view = 0.2
    # 4 cặp có ADD_TO_CART, 2 cặp trong đó có PURCHASE → rate_cart = 0.5
    r = conversion_weights(fixture_10_views_4_carts_2_purchases())
    self.assertAlmostEqual(r["view_purchase_rate"], 0.2)
    self.assertAlmostEqual(r["weights"]["ADD_TO_CART"], 2.5)
    self.assertAlmostEqual(r["weights"]["PURCHASE"], 5.0)
    self.assertAlmostEqual(r["weights"]["ORDER_CANCELLED"], -5.0)

def test_conversion_weights_capped(self):     # rate_view = 0.01 → 1/0.01 = 100 → giới hạn 20
    self.assertEqual(conversion_weights(fixture_rate_view_001())["weights"]["PURCHASE"], 20.0)

def test_conversion_weights_no_purchase_uses_default(self):
    self.assertEqual(conversion_weights(events([(1,1,"VIEW")]))["weights"], DEFAULT_WEIGHTS)

def test_k_core(self):
    # sau k_core(k=2) mọi user và mọi item còn lại đều có ≥ 2 dòng
    ...

def test_sample_users_caps_distinct_users(self):
    self.assertLessEqual(sample_users(scores_with_50_users(), 10).select("user").distinct().count(), 10)
```

Hàm `events(rows)` là helper trong file test, tạo DataFrame theo schema Parquet. Các giá trị mặc định: `quantity=1`, `event_time=T0`, `eventId=uuid4()`.

- [ ] **Step 2: Chạy test để thấy lỗi**: SPARK_TEST `-k test_recommendation_scoring`. Mong đợi: `ModuleNotFoundError: recommendation_core`.
- [ ] **Step 3: Cài đặt các hàm.** `conversion_weights` làm theo đơn vị cặp: `groupBy(userId, productId)` rồi gom các cờ `has_view`, `has_cart`, `has_purchase` bằng `max(when(...))`. `sample_users` dùng `select("user").distinct().orderBy(rand(seed)).limit(max_users)` rồi `join`.
- [ ] **Step 4: Chạy SPARK_TEST**. Mong đợi: mọi test PASS.
- [ ] **Step 5: Checkpoint**: SPARK_TEST toàn bộ PASS.

---

### Task 3: `recommendation_core`: ALS, top-N, độ giống nhau, đánh giá, đo thời gian

**Files:**
- Modify: `Ubuntu/recommendation_core.py`
- Create: `Ubuntu/tests/test_recommendation_model.py`

**Interfaces:**
- Consumes: `interaction_scores` (Task 2), cho ra cột `user`, `item`, `rating`.
- Produces:
  - `ALS_PARAMS = {"rank": 32, "regParam": 0.1, "maxIter": 10, "seed": 42}`
  - `train_als(scores, alpha: float = 40.0) -> ALSModel`
  - `top_n_for_users(model, n: int, users=None) -> DataFrame[user_id:long, rank_no:int, product_id:long, score:double]`: khi `users` là `None` thì gọi `recommendForAllUsers`, ngược lại gọi `recommendForUserSubset`. `rank_no` bắt đầu từ 1 theo thứ tự `score` giảm dần.
  - `similar_items(model, n: int, exact_max_items: int = 5000, query_items=None) -> DataFrame[product_id:long, rank_no:int, similar_product_id:long, score:double]`: cosine trên `itemFactors` đã chuẩn hoá L2, bỏ chính nó, `score` giới hạn trong `[0.0, 1.0]`. Nếu có `query_items` (DataFrame một cột `item`) thì chỉ tính cho các item đó, so với mọi item. Khi số item vượt `exact_max_items` thì dùng `BucketedRandomProjectionLSH` (`bucketLength=1.0`, `numHashTables=3`, ngưỡng `approxSimilarityJoin` là `2.0`), `score = 1 - dist²/2`.
  - `precision_at_k(recommended, truth, k: int = 10) -> float`: `recommended` có cột `user_id`, `product_id`, `rank_no`; `truth` có cột `user_id`, `product_id`. Dùng `RankingEvaluator(metricName="precisionAtK", k=k)` trên mảng `double`.
  - `popular_baseline(train_events, test_users, k: int = 10) -> DataFrame[user_id, rank_no, product_id]`: lấy k sản phẩm có nhiều sự kiện ADD_TO_CART + PURCHASE nhất, giống nhau cho mọi user.
  - `class StageTimer`: `with timer.stage("read"): ...`; thuộc tính `timer.ms` là `dict[str, int]` với khoá `read`, `train`, `recommend`, `write`.

- [ ] **Step 1: Viết test lỗi.** Dữ liệu mẫu gồm 2 nhóm rõ ràng: user 1–4 tương tác item 1–3, user 5–8 tương tác item 4–6, mỗi cặp `rating = 1.0`.

```python
def test_top_n_shape(self):
    recs = top_n_for_users(self.model, 3)
    rows = recs.where("user_id = 1").orderBy("rank_no").collect()
    self.assertEqual([r.rank_no for r in rows], [1, 2, 3])
    self.assertEqual(recs.columns, ["user_id", "rank_no", "product_id", "score"])

def test_similar_items_excludes_self_and_bounded(self):
    sim = similar_items(self.model, 2)
    self.assertEqual(sim.where("product_id = similar_product_id").count(), 0)
    self.assertEqual(sim.where("score < 0 or score > 1").count(), 0)

def test_similar_items_groups(self):  # item 1 giống item 2/3 hơn 4/5/6
    top = similar_items(self.model, 1).where("product_id = 1").first()
    self.assertIn(top.similar_product_id, (2, 3))

def test_similar_items_lsh_path(self):
    sim = similar_items(self.model, 2, exact_max_items=1)
    self.assertGreater(sim.count(), 0)

def test_precision_at_k(self):
    rec = df([(1, 1, 10), (1, 2, 11)], "user_id long, rank_no int, product_id long")
    truth = df([(1, 10)], "user_id long, product_id long")
    self.assertAlmostEqual(precision_at_k(rec, truth, k=2), 0.5)

def test_popular_baseline_same_for_all(self): ...

def test_stage_timer(self):
    t = StageTimer()
    with t.stage("read"):
        pass
    self.assertIn("read", t.ms)
    self.assertGreaterEqual(t.ms["read"], 0)
```

Mô hình được huấn luyện một lần trong `setUpClass` với `train_als(scores, alpha=40.0)`. Dùng `maxIter=10` mặc định, chỉ mất vài giây trên `local[1]`.

- [ ] **Step 2: Chạy test để thấy lỗi**: SPARK_TEST `-k test_recommendation_model`. Mong đợi: `ImportError`.
- [ ] **Step 3: Cài đặt.** `top_n_for_users` và `similar_items` dùng `explode` hoặc `row_number().over(Window.partitionBy(...).orderBy(desc("score")))`. Chuẩn hoá vector bằng `pyspark.ml.feature.Normalizer(p=2.0)` sau khi đổi `features` từ `array` sang `Vector` (dùng `array_to_vector` trong `pyspark.ml.functions`). Cosine ở nhánh chính xác: `crossJoin` rồi tích vô hướng bằng `aggregate(zip_with(a, b, (x, y) -> x*y), 0D, ...)` trên mảng đã chuẩn hoá.
- [ ] **Step 4: Chạy SPARK_TEST**. Mong đợi: mọi test PASS.
- [ ] **Step 5: Checkpoint**: SPARK_TEST toàn bộ PASS.

---

### Task 4: Entity và repository backend

Task này đi trước các job Spark, vì Hibernate phải tạo bảng trước khi Spark ghi vào.

**Files:**
- Create: `backend/src/main/java/com/example/ecommerce/entity/{UserRecommendation,UserRecommendationId,ProductRecommendation,ProductRecommendationId,BigDataSimilarProduct,BigDataSimilarProductId,RecommendationRun}.java`
- Create: `backend/src/main/java/com/example/ecommerce/repository/{UserRecommendationRepository,ProductRecommendationRepository,BigDataSimilarProductRepository,RecommendationRunRepository}.java`
- Modify: `backend/src/main/java/com/example/ecommerce/repository/CustomerOrderRepository.java`
- Test: `backend/src/test/java/com/example/ecommerce/RecommendationSchemaTests.java`

**Interfaces:**
- Entity và tên cột đúng như spec mục 5. Khoá ghép dùng `@IdClass`; lớp `...Id` implement `Serializable`, có `equals`/`hashCode`. Dùng kiểu `Long`, `Integer`, `Double`, `LocalDateTime`, `String`.
- `RecommendationRun`: `@Id @GeneratedValue(strategy = IDENTITY) Long runId`; `@Table(name = "recommendation_runs", indexes = @Index(name = "idx_runs_pipeline_status_finished", columnList = "pipeline,status,finished_at"))`; `errorMessage` dùng `@Column(length = 500)`. Các cột còn lại theo spec mục 5, tên Java dạng camelCase (`partitions` → `partitionCount`, nhưng `@Column(name = "partitions")`).
- Repository:
  - `UserRecommendationRepository.findTop20ByUserIdOrderByRankNoAsc(Long userId): List<UserRecommendation>`
  - `ProductRecommendationRepository.findTop20ByProductIdOrderByRankNoAsc(Long productId): List<ProductRecommendation>`
  - `BigDataSimilarProductRepository.findAllByOrderByProductIdAscRankNoAsc(): List<BigDataSimilarProduct>`
  - `RecommendationRunRepository`:
    - `Optional<RecommendationRun> findFirstByPipelineOrderByRunIdDesc(String pipeline)`
    - `Optional<RecommendationRun> findFirstByPipelineAndStatusOrderByRunIdDesc(String pipeline, String status)`
    - `List<RecommendationRun> findByPipelineOrderByRunIdDesc(String pipeline, Pageable page)`
    - `List<RecommendationRun> findByPipelineAndStatusOrderByRunIdDesc(String pipeline, String status)`
  - `CustomerOrderRepository.findPurchasedProductIds(Long userId): Set<Long>`, viết bằng `@Query("select distinct d.productId from OrderDetail d, CustomerOrder o where d.orderId = o.orderId and o.userId = :userId and o.orderStatus <> 'CANCELLED'")`

- [ ] **Step 1: Viết test lỗi** `RecommendationSchemaTests` (thuần Java, không cần Spring): kiểm tra `new UserRecommendationId(1L, 2).equals(new UserRecommendationId(1L, 2))` và `hashCode` bằng nhau; kiểm tra `RecommendationRun.class.getAnnotation(Table.class).name()` là `"recommendation_runs"`, và cột `partitions` khớp với `@Column(name = "partitions")` trên trường `partitionCount` (dùng reflection).
- [ ] **Step 2: Chạy** BACKEND_TEST `-Dtest=RecommendationSchemaTests`. Mong đợi: lỗi biên dịch vì chưa có lớp.
- [ ] **Step 3: Cài đặt** entity, lớp Id và repository như mô tả ở trên.
- [ ] **Step 4: Chạy BACKEND_TEST** (toàn bộ). Mong đợi: PASS, kể cả các test cũ.
- [ ] **Step 5: Checkpoint**: `docker compose up -d --build backend --wait`, rồi chạy `docker compose exec mysql sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql -u"$MYSQL_USER" "$MYSQL_DATABASE" -e "SHOW TABLES"'`. Mong đợi: có đủ 4 bảng mới.

---

### Task 5: Job `recommend_shop.py`, lưu lịch sử chạy, lệnh shell, service compose

**Files:**
- Create: `Ubuntu/recommendation_store.py`, `Ubuntu/recommend_shop.py`, `Ubuntu/tests/test_recommend_shop.py`
- Modify: `run_analytics.sh` (thêm `recommend`, `recommend-loop`, cập nhật dòng `Usage`), `docker/compose/spark.yaml` (thêm service `spark-recommend` theo spec mục 4.8), `docker/compose/backend.yaml` (thêm `RECOMMEND_STALE_MINUTES`), `.env.example`

**Interfaces:**
- Consumes: các hàm ở Task 2 và 3, `publish_snapshots` và `KEYS` ở Task 1, bảng ở Task 4.
- Produces (`recommendation_store.py`):
  - `RUN_COLUMNS: list[str]`: tên các cột của `recommendation_runs` trừ `run_id`, đúng thứ tự trong spec mục 5.
  - `run_row(pipeline: str, status: str, started_at, **fields) -> dict`: đặt `finished_at = now`; cột nào không truyền thì là `None`; `error_message` cắt còn 500 ký tự.
  - `run_dataframe(spark, row: dict) -> DataFrame`: tạo DataFrame với schema cố định, để giá trị `None` không làm sai kiểu cột.
  - `append_run(spark, row: dict) -> None`: ghi JDBC `mode("append")` vào `recommendation_runs`.
  - `latest_dataset_config(spark) -> dict | None`: đọc JDBC với `query = "SELECT weight_view, weight_cart, weight_purchase, weight_cancel, alpha FROM recommendation_runs WHERE pipeline='DATASET' AND status='SUCCESS' ORDER BY run_id DESC LIMIT 1"`, trả về `{"weights": {...}, "alpha": float}` hoặc `None`.
- Produces (`recommend_shop.py`):
  - `enough_data(scores, min_interactions: int) -> bool`: cần ít nhất 2 user, 2 item và `min_interactions` dòng.
  - `run(spark, events_path: str, now) -> dict`: chạy đủ các bước 1–8 trong spec mục 4.4, trả về dòng lịch sử đã ghi. Nếu `events_path` không tồn tại (bắt `AnalysisException` có chữ `PATH_NOT_FOUND` hoặc `Path does not exist`) thì trả dòng `SKIPPED`.
  - `main()`: gọi `run(...)`, bắt mọi exception, ghi dòng `FAILED` rồi `sys.exit(1)`.

- [ ] **Step 1: Viết test lỗi**

```python
def test_run_row_truncates_error(self):
    r = run_row("SHOP", "FAILED", T0, error_message="x" * 900)
    self.assertEqual(len(r["error_message"]), 500)
    self.assertEqual(set(r), set(RUN_COLUMNS))

def test_run_dataframe_handles_nulls(self):
    self.assertEqual(run_dataframe(self.spark, run_row("SHOP", "SKIPPED", T0)).count(), 1)

def test_enough_data(self):
    self.assertFalse(enough_data(scores_1_user(), 10))
    self.assertFalse(enough_data(scores_2x2_with_4_rows(), 10))
    self.assertTrue(enough_data(scores_2x2_with_4_rows(), 4))

def test_missing_events_path_is_skipped(self):   # Review Focus #3
    with patch("recommend_shop.append_run") as append, patch("recommend_shop.latest_dataset_config", return_value=None):
        row = run(self.spark, "/tmp/does-not-exist-" + uuid4().hex, T0)
    self.assertEqual(row["status"], "SKIPPED")
    append.assert_called_once()

def test_run_publishes_both_tables_together(self):
    with patch("recommend_shop.publish_snapshots") as publish, patch("recommend_shop.append_run"), \
         patch("recommend_shop.latest_dataset_config", return_value=None):
        row = run(self.spark, write_fixture_parquet(self.tmp, two_group_events()), T0)
    self.assertEqual(row["status"], "SUCCESS")
    names = [name for name, _ in publish.call_args.args[1]]
    self.assertEqual(names, ["user_recommendations", "product_recommendations"])
    self.assertEqual(publish.call_count, 1)
```

- [ ] **Step 2: Chạy** SPARK_TEST `-k test_recommend_shop`. Mong đợi: `ModuleNotFoundError`.
- [ ] **Step 3: Cài đặt** `recommendation_store.py` và `recommend_shop.py`. Các bước 1–8 của `run` theo spec mục 4.4. Bọc từng nhóm bước bằng `StageTimer` (`read`, `train`, `recommend`, `write`), và gọi `count()` trước khi kết thúc mỗi bước. Ghi thêm cột `generated_at = now` vào hai DataFrame trước khi công bố. Đọc các biến môi trường `ALS_SHOP_MIN_INTERACTIONS`, `ALS_SHOP_EXACT_MAX_ITEMS`, `ALS_HALF_LIFE_DAYS`, có giá trị mặc định theo phần Global Constraints.
- [ ] **Step 4: Chạy SPARK_TEST**. Mong đợi: mọi test PASS.
- [ ] **Step 5: Thêm lệnh shell** `recommend)` và `recommend-loop)` vào `run_analytics.sh`, đúng như spec mục 4.7. Thêm service `spark-recommend` vào compose và `RECOMMEND_STALE_MINUTES` vào backend. Chạy `docker compose --profile bigdata config --quiet`. Mong đợi: thoát với mã 0.
- [ ] **Step 6: Checkpoint (chạy thật)**: `docker compose --profile bigdata up -d --build --wait`, rồi `docker compose --profile bigdata run --rm spark-job recommend`. Mong đợi: thoát với mã 0, có thêm một dòng `pipeline='SHOP'` (`SUCCESS` hoặc `SKIPPED`) trong `recommendation_runs`. Sau đó `docker compose --profile bigdata logs spark-recommend`: có log của lần chạy đầu và không có traceback.

---

### Task 6: Job `recommend_dataset.py` và chế độ `--scale-run`

**Files:**
- Create: `Ubuntu/recommend_dataset.py`, `Ubuntu/tests/test_recommend_dataset.py`
- Modify: `run_analytics.sh` (thêm `recommend-dataset`, `recommend-scale`, cập nhật `Usage`)

**Interfaces:**
- Consumes: Task 2, 3, 5 (`run_row`, `append_run`), `publish_snapshots`.
- Produces:
  - `SPLIT_AT = datetime(2019, 10, 25)` (UTC)
  - `split_by_time(events) -> tuple[DataFrame, DataFrame]`
  - `test_truth(test_events, train_users, max_users: int = 20000, seed: int = 42) -> DataFrame[user_id, product_id]`: chỉ lấy ADD_TO_CART và PURCHASE, chỉ lấy user có trong `train_users`.
  - `similar_samples(model, train_events, item_meta, top_products: int = 20, n: int = 10) -> DataFrame`, với các cột đúng như bảng `bigdata_similar_products`. `item_meta` có cột `productId`, `brand`, `categoryCode`; với mỗi sản phẩm lấy giá trị đầu tiên khác null.
  - `run(spark, dataset_path: str, scale_run: bool, max_users: int) -> dict`
  - `main()`: đọc cờ `--scale-run` bằng `argparse`. `pipeline` là `"SCALE"` nếu có cờ, ngược lại là `"DATASET"`.

- [ ] **Step 1: Viết test lỗi**

```python
def test_split_by_time(self):
    train, test = split_by_time(events_around_split())
    self.assertEqual(train.where(col("event_time") >= lit(SPLIT_AT)).count(), 0)
    self.assertEqual(test.where(col("event_time") < lit(SPLIT_AT)).count(), 0)

def test_truth_only_cart_or_purchase_and_known_users(self): ...

def test_similar_samples_columns(self):
    s = similar_samples(self.model, self.train, self.meta, top_products=2, n=2)
    self.assertEqual(set(s.columns), {"product_id","rank_no","similar_product_id","score",
        "product_brand","product_category","similar_brand","similar_category","generated_at"})
    self.assertLessEqual(s.select("product_id").distinct().count(), 2)

def test_scale_run_skips_samples_and_write(self):
    with patch("recommend_dataset.publish_snapshots") as publish, patch("recommend_dataset.append_run"):
        row = run(self.spark, self.fixture_path, scale_run=True, max_users=100)
    publish.assert_not_called()
    self.assertEqual((row["pipeline"], row["write_ms"]), ("SCALE", None))
    self.assertIsNotNone(row["precision_at_10"])
    self.assertIsNotNone(row["baseline_precision_at_10"])

def test_missing_processed_dataset_message(self):   # Review Focus #4
    with patch("recommend_dataset.append_run") as append:
        with self.assertRaises(SystemExit):
            main_with_path("/tmp/missing-" + uuid4().hex)
    self.assertIn("Chạy lệnh dataset trước", append.call_args.args[1]["error_message"])
```

`main_with_path(path)` là hàm nội bộ mà `main()` gọi, nhận đường dẫn để test truyền vào được. Fixture dataset gồm khoảng 30 user × 12 item, có sự kiện trước và sau `SPLIT_AT`, ghi Parquet vào thư mục tạm.

- [ ] **Step 2: Chạy** SPARK_TEST `-k test_recommend_dataset`. Mong đợi: `ModuleNotFoundError`.
- [ ] **Step 3: Cài đặt** theo spec mục 4.3 (các bước 1–9). Đọc `ALS_DATASET_MAX_USERS` và `ALS_MAX_WEIGHT`. Ghi `view_purchase_rate`, `cart_purchase_rate`, bốn trọng số, `alpha`, `rank_param`, `reg_param` và hai giá trị precision vào dòng lịch sử. Khi không tìm thấy đường dẫn, `error_message` là `"Không tìm thấy dataset đã xử lý trên HDFS. Chạy lệnh dataset trước."`.
- [ ] **Step 4: Chạy SPARK_TEST**. Mong đợi: mọi test PASS.
- [ ] **Step 5: Thêm lệnh shell** `recommend-dataset)` và `recommend-scale)` như spec mục 4.7. `recommend-scale` dùng vòng lặp `for users in ${ALS_SCALE_STEPS:-10000 50000 100000}`.
- [ ] **Step 6: Checkpoint (chạy thật)**: sau khi đã chạy `spark-job dataset`, chạy `docker compose --profile bigdata run --rm spark-job recommend-dataset`. Mong đợi: có một dòng `DATASET` + `SUCCESS` với `precision_at_10` khác null, và `bigdata_similar_products` có tối đa 200 dòng. Sau đó chạy `recommend-scale`. Mong đợi: có 3 dòng `SCALE` với `users` tăng dần.

---

### Task 7: Backend `RecommendationService` và `GET /api/recommendations/me`

**Files:**
- Create: `backend/src/main/java/com/example/ecommerce/service/RecommendationService.java`, `controller/RecommendationController.java`, `dto/RecommendationResponse.java`, `dto/RecommendedProductResponse.java`
- Test: `backend/src/test/java/com/example/ecommerce/RecommendationTests.java`

**Interfaces:**
- Consumes: repository ở Task 4, `ProductRepository.findAllById`, `ProductService.getFeaturedProducts()`, `AuthService.authenticate(String): User`.
- Produces:
  - `record RecommendedProductResponse(Long productId, String productName, Long categoryId, String brand, BigDecimal price, Integer stockQuantity, String description, String imageUrl, String source, Double score)`
  - `record RecommendationResponse(LocalDateTime generatedAt, List<RecommendedProductResponse> items)`
  - `RecommendationService.forUser(Long userId, int limit, Set<Long> exclude): RecommendationResponse`
  - `RecommendationController`: `@GetMapping("/api/recommendations/me")` nhận `@RequestParam(defaultValue = "8") int limit`, `@RequestParam(required = false) String exclude` và header `Authorization`. Controller kiểm tra `limit` trong khoảng 1–20, chuyển `exclude` thành tối đa 50 `Long` dương. Đầu vào sai thì báo `ResponseStatusException(BAD_REQUEST, "Tham số gợi ý không hợp lệ")`.

- [ ] **Step 1: Viết test lỗi** theo mẫu `EventValidationTests`: dựng `MockMvc` với `standaloneSetup(new RecommendationController(service, auth))`; test service dùng mock repository. Các test:

```java
@Test void meRequiresLogin()                      // auth.authenticate(null) ném 401 → status 401
@Test void meEmptyTableReturnsPopular()           // không có dòng ALS → 8 item đều "POPULAR", generatedAt null
@Test void meFiltersInactiveOutOfStockPurchasedAndExcluded()
        // ALS [1..6]: 1 ngừng bán, 2 hết hàng, 3 đã mua, 4 có trong exclude → còn 5, 6 với "ALS"
@Test void meKeepsProductsFromCancelledOrders()   // findPurchasedProductIds không chứa sản phẩm thuộc đơn huỷ → vẫn được gợi ý
@Test void meFillsWithPopularWithoutDuplicates()  // ALS còn 3, popular [5, 7, 8, ...] → 3 ALS trước, rồi popular không trùng
@Test void meFillsEntirelyFromPopularWhenAllAlsFiltered()  // Review Focus #1
@Test void meRejectsBadLimitAndExclude()          // limit=0, limit=21, exclude=abc, exclude=-1 → 400
@Test void meCapsExcludeAtFifty()                 // Review Focus #5: 60 ID → service nhận đúng 50 ID đầu
```

- [ ] **Step 2: Chạy** BACKEND_TEST `-Dtest=RecommendationTests`. Mong đợi: lỗi biên dịch.
- [ ] **Step 3: Cài đặt** theo spec mục 6.2. Dùng `LinkedHashMap<Long, RecommendedProductResponse>` để giữ thứ tự và loại trùng. Phần dự phòng đổi `FeaturedProductResponse` sang `RecommendedProductResponse` với `source = "POPULAR"`, `score = null`. `generatedAt` lấy từ dòng ALS đầu tiên (trước khi lọc), hoặc `null`.
- [ ] **Step 4: Chạy BACKEND_TEST** (toàn bộ). Mong đợi: PASS.
- [ ] **Step 5: Checkpoint**: `curl -s -H "Authorization: Bearer <token>" "http://localhost:8080/api/recommendations/me?limit=4"` trả JSON có 4 `items`.

---

### Task 8: Backend `/api/products/{id}/similar` ưu tiên ALS

**Files:**
- Modify: `backend/src/main/java/com/example/ecommerce/dto/SimilarProductResponse.java` (thêm `String source` vào cuối), `service/ProductService.java:171-229` (đổi tên phần thân hiện tại thành `public List<SimilarProductResponse> ruleBasedSimilar(Long productId)`, gán `source = "RULE"`), `service/RecommendationService.java`
- Test: `backend/src/test/java/com/example/ecommerce/RecommendationTests.java`

**Interfaces:**
- Produces: `RecommendationService.similarTo(Long productId): List<SimilarProductResponse>` (tối đa 4 sản phẩm). `ProductService.getSimilarProducts(productId)` gọi `recommendationService.similarTo(productId)`. `RecommendationService` gọi `productService.ruleBasedSimilar(productId)` để lấy phần dự phòng.
- Để tránh phụ thuộc vòng tròn khi khởi tạo bean: `RecommendationService` nhận `ProductService` qua constructor, còn `ProductService` nhận `RecommendationService` qua `@Lazy`. Mọi chỗ đang tạo `SimilarProductResponse` phải truyền thêm tham số `source`.

- [ ] **Step 1: Viết test lỗi**

```java
@Test void similarPrefersAlsThenRule()        // ALS [9, 10] + luật [10, 11, 12] → [9, 10, 11, 12]; source lần lượt ALS, ALS, RULE, RULE
@Test void similarAlsScoreIsPercent()         // score 0.876 → similarityScore 88
@Test void similarSkipsInactiveAlsCandidates() // Review Focus #2: ALS [9 ngừng bán, 10 hết hàng] → chỉ còn sản phẩm theo luật
```

- [ ] **Step 2: Chạy** BACKEND_TEST `-Dtest=RecommendationTests`. Mong đợi: FAIL (thiếu `similarTo`).
- [ ] **Step 3: Cài đặt** theo spec mục 6.3. `similarityScore = (int) Math.round(score * 100)`.
- [ ] **Step 4: Chạy BACKEND_TEST** (toàn bộ). Mong đợi: PASS, kể cả `ProductManagementTests`.
- [ ] **Step 5: Checkpoint**: `curl -s http://localhost:8080/api/products/1/similar` trả về tối đa 4 phần tử, mỗi phần tử có `source`.

---

### Task 9: Backend endpoint admin cho khuyến nghị

**Files:**
- Create: `backend/src/main/java/com/example/ecommerce/dto/RecommendationStatusResponse.java`
- Modify: `backend/src/main/java/com/example/ecommerce/controller/BigDataController.java`, `service/RecommendationService.java`, `src/main/resources/application.properties` (thêm `recommendation.stale-minutes=${RECOMMEND_STALE_MINUTES:90}`)
- Test: `backend/src/test/java/com/example/ecommerce/RecommendationTests.java`

**Interfaces:**
- Produces:
  - `record RecommendationStatusResponse(LocalDateTime lastSuccessAt, String lastStatus, String lastError, boolean stale)`
  - Các method trong `RecommendationService`:
    - `status(LocalDateTime now): RecommendationStatusResponse`
    - `runs(String pipeline, int limit): List<RecommendationRun>`
    - `evaluation(): Optional<RecommendationRun>`
    - `scale(): List<RecommendationRun>`: với mỗi giá trị `users` lấy dòng mới nhất, sắp theo `users` tăng dần.
    - `similarSamples(): List<BigDataSimilarProduct>`
  - `staleMinutes` nhận qua `@Value("${recommendation.stale-minutes:90}")`.
  - Endpoint đúng như spec mục 6.4. Mọi endpoint đều gọi `authService.requireAdmin(header)` đầu tiên. `/evaluation` trả `ResponseEntity.noContent()` khi chưa có dữ liệu. `pipeline` ngoài `SHOP|DATASET|SCALE` hoặc `limit` ngoài khoảng 1–100 thì trả 400.

- [ ] **Step 1: Viết test lỗi**

```java
@Test void statusStaleWhenNoSuccess()        // không có dòng SUCCESS → stale = true, lastSuccessAt null
@Test void statusStaleAfterThreshold()       // SUCCESS cách đây 91 phút, staleMinutes 90 → stale = true; cách 89 phút → false
@Test void statusReportsLatestFailure()      // lần chạy mới nhất FAILED "HDFS down" → lastStatus FAILED, lastError "HDFS down"
@Test void scaleKeepsLatestPerUserCount()    // 2 dòng users=10000 → giữ dòng có runId lớn hơn
@Test void adminEndpointsRequireAdmin()      // requireAdmin ném 403 → /status, /runs, /evaluation, /scale, /similar-samples đều trả 403
@Test void runsRejectsUnknownPipeline()      // pipeline=FOO → 400
```

- [ ] **Step 2: Chạy** BACKEND_TEST `-Dtest=RecommendationTests`. Mong đợi: FAIL.
- [ ] **Step 3: Cài đặt** các method và endpoint như trên.
- [ ] **Step 4: Chạy BACKEND_TEST** (toàn bộ). Mong đợi: PASS.
- [ ] **Step 5: Checkpoint**: gọi `curl` 5 endpoint bằng token admin. Mong đợi: 200 (hoặc 204 cho `/evaluation` nếu chưa chạy `recommend-dataset`).

---

### Task 10: Frontend "Gợi ý cho bạn" và tiêu đề mục tương tự

**Files:**
- Create: `frontend/src/components/RecommendedSection.jsx`
- Modify: `frontend/src/pages/HomePage.jsx` (chèn `<RecommendedSection />` ngay sau section `featured-section`, trước section `#catalog`, tức quanh dòng 211–213), `frontend/src/pages/ProductDetail.jsx:400-402`, `frontend/src/App.css`

**Interfaces:**
- Consumes: `GET /recommendations/me` (Task 7), `useAuth()` (`isAuthenticated`, `user.userId`), `useCart()` (`cartItems`), `ProductCard`.
- Produces: `export default function RecommendedSection()` không nhận props. `HomePage` chỉ render nó khi `!catalogOnly`. Trong cùng file có hàm `export function excludeParam(cartItems): string` trả về tối đa 50 `productId` khác nhau, nối bằng dấu phẩy.

- [ ] **Step 1: Cài đặt `RecommendedSection`** theo spec mục 7.1:
  - Gọi API trong `useEffect([isAuthenticated, user?.userId])` với `AbortController`, tham số `{ limit: 8, exclude: excludeParam(cartItems) || undefined }`.
  - Hiển thị `items.filter(i => !cartIds.has(i.productId))`.
  - Không render gì (`return null`) khi chưa đăng nhập, khi lỗi, khi danh sách rỗng, hoặc khi `items.every(i => i.source === "POPULAR")`.
  - Đang tải thì hiện 4 ô `product-card skeleton`.
  - Markup giống mục catalog: `<section className="recommended-section" aria-labelledby="recommended-title">`, trong đó có `section-heading` với `<span className="eyebrow">DÀNH RIÊNG CHO BẠN</span>`, `<h2 id="recommended-title">Gợi ý cho bạn.</h2>`, `<p>Dựa trên những sản phẩm bạn đã xem và mua.</p>`, và `<div className="product-grid">` chứa các `ProductCard`.
- [ ] **Step 2: Đổi tiêu đề trong `ProductDetail`**: `similarProducts.some(p => p.source === "ALS") ? "Khách xem sản phẩm này cũng quan tâm" : "Có thể bạn cũng quan tâm"`.
- [ ] **Step 3: Chạy FRONTEND_CHECK**. Mong đợi: lint không có lỗi, build thành công.
- [ ] **Step 4: Kiểm tra tay** (`npm run dev` và backend đang chạy):
  - Đăng nhập tài khoản đã có gợi ý: mục hiện **dưới** "Đang được quan tâm" và **trên** danh mục sản phẩm.
  - Thêm một sản phẩm gợi ý vào giỏ: sản phẩm đó biến mất ngay.
  - Đăng xuất: mục không còn.
  - Mở `/products`: không có mục gợi ý.
  - Trong DevTools, chặn request `/recommendations/me`: trang chủ vẫn bình thường, không có thông báo lỗi.
  - Gọi `excludeParam` với 60 sản phẩm, có sản phẩm trùng: kết quả có đúng 50 ID khác nhau.
- [ ] **Step 5: Checkpoint**: FRONTEND_CHECK PASS.

---

### Task 11: Frontend tab "Khuyến nghị" trong dashboard admin

**Files:**
- Create: `frontend/src/components/RecommendationDashboard.jsx`
- Modify: `frontend/src/pages/AdminDashboardPage.jsx:223` (đọc `tab`), `:329-355` (`changeTab`, `tabKeys`), `:366-377` (tiêu đề và mô tả), `:400-431` (thêm nút tab thứ ba), và phần render panel; `frontend/src/App.css`

**Interfaces:**
- Consumes: 5 endpoint ở Task 9.
- Produces: `export default function RecommendationDashboard({ active })`. Component chỉ gọi API khi `active === true`, và có nút "Làm mới" riêng.

- [ ] **Step 1: Sửa `AdminDashboardPage`**:
  - `const tab = ["dataset", "recommend"].includes(searchParams.get("tab")) ? searchParams.get("tab") : "website"`.
  - `changeTab` ghi `?tab=` cho cả `dataset` lẫn `recommend`.
  - `tabKeys` di chuyển vòng qua `["website", "dataset", "recommend"]`; `Home` về phần tử đầu, `End` về phần tử cuối.
  - Nút `id="tab-recommend"` có `aria-controls="panel-recommend"`, icon `"bolt"` và chữ "Khuyến nghị".
  - Tiêu đề khi `tab === "recommend"`: "Hệ thống khuyến nghị"; mô tả: "Gợi ý sản phẩm từ hành vi người dùng bằng Spark MLlib (ALS)."
  - Panel `<section id="panel-recommend" role="tabpanel" aria-labelledby="tab-recommend" hidden={tab !== "recommend"}>` chứa `<RecommendationDashboard active={tab === "recommend"} />`. Panel này đặt **ngoài** điều kiện `errors.length === endpoints.length`, để lỗi của các endpoint cũ không ẩn tab mới.
- [ ] **Step 2: Cài đặt `RecommendationDashboard`** với 6 mục theo spec mục 7.3:
  - Gọi 5 API bằng `Promise.allSettled`; mỗi mục có trạng thái lỗi riêng.
  - Thời gian tương đối dùng `Intl.RelativeTimeFormat("vi", { numeric: "auto" })`.
  - Câu kết luận precision: `ratio = als / baseline`. Nếu `baseline > 0` và `ratio > 1` thì hiện `"ALS chính xác gấp ${ratio.toFixed(1)} lần"`, ngược lại hiện `"ALS chưa vượt mốc so sánh"`.
  - Khi chưa có dữ liệu, `PageState` hiện đúng lệnh `docker compose --profile bigdata run --rm spark-job recommend-dataset` hoặc `docker compose --profile bigdata run --rm spark-job recommend-scale`.
  - Biểu đồ khả năng mở rộng: mỗi hàng `width` theo phần trăm của `read_ms + train_ms + recommend_ms` lớn nhất; 3 đoạn màu dùng biến màu có sẵn trong `App.css`.
- [ ] **Step 3: Chạy FRONTEND_CHECK**. Mong đợi: PASS.
- [ ] **Step 4: Kiểm tra tay**:
  - Mở `?tab=recommend` trực tiếp: đúng tab. Phím ←/→/Home/End đi vòng qua 3 tab.
  - Tắt backend: tab mới hiện lỗi theo từng mục, tab cũ không bị ảnh hưởng thêm.
  - Đủ 6 mục khi đã chạy cả ba lệnh `recommend*`.
  - Màn hình rộng 400px không bị cuộn ngang (bảng nằm trong `table-scroll`).
- [ ] **Step 5: Checkpoint**: FRONTEND_CHECK PASS.

---

### Task 12: Script tạo dữ liệu demo

**Files:**
- Create: `scripts/seed_demo_behavior.py`, `scripts/test_seed_demo_behavior.py`

**Interfaces:**
- Consumes: `POST /api/auth/register` (409 khi email đã tồn tại) và `POST /api/auth/login`, cả hai trả `AuthResponse.token`; `GET /api/products`; `POST /api/events` với `{productId, eventType, quantity: 1, eventId}`; `POST /api/orders` với `{customerName, phone, shippingAddress, items: [{productId, quantity: 1, expectedUnitPrice}]}` kèm header `Idempotency-Key`.
- Produces (hàm thuần, test được, không gọi mạng):
  - `taste_groups(products: list[dict], groups: int = 3) -> list[list[dict]]`: 3 danh mục có nhiều sản phẩm `active` nhất.
  - `plan_customer(index: int, groups, all_products, rng: random.Random) -> dict`: trả về `{"email": f"demo{index}@example.test", "views": [...], "carts": [...], "order": [...]}`. Gồm 8 sản phẩm đúng gu và 2 sản phẩm khác; mỗi sản phẩm có 1–3 VIEW; 40% sản phẩm có ADD_TO_CART; đơn hàng gồm 2 sản phẩm đúng gu có `stockQuantity >= 5`.
  - `main(argv=None)` nhận các tham số `--base-url http://localhost:8080`, `--customers 10`, `--seed 42`, `--password demo123456`, `--no-orders`.

- [ ] **Step 1: Viết test lỗi** (`unittest`, chạy bằng Python trên máy):

```python
def test_groups_pick_largest_categories(self): ...
def test_plan_is_deterministic(self):
    self.assertEqual(plan_customer(1, g, p, random.Random(42)), plan_customer(1, g, p, random.Random(42)))
def test_order_skips_low_stock(self):          # mọi productId trong order có stockQuantity >= 5
def test_customer_index_round_robin(self):     # khách 1, 4, 7 cùng nhóm
```

- [ ] **Step 2: Chạy** `python -m unittest scripts/test_seed_demo_behavior.py -v`. Mong đợi: `ModuleNotFoundError`.
- [ ] **Step 3: Cài đặt** bằng `urllib.request` và `json`. Mỗi lời gọi HTTP lỗi thì in `f"Bỏ qua {mô tả}: HTTP {code}"` rồi tiếp tục. Khi có `--no-orders` thì không gọi `/orders`. Tên, số điện thoại, địa chỉ của đơn là `"Khách demo"`, `"0000000000"`, `"Địa chỉ demo"`. Cuối cùng in số sự kiện, số đơn, mật khẩu và lệnh `docker compose --profile bigdata run --rm spark-job recommend`.
- [ ] **Step 4: Chạy test**. Mong đợi: PASS.
- [ ] **Step 5: Checkpoint (chạy thật)**: chạy `python scripts/seed_demo_behavior.py` hai lần. Lần hai không có lỗi 409 hiện ra (vì đã chuyển sang đăng nhập). Sau đó chạy `spark-job recommend`: có một dòng `SHOP` + `SUCCESS` với `users >= 10`.

---

### Task 13: Tài liệu và kiểm tra đầu cuối

**Files:**
- Modify: `Ubuntu/README.md` (mục "Luồng khuyến nghị": sơ đồ, thứ tự đọc `recommendation_core.py` → `recommend_shop.py` → `recommend_dataset.py`, các lệnh chạy), `README.md` (4 lệnh mới, script demo, bảng biến môi trường ở spec mục 11, giải thích ngắn về kiến trúc hướng Lambda)

- [ ] **Step 1: Viết tài liệu**, câu chữ và lệnh lấy đúng từ spec.
- [ ] **Step 2: Chạy kịch bản demo** theo spec mục 9.4, đánh dấu từng dòng kiểm tra. Trường hợp `stop namenode`: dòng `FAILED` xuất hiện, tab admin chuyển đỏ, `/me` vẫn trả gợi ý cũ.
- [ ] **Step 3: Checkpoint cuối**: SPARK_TEST, BACKEND_TEST và FRONTEND_CHECK đều PASS; `docker compose --profile bigdata config --quiet` thoát với mã 0.
