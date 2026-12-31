# Thiết kế: Hệ thống khuyến nghị sản phẩm bằng Spark MLlib (ALS)

Ngày: 2026-11-02
Trạng thái: chờ duyệt

## 1. Mục tiêu và phạm vi

Thêm chức năng gợi ý sản phẩm dựa trên hành vi người dùng vào hệ thống Big Data hiện có.
Đề tài là **xây dựng hệ thống khuyến nghị trong Big Data**: trọng tâm là luồng xử lý dữ liệu lớn
(Kafka → HDFS → Spark → MySQL → API). ALS của Spark MLlib được dùng như một thuật toán phân tán có sẵn,
không phải đối tượng nghiên cứu mô hình.

### Kết quả cần đạt

1. Khách đã đăng nhập thấy mục **"Gợi ý cho bạn"** trên trang chủ, nằm dưới mục "Đang được quan tâm".
2. Mọi khách thấy **"Sản phẩm tương tự"** trên trang chi tiết, tính từ hành vi (ALS) và dùng luật cũ làm dự phòng.
3. Admin có tab **"Khuyến nghị"** trong dashboard: trạng thái huấn luyện, kết quả so sánh trên dataset 2019-Oct,
   biểu đồ khả năng mở rộng, lịch sử chạy, mẫu sản phẩm tương tự.
4. Có script tạo dữ liệu demo gửi hành vi qua API thật.

### Không làm trong phạm vi này

- Thử nhiều cấu hình hoặc tinh chỉnh siêu tham số ALS.
- Ghi lại việc khách bấm vào gợi ý, đo hiệu quả online hoặc A/B test.
- Admin bấm nút để huấn luyện lại.
- Gợi ý cá nhân hoá cho khách chưa đăng nhập (sự kiện có `userId = null` không dùng để huấn luyện).
- Mục "Sản phẩm bạn đã xem" (lịch sử).

### Các quyết định đã chốt

| Chủ đề | Quyết định |
|---|---|
| Thuật toán | ALS implicit (`pyspark.ml.recommendation.ALS`, `implicitPrefs=True`) |
| Nguồn dữ liệu | Hai pipeline dùng chung code: **dataset 2019-Oct** (đánh giá, dashboard) và **sự kiện shop** (gợi ý trên web) |
| Cách phục vụ | **Cách A**: Spark tính sẵn top-N, ghi MySQL bằng snapshot; backend chỉ đọc, lọc và ghép dự phòng |
| Huấn luyện shop | Container chạy định kỳ, mỗi `RECOMMEND_INTERVAL_MINUTES` (mặc định 30), mỗi lần một `spark-submit` mới |
| Điều chỉnh kèm cách A | (1) bảng lịch sử chạy + cảnh báo gợi ý cũ; (2) backend lọc sản phẩm đã mua, đang trong giỏ, hết hàng và ghép dự phòng; (3) pipeline dataset chỉ ghi đánh giá và mẫu, không ghi gợi ý cho mọi user |
| Phạm vi ML | Một cấu hình cố định, chỉ so với mốc "phổ biến nhất" bằng precision@10 |
| Trọng tâm Big Data | Đo thời gian từng bước, thử khả năng mở rộng 10k/50k/100k user, trình bày theo kiến trúc hướng Lambda |

## 2. Kiến trúc

```
                ┌─ Speed layer (có sẵn): kafka_to_hdfs → analytics_streaming_to_mysql → product_statistics ─┐
Web → Backend → Kafka → HDFS events/                                                                          ├→ MySQL → API → Web
                └─ Batch layer (MỚI):    recommend_shop.py (ALS, mỗi 30 phút) → user_/product_recommendations ┘

HDFS dataset/processed/2019-Oct → recommend_dataset.py → recommendation_runs + bigdata_similar_products → Dashboard
```

Gọi là "theo hướng Lambda" vì mỗi lớp tính một kết quả khác nhau (thống kê và gợi ý), không phải
cùng một kết quả rồi ghép lại như định nghĩa chặt.

## 3. Dữ liệu và cách tính điểm

### 3.1. Nguồn dữ liệu

| | Pipeline SHOP | Pipeline DATASET |
|---|---|---|
| Đọc từ | HDFS `events/` | HDFS `dataset/processed/2019-Oct` |
| Cột | `userId`, `productId`, `eventType`, `event_time`, `eventId` | `userId`, `productId`, `eventType`, `event_time` |
| Hành vi | VIEW, ADD_TO_CART, PURCHASE, ORDER_CANCELLED | VIEW, ADD_TO_CART, PURCHASE |
| Lọc | bỏ `userId` null; `dropDuplicates(["eventId"])` | không lọc thêm |

### 3.2. Trọng số

Trọng số được **tính từ tỷ lệ chuyển đổi** trên tập huấn luyện của dataset, theo đơn vị cặp (user, product):

- `rate_view` = tỷ lệ cặp có VIEW cũng có PURCHASE
- `rate_cart` = tỷ lệ cặp có ADD_TO_CART cũng có PURCHASE
- `w_view = 1`
- `w_cart = min(rate_cart / rate_view, ALS_MAX_WEIGHT)`
- `w_purchase = min(1 / rate_view, ALS_MAX_WEIGHT)`
- `w_cancel = −w_purchase`
- `ALS_MAX_WEIGHT` mặc định 20, để mua hàng không lấn át hoàn toàn các tín hiệu khác.
  Nếu `rate_view = 0` thì dùng mặc định.

Mặc định khi chưa có lần chạy DATASET thành công: `1 / 3 / 5 / −5`.
Pipeline SHOP đọc trọng số và `alpha` từ dòng `pipeline='DATASET' AND status='SUCCESS'` mới nhất trong `recommendation_runs`.

### 3.3. Tính điểm quan tâm

1. Mỗi sự kiện có trọng số theo loại. Đếm theo **số lần**, không nhân `quantity`.
2. Chỉ ở SHOP: nhân với `0.5 ^ (số ngày tính từ event_time đến lúc chạy / ALS_HALF_LIFE_DAYS)`, mặc định 30 ngày.
3. Cộng theo cặp `(user, product)`. Bỏ cặp có tổng ≤ 0.
4. `rating = log(1 + tổng)`.
5. Bỏ dòng có `userId` hoặc `productId` vượt int32 (ALS yêu cầu), ghi log số dòng bị bỏ.
   Không dùng `StringIndexer`, để giữ ID thật.

### 3.4. Giới hạn kích thước cho DATASET

1. Chia theo thời gian: tập huấn luyện là `event_time < 2019-10-25`, tập kiểm tra là phần còn lại.
2. Lọc k-core trên tập huấn luyện: user ≥ 5 sản phẩm, sản phẩm ≥ 5 user, lặp 2 vòng.
3. Lấy mẫu tối đa `ALS_DATASET_MAX_USERS` user (mặc định 100.000, `seed=42`).

## 4. Các job Spark (`Ubuntu/`)

### 4.1. File

| File | Vai trò |
|---|---|
| `recommendation_core.py` | Hàm thuần, không có `main()`: tính trọng số chuyển đổi, tính điểm, lọc k-core, tạo ALS, top-N, độ giống nhau giữa sản phẩm, precision@10, mốc phổ biến, đo thời gian |
| `recommend_dataset.py` | Job dataset (cũng chạy chế độ `--scale-run`) |
| `recommend_shop.py` | Job shop, chạy một lần rồi thoát |
| `tests/test_recommendation_core.py`, `tests/test_mysql_snapshot_keys.py` | Test `unittest` |

Viết theo phong cách đang có: docstring đầu file, `main()` chia bước đánh số, gọi `main()` ở cuối file.

### 4.2. Cấu hình ALS

`rank=32`, `regParam=0.1`, `maxIter=10`, `seed=42`, `implicitPrefs=True`, `coldStartStrategy="drop"`.
`alpha` lấy từ lần chạy DATASET; mặc định và giá trị dùng cho DATASET là 40 (theo Hu, Koren & Volinsky 2008).

### 4.3. `recommend_dataset.py`

1. Đọc `dataset/processed/2019-Oct`.
2. Chia theo thời gian, tính `rate_view`, `rate_cart` và trọng số trên tập huấn luyện.
3. Tính điểm, lọc k-core, lấy mẫu.
4. Huấn luyện ALS.
5. Đáp án đúng: với user có trong tập huấn luyện đã lọc, các sản phẩm có ADD_TO_CART hoặc PURCHASE trong tập kiểm tra.
   Tối đa 20.000 user kiểm tra (`seed=42`). Không loại sản phẩm đã tương tác trước đó.
6. `recommendForUserSubset(test_users, 10)` → `RankingEvaluator(metricName="precisionAtK", k=10)`.
7. Mốc so sánh: 10 sản phẩm có nhiều ADD_TO_CART + PURCHASE nhất trong tập huấn luyện, giống nhau cho mọi user, cùng chỉ số.
8. Nếu không có `--scale-run`: lấy 20 sản phẩm phổ biến nhất có trong mô hình, tính cosine giữa từng sản phẩm đó với mọi sản phẩm
   trong mô hình, lấy top 10, kèm `brand` và `categoryCode` của cả hai. Công bố `bigdata_similar_products` bằng `publish_snapshots`.
9. Thêm một dòng `recommendation_runs` (`pipeline = 'DATASET'` hoặc `'SCALE'`).
   Nếu lỗi: thêm dòng `FAILED` kèm `error_message`, rồi thoát với mã khác 0.

Ở chế độ `--scale-run`, `write_ms` là null, và dashboard chỉ vẽ 3 bước: đọc, huấn luyện, tính gợi ý.

### 4.4. `recommend_shop.py`

1. Đọc cấu hình từ `recommendation_runs` (mục 3.2).
2. Đọc `events/`, lọc, tính điểm có giảm dần theo thời gian.
3. Nếu số user < 2, số sản phẩm < 2, hoặc số cặp < `ALS_SHOP_MIN_INTERACTIONS` (mặc định 10):
   thêm dòng `SKIPPED`, thoát với mã 0, giữ nguyên bảng gợi ý cũ.
4. Huấn luyện ALS.
5. `recommendForAllUsers(20)` → `user_recommendations`.
6. Chuẩn hoá vector sản phẩm (L2), tính cosine bằng `crossJoin`, bỏ chính nó, lấy top 20 mỗi sản phẩm qua `row_number()`
   → `product_recommendations`. Nếu số sản phẩm > `ALS_SHOP_EXACT_MAX_ITEMS` (mặc định 5.000) thì dùng
   `BucketedRandomProjectionLSH.approxSimilarityJoin` trên vector đã chuẩn hoá, với `cosine = 1 − d² / 2`.
7. Công bố hai bảng trong **một** lần `publish_snapshots`.
8. Thêm dòng `SUCCESS` vào `recommendation_runs`. Nếu lỗi thì thêm dòng `FAILED` và thoát với mã khác 0.

### 4.5. Đo thời gian

Mỗi lần chạy ghi `input_events`, `interactions`, `users`, `items`, `partitions` (số partition của DataFrame đầu vào),
và `read_ms` (đọc HDFS và tính điểm), `train_ms`, `recommend_ms` (top-N, độ giống nhau, đánh giá), `write_ms` (ghi MySQL).
Mỗi bước gọi một action (`count()` hoặc `cache()` + `count()`) trước khi bấm giờ kết thúc, vì Spark tính lười.

### 4.6. Sửa `mysql_snapshot.py`

Giá trị trong `KEYS` có thể là chuỗi (một cột) hoặc tuple (nhiều cột). Kiểm tra null dùng mọi cột trong khoá;
kiểm tra trùng dùng `groupBy(*cột)`. Thêm vào `KEYS`:

- `user_recommendations`: `("user_id", "rank_no")`
- `product_recommendations`: `("product_id", "rank_no")`
- `bigdata_similar_products`: `("product_id", "rank_no")`

`recommendation_runs` **không** đi qua snapshot. Bảng này chỉ thêm dòng mới qua JDBC `mode("append")`.

### 4.7. `run_analytics.sh`

| Lệnh | Hành động |
|---|---|
| `recommend` | `submit recommend_shop.py` |
| `recommend-loop` | lặp: `submit recommend_shop.py \|\| echo ...`; `sleep RECOMMEND_INTERVAL_MINUTES*60` |
| `recommend-dataset` | `submit recommend_dataset.py` |
| `recommend-scale` | với mỗi giá trị trong `ALS_SCALE_STEPS` (mặc định `10000 50000 100000`): `ALS_DATASET_MAX_USERS=<n> submit recommend_dataset.py --scale-run` |

Cập nhật dòng `Usage`.

### 4.8. Compose (`docker/compose/spark.yaml`)

```yaml
spark-recommend:
  <<: *spark
  profiles: [bigdata]
  restart: unless-stopped
  command: [recommend-loop]
  environment:
    <<: *spark-environment
    RECOMMEND_INTERVAL_MINUTES: ${RECOMMEND_INTERVAL_MINUTES:-30}
```

Khối `environment` dùng lại anchor `&spark-environment` vốn chưa được dùng.
Backend (`docker/compose/backend.yaml`) thêm `RECOMMEND_STALE_MINUTES: ${RECOMMEND_STALE_MINUTES:-90}`.
Thêm các biến mới vào `.env.example`.

## 5. MySQL

Bảng do Hibernate tạo từ entity (`ddl-auto=update`), giống các bảng `bigdata_*`.
Cột tên `rank_no` vì `RANK` là từ khoá dành riêng trong MySQL 8.

| Bảng | Cột | Khoá chính |
|---|---|---|
| `user_recommendations` | `user_id` BIGINT, `rank_no` INT, `product_id` BIGINT, `score` DOUBLE, `generated_at` DATETIME | (`user_id`, `rank_no`) |
| `product_recommendations` | `product_id` BIGINT, `rank_no` INT, `similar_product_id` BIGINT, `score` DOUBLE, `generated_at` DATETIME | (`product_id`, `rank_no`) |
| `bigdata_similar_products` | `product_id`, `rank_no`, `similar_product_id`, `score`, `product_brand`, `product_category`, `similar_brand`, `similar_category`, `generated_at` | (`product_id`, `rank_no`) |
| `recommendation_runs` | xem bên dưới | `run_id` tự tăng |

`recommendation_runs`:
`run_id`, `pipeline` (`SHOP`/`DATASET`/`SCALE`), `status` (`SUCCESS`/`FAILED`/`SKIPPED`), `started_at`, `finished_at`,
`error_message` VARCHAR(500), `input_events`, `interactions`, `users`, `items`, `partitions`,
`read_ms`, `train_ms`, `recommend_ms`, `write_ms`,
`weight_view`, `weight_cart`, `weight_purchase`, `weight_cancel`, `alpha`, `rank_param`, `reg_param`,
`view_purchase_rate`, `cart_purchase_rate`, `precision_at_10`, `baseline_precision_at_10`.
Chỉ mục: (`pipeline`, `status`, `finished_at`).

## 6. Backend

### 6.1. Code mới

- `entity/`: `UserRecommendation`, `ProductRecommendation` (dùng `@IdClass`), `BigDataSimilarProduct`, `RecommendationRun`.
- `repository/`: 4 repository tương ứng. Thêm vào `CustomerOrderRepository` một truy vấn lấy ID sản phẩm user đã mua
  trong các đơn có `order_status <> 'CANCELLED'` (join `orders` và `order_details`).
- `service/RecommendationService.java`: logic `/me` và `/similar`. `ProductService.getSimilarProducts` gọi sang service này;
  phần tính theo luật cũ chuyển thành hàm dự phòng.
- `controller/RecommendationController.java`: `/api/recommendations/me`.
- `BigDataController`: thêm 5 endpoint admin.
- `dto/`: `RecommendationResponse`, `RecommendedProductResponse`, `RecommendationStatusResponse`.
  `SimilarProductResponse` thêm trường `String source`.

### 6.2. `GET /api/recommendations/me?limit=8&exclude=12,45`

- Bắt buộc đăng nhập (`authService.authenticate`), nếu không thì 401.
- `limit` từ 1 đến 20, mặc định 8, ngoài khoảng thì 400. `exclude` là danh sách số nguyên dương cách nhau bằng dấu phẩy;
  sai định dạng thì 400, chỉ dùng 50 ID đầu.
- Các bước:
  1. Đọc tối đa 20 dòng `user_recommendations` của user, sắp theo `rank_no`.
  2. Bỏ sản phẩm `active = false`, `stockQuantity <= 0`, đã mua (đơn không huỷ), có trong `exclude`.
  3. Nếu thiếu thì lấy thêm từ `ProductService.getFeaturedProducts()` theo thứ tự, áp dụng cùng điều kiện, không trùng.
  4. Cắt còn `limit` sản phẩm.
- Kết quả: `{ generatedAt, items: [ { productId, productName, categoryId, brand, price, stockQuantity, description, imageUrl, source, score } ] }`.
  `source` là `"ALS"` hoặc `"POPULAR"`; `score` là null khi `POPULAR`.
  `generatedAt` lấy từ dòng gợi ý của user, null nếu user chưa có trong bảng.

### 6.3. `GET /api/products/{id}/similar` (giữ nguyên URL)

1. Đọc tối đa 20 dòng `product_recommendations`, bỏ sản phẩm ngừng bán hoặc hết hàng, lấy 4 sản phẩm.
2. Thiếu thì lấy thêm bằng luật cũ, không trùng.
3. `source`: `"ALS"` hoặc `"RULE"`. `similarityScore`: `round(score × 100)` với ALS, giữ cách tính cũ với luật.

### 6.4. Endpoint admin (đều gọi `requireAdmin`)

| Endpoint | Trả về |
|---|---|
| `GET /api/bigdata/recommendations/status` | `{ lastSuccessAt, lastStatus, lastError, stale }` cho pipeline SHOP. `stale = lastSuccessAt == null` hoặc cũ hơn `RECOMMEND_STALE_MINUTES` |
| `GET /api/bigdata/recommendations/runs?pipeline=SHOP&limit=20` | các lần chạy, mới nhất trước; `limit` từ 1 đến 100 |
| `GET /api/bigdata/recommendations/evaluation` | dòng DATASET + SUCCESS mới nhất, hoặc 204 nếu chưa có |
| `GET /api/bigdata/recommendations/scale` | với mỗi giá trị `users`, dòng SCALE + SUCCESS mới nhất, sắp theo `users` |
| `GET /api/bigdata/recommendations/similar-samples` | toàn bộ `bigdata_similar_products`, sắp theo `product_id`, `rank_no` |

## 7. Frontend

### 7.1. `components/RecommendedSection.jsx` (mới)

- Đặt trong `HomePage` **dưới** mục "Đang được quan tâm" và **trên** mục tất cả sản phẩm. Chỉ render khi đã đăng nhập và không phải `catalogOnly`.
- Gọi `/recommendations/me?limit=8&exclude=<ID trong giỏ>` khi mount hoặc khi đổi `user.userId`, có `AbortController`.
- Lọc lại trên client theo `cartItems` hiện tại, không gọi API lại.
- Dạng lưới `product-grid` dùng `ProductCard`, giống phần tất cả sản phẩm. Tiêu đề "Gợi ý cho bạn",
  phụ đề "Dựa trên những sản phẩm bạn đã xem và mua".
- Đang tải: skeleton 4 ô. Lỗi, không còn sản phẩm, hoặc toàn bộ là `POPULAR`: không render gì.

### 7.2. `pages/ProductDetail.jsx`

Nếu có ít nhất một sản phẩm `source === "ALS"` thì tiêu đề mục tương tự là "Khách xem sản phẩm này cũng quan tâm";
nếu không thì giữ tiêu đề hiện tại.

### 7.3. Tab "Khuyến nghị" trong dashboard admin

- `AdminDashboardPage.jsx`: tab thứ ba với `?tab=recommend`, cùng cách điều hướng bằng bàn phím; render `<RecommendationDashboard />`.
- `components/RecommendationDashboard.jsx` (mới): tự gọi 5 endpoint admin khi tab đang mở. Lỗi của endpoint nào chỉ ảnh hưởng mục đó.
  1. Trạng thái: xanh (ổn), vàng (`stale`), đỏ (`lastStatus = FAILED`); thời gian dạng "12 phút trước"; nút "Làm mới".
  2. Sơ đồ tĩnh kiến trúc hướng Lambda.
  3. Đánh giá dataset: tỷ lệ chuyển đổi và trọng số, cấu hình ALS, kích thước dữ liệu, hai thanh precision@10 (ALS và phổ biến nhất)
     kèm câu kết luận "gấp x lần" hoặc "ALS chưa vượt mốc so sánh". Chưa có dữ liệu thì hiện `PageState` kèm lệnh `recommend-dataset`.
  4. Khả năng mở rộng: thanh xếp chồng bằng CSS (đọc / huấn luyện / tính gợi ý) theo số user, kèm bảng số liệu.
     Chưa có dữ liệu thì hiện `PageState` kèm lệnh `recommend-scale`.
  5. Lịch sử chạy SHOP: `data-table` trong `table-scroll`.
  6. Mẫu sản phẩm tương tự: mỗi sản phẩm kèm 3 sản phẩm tương tự nhất, dạng "hãng · danh mục (điểm)".
- `App.css`: style mới dùng lại biến màu có sẵn.

## 8. Script tạo dữ liệu demo

`scripts/seed_demo_behavior.py`, Python 3, chỉ dùng thư viện chuẩn (`urllib`, `json`, `uuid`, `random`, `argparse`).

- Tham số: `--base-url` (mặc định `http://localhost:8080`), `--customers` (10), `--seed` (42),
  `--password` (mặc định `demo123456`), `--no-orders`.
- Gu: lấy `GET /api/products`, chọn 3 danh mục có nhiều sản phẩm đang bán nhất; khách được chia vòng tròn vào 3 nhóm.
- Mỗi khách `demo<i>@example.test`, tên "Khách demo <i>":
  1. Đăng ký; nếu trả 409 thì đăng nhập. Lấy `token`.
  2. 8 sản phẩm đúng gu và 2 sản phẩm khác: mỗi sản phẩm gửi 1–3 VIEW; 40% có thêm ADD_TO_CART (`eventId` là UUID mới).
  3. Nếu không có `--no-orders`: tạo một đơn gồm 2 sản phẩm đúng gu có `stockQuantity >= 5`, `quantity = 1`,
     `expectedUnitPrice` lấy từ giá hiện tại, header `Idempotency-Key` là UUID. Tên, số điện thoại, địa chỉ ghi "Khách demo".
- Cuối cùng in ra số sự kiện, số đơn, mật khẩu demo và lệnh chạy `recommend` tiếp theo.
- Lỗi HTTP thì in thông báo kèm mã lỗi và bỏ qua thao tác đó, không dừng cả script.

## 9. Kiểm thử

### 9.1. Spark (`unittest`, `SparkSession` `local[1]`, không cần HDFS hay MySQL)

Tính điểm (trọng số, mua rồi huỷ thì bị loại, trùng `eventId`, bỏ `userId` null); giảm dần theo thời gian (30 ngày còn một nửa);
k-core; trọng số chuyển đổi trên dữ liệu đã biết kết quả, kể cả giới hạn `ALS_MAX_WEIGHT` và trường hợp `rate_view = 0`;
top-N (không gợi ý chính nó, `rank_no` liên tục từ 1, cosine trong [0, 1]); bỏ ID vượt int32;
kiểm tra thiếu dữ liệu trả `SKIPPED`; khoá ghép trong `mysql_snapshot`.

```powershell
docker compose --profile bigdata run --rm --no-deps --entrypoint python3 spark-job -m unittest discover -s Ubuntu/tests
```

### 9.2. Backend (`RecommendationTests.java`, JUnit + Mockito + `MockMvc` standalone như `EventValidationTests`)

`/me`: 401; bảng trống; lọc (hết hàng, ngừng bán, đã mua, đơn `CANCELLED` không bị loại, `exclude`); ghép dự phòng không trùng và ALS đứng trước;
`limit` và `exclude` không hợp lệ thì 400; quá 50 ID thì cắt.
`/similar`: ALS trước, luật sau, `source` và `similarityScore` đúng.
`/status`: `stale` khi null hoặc quá hạn. Endpoint admin chặn người không phải admin.

### 9.3. Frontend

`npm run lint`, `npm run build`, và kiểm tra tay theo kịch bản 9.4.

### 9.4. Kịch bản demo đầu cuối

1. `docker compose --profile bigdata up -d --build --wait`
2. `run --rm spark-job dataset`, rồi `recommend-dataset`, rồi `recommend-scale`
3. `python scripts/seed_demo_behavior.py`, rồi `run --rm spark-job recommend`
4. Kiểm tra:
   - Khách demo đã đăng nhập: mục gợi ý nghiêng về danh mục của nhóm mình, không có sản phẩm đã mua.
   - Thêm một sản phẩm gợi ý vào giỏ: sản phẩm đó biến mất khỏi mục gợi ý ngay.
   - Đăng xuất: không có mục gợi ý.
   - Trang chi tiết có tiêu đề "Khách xem sản phẩm này cũng quan tâm"; sản phẩm mới tạo thì dùng tiêu đề cũ và luật cũ.
   - Tab "Khuyến nghị" hiện đủ 6 mục, trạng thái xanh.
   - `docker compose stop namenode` rồi chạy `recommend`: có dòng `FAILED`, trạng thái đỏ, web vẫn hiện gợi ý cũ.
     Mở lại `namenode` và chạy `recommend`: trạng thái xanh trở lại.

## 10. Tài liệu

- `Ubuntu/README.md`: mục "Luồng khuyến nghị" (sơ đồ, thứ tự đọc file, lệnh chạy).
- `README.md`: 4 lệnh mới, script demo, các biến môi trường mới.

## 11. Biến môi trường mới

| Biến | Mặc định | Dùng ở |
|---|---|---|
| `RECOMMEND_INTERVAL_MINUTES` | 30 | `spark-recommend` |
| `RECOMMEND_STALE_MINUTES` | 90 | backend |
| `ALS_DATASET_MAX_USERS` | 100000 | `recommend_dataset.py` |
| `ALS_SCALE_STEPS` | `10000 50000 100000` | `run_analytics.sh` |
| `ALS_SHOP_MIN_INTERACTIONS` | 10 | `recommend_shop.py` |
| `ALS_SHOP_EXACT_MAX_ITEMS` | 5000 | `recommend_shop.py` |
| `ALS_HALF_LIFE_DAYS` | 30 | `recommend_shop.py` |
| `ALS_MAX_WEIGHT` | 20 | `recommend_dataset.py` |

## 12. Rủi ro đã biết

- Gợi ý cũ tối đa khoảng một chu kỳ (30 phút) cộng thời gian chạy job. Đã giảm bằng cách lọc lúc đọc ra và cảnh báo khi quá cũ.
- Khách mới và sản phẩm mới chưa có gợi ý cho tới lần huấn luyện sau; trong thời gian đó dùng phần dự phòng.
- Trọng số học từ dataset của một cửa hàng khác, chỉ là ước lượng cho shop.
- Lúc `spark-recommend` đang huấn luyện, nó tranh CPU với các job streaming.
- Script demo tạo đơn hàng thật và trừ tồn kho thật (có `--no-orders` để tắt).
