# Bối cảnh dự án: Ecommerce + Big Data + hệ thống khuyến nghị

> File này dùng để đưa cho một trợ lý AI (ví dụ Claude trên web) đọc nhanh và hiểu dự án.
> Cập nhật lần cuối: 26/11/2026. Chi tiết vận hành đầy đủ nằm trong `docs/HUONG_DAN_VAN_HANH.md`.

## 1. Dự án là gì

Đồ án **"Xây dựng hệ thống khuyến nghị trong Big Data"**: một website bán đồ điện tử
(ElectroStore) thu thập hành vi người dùng (xem, thêm giỏ, mua, hủy đơn), đẩy qua
Kafka → HDFS, xử lý bằng Spark, rồi đưa kết quả (thống kê, gợi ý sản phẩm) trở lại web.

**Trọng tâm đề tài là Big Data, không phải AI.** Phần máy học giữ ở mức tối thiểu: một
cấu hình ALS cố định, đánh giá bằng precision@10 so với mốc "gợi ý sản phẩm phổ biến
nhất". Điểm nhấn khi trình bày là: kiến trúc Lambda, pipeline Kafka/HDFS/Spark, xử lý
dataset 42 triệu sự kiện trên tài nguyên nhỏ, đo thời gian từng bước và khả năng mở rộng.

Toàn bộ chạy bằng Docker Compose trên một máy Windows (Docker Desktop, WSL2).

## 2. Công nghệ

| Lớp | Công nghệ |
| --- | --- |
| Frontend | React 19, Vite 8, React Router 7, axios, CSS thuần (không Redux, không UI kit), nginx phục vụ bản build |
| Backend | Spring Boot 4.1, Java 17, Spring Data JPA (`ddl-auto=update`), Spring Kafka |
| Database | MySQL 8.0.44 |
| Message queue | Kafka 3.9.1 (KRaft, topic `ecommerce-events`) |
| Lưu trữ lớn | HDFS (Hadoop 3.4.1: namenode, datanode) |
| Xử lý | Spark 3.5.6 (PySpark, MLlib ALS), chạy `local[2]`, heap 768 MB mỗi container |
| Hạ tầng | Docker Compose ≥ 2.20.3, file tách trong `docker/compose/*.yaml`, ghép bằng `include` |

## 3. Kiến trúc tổng thể (hướng Lambda)

```text
Trình duyệt ──▶ nginx (frontend, :8088) ──/api──▶ Spring Boot (:8080) ──▶ MySQL
                                                      │
                                     ghi event_outbox (cùng transaction nghiệp vụ)
                                                      │ OutboxPublisher
                                                      ▼
                                                Kafka: ecommerce-events
                                                      │ kafka_to_hdfs.py (streaming)
                                                      ▼
                                            HDFS /bigdata/ecommerce/events (Parquet)
                        ┌─────────────────────────────┴─────────────────────────────┐
        Speed layer: analytics_streaming_to_mysql.py               Batch layer: recommend_shop.py (ALS, mỗi 30 phút)
                     → product_statistics (MySQL)                               → user_recommendations,
                                                                                  product_recommendations (MySQL)
                        └─────────────────────────────┬─────────────────────────────┘
                                      Serving layer: MySQL → Spring Boot API → React
```

Nhánh phân tích dataset riêng (offline, chạy tay):

```text
data/2019-Oct.csv.gz → HDFS dataset/raw → dataset_etl.py → dataset/processed/2019-Oct (Parquet, 1,5 GB)
   → dataset_analysis.py + dataset_analytics_to_mysql.py → bảng bigdata_* (dashboard Big Data)
   → recommend_dataset.py → đánh giá ALS, mẫu sản phẩm tương tự, trọng số → recommendation_runs
   → recommend_dataset.py --scale-run → đo thời gian theo số user
```

Dataset 2019-Oct là dataset hành vi thương mại điện tử đa ngành (Kaggle): 42.448.764 sự
kiện, 3.308.390 user, 164.402 sản phẩm. File gốc không nằm trong Git.

## 4. Các service Docker

| Service | Vai trò | Ghi chú |
| --- | --- | --- |
| `mysql` | Database chính | Cổng Windows 13307. Import `ecommerce_bigdata.sql` chỉ khi volume trống |
| `kafka`, `kafka-storage-init` | Message queue | Cổng 9092 |
| `backend` | Spring Boot API | Cổng 8080 |
| `frontend` | nginx + bản build React | Cổng 8088, chuyển `/api/*` sang backend |
| `namenode`, `datanode`, `hdfs-init` | HDFS | Profile `bigdata`. UI 9870. `./data` gắn vào namenode tại `/dataset` |
| `spark-stream` | Kafka → HDFS (streaming) | Profile `bigdata` |
| `spark-analytics` | HDFS → `product_statistics` (streaming) | Profile `bigdata` |
| `spark-recommend` | Huấn luyện ALS trên dữ liệu shop mỗi `RECOMMEND_INTERVAL_MINUTES` (30) | Profile `bigdata` |
| `spark-job` | Chạy job một lần: `dataset`, `recommend`, `recommend-dataset`, `recommend-scale`, `realtime` | Profile `tools` |

- Mọi service chạy lâu dài đều `restart: unless-stopped`, nên tự bật lại khi Docker Desktop khởi động.
- Mọi cổng chỉ bind vào `127.0.0.1`. Tất cả nằm trong mạng bridge `ecommerce-bigdata-network`.
- Bốn service Spark dùng chung image `ecommerce-bigdata-spark:3.5.6`. **Code `Ubuntu/` được chép
  vào image lúc build**, nên sửa code Spark phải build lại image, kể cả với `spark-job`.
- `run_analytics.sh` ở thư mục gốc chọn job và gọi `spark-submit`.

## 5. Cấu trúc thư mục chính

```text
backend/                 Spring Boot (controller, service, repository, entity, dto)
frontend/                React + Vite, nginx.conf
Ubuntu/                  Các job PySpark + tests/ (unittest, SparkSession local[1])
docker/compose/          Từng nhóm service: mysql, kafka, backend, frontend, hdfs, spark
docker/spark/Dockerfile  Image Spark (connector Kafka/JDBC đóng gói sẵn, numpy)
scripts/                 seed_demo_behavior.py: tạo hành vi demo qua API thật
data/                    Chỗ đặt dataset (bị gitignore, chỉ giữ .gitkeep)
docs/superpowers/        Spec và plan của tính năng ALS (2026-11-02)
compose.yaml, .env       .env chứa mật khẩu, bị gitignore; mẫu là .env.example
```

## 6. Backend

**Controller và API chính:**

| Controller | Endpoint | Ghi chú |
| --- | --- | --- |
| `AuthController` | `POST /api/auth/register`, `login`, `logout`, `change-password`; `GET/PUT /api/auth/me` | Token tự sinh lưu bảng `auth_tokens` (24 giờ), gửi qua `Authorization: Bearer` |
| `ProductController` | `GET /api/products`, `/featured`, `/{id}`, `/{id}/similar`; POST/PUT/DELETE (admin) | `/api/products` trả **toàn bộ**, chưa phân trang |
| `UploadController` | `POST /api/admin/uploads/product-image` (multipart `file`, ADMIN) | JPG/PNG/WEBP ≤ 2 MB, kiểm tra byte đầu file; lưu tên UUID vào volume `product-uploads`, trả `/uploads/products/<uuid>.<ext>` |
| `CatalogController` | `/api/categories`, `/api/brands` | Ghi cần ADMIN, có `expectedVersion` chống ghi đè |
| `OrderController` | `POST /api/orders` (cần `Idempotency-Key`), `GET /api/orders`, `/api/admin/orders`, `PATCH /api/orders/{id}/status` | Trạng thái PENDING → CONFIRMED → SHIPPING → DELIVERED, hoặc CANCELLED (hoàn tồn kho). Thanh toán chỉ có COD |
| `EventController` | `POST /api/events` | Frontend gửi VIEW (tối đa 1 lần/30 phút cho mỗi người và sản phẩm), ADD_TO_CART, REMOVE_FROM_CART |
| `UserManagementController` | `GET /api/admin/users`, `PATCH /api/admin/users/{id}/active` | Không khóa được ADMIN. Khóa sẽ xóa mọi phiên của tài khoản đó |
| `BigDataController`, `StatisticController` | `/api/bigdata/*`, `/api/statistics/products` | Dashboard, chỉ ADMIN |
| `RecommendationController` | `GET /api/recommendations/me?limit=&exclude=` | Gợi ý cho user đang đăng nhập |
| `RecommendationAdminController` | `/api/bigdata/recommendations/{status,runs,evaluation,scale,similar-samples}` | Tab "Khuyến nghị" của admin |

**Sự kiện hành vi:** `VIEW`, `ADD_TO_CART`, `REMOVE_FROM_CART`, `PURCHASE`, `ORDER_CANCELLED`. ALS bỏ các
lượt thêm giỏ trước lần xóa gần nhất của cùng khách và sản phẩm. Backend ghi vào
bảng `event_outbox` trong cùng transaction với nghiệp vụ, rồi `OutboxPublisher` gửi lên
Kafka (outbox pattern, có retry). Outbox bắt đầu ghi từ 22/10/2026; hành vi trước đó không có
trong HDFS.

**`RecommendationService`:**
- `forUser`: lấy gợi ý ALS; bỏ sản phẩm đã mua, đang trong giỏ (`exclude`), hết hàng; thiếu
  thì bù bằng sản phẩm phổ biến. Mỗi item có `source` = `ALS` hoặc `POPULAR`.
- `similarTo`: ALS trước; thiếu thì dùng luật cũ (cùng danh mục, hãng, giá gần).

**Test backend:** JUnit + MockMvc standalone + Mockito, khoảng 250 test, chạy `mvn -f backend/pom.xml test`.

## 7. Frontend

- **Trang khách:** `HomePage` (dùng cho cả `/` và `/products` qua prop `catalogOnly`), `ProductDetail`,
  `CartPage`, `CheckoutPage`, `OrdersPage`, `OrderDetailPage`, `ProfilePage` (sửa hồ sơ, đổi mật khẩu),
  `LoginPage` (đăng nhập xong về `/`), `RegisterPage`.
- **Trang admin:** `AdminDashboardPage` (tab Big Data và tab "Khuyến nghị" = `RecommendationDashboard.jsx`),
  `AdminProductsPage`, `AdminProductFormPage`, `AdminCatalogPage`, `OrdersPage admin`, `AdminUsersPage`.
- **State:** React Context (`AuthContext`, `CartContext`, `CatalogContext`), không dùng Redux.
- **Trang chủ theo người dùng:** khách và user chưa có gợi ý ALS thấy hero, "Đang được quan tâm" và lưới
  tất cả sản phẩm. User đã có gợi ý ALS thấy hero, "Đang được quan tâm", "Gợi ý cho bạn" (tối đa 8,
  `RecommendedSection.jsx`), không có lưới; tất cả sản phẩm nằm ở `/products`. Logic ở
  `lib/recommendations.js` (`personalRecommendations`).
- Frontend chưa có bộ test. Kiểm tra bằng `npm run build` và `npm run lint` (oxlint).

## 8. Hệ thống khuyến nghị (Spark MLlib ALS)

**Mã nguồn:** `Ubuntu/recommendation_core.py` (hàm dùng chung), `recommend_shop.py`,
`recommend_dataset.py`, `recommendation_store.py` (lịch sử chạy), `mysql_snapshot.py`
(ghi bảng tạm rồi `RENAME` để công bố nguyên tử).

**Điểm quan tâm:** `rating = log(1 + Σ trọng số)` theo cặp (user, sản phẩm); cặp có tổng ≤ 0 bị bỏ.
Dữ liệu shop có giảm dần theo thời gian (half-life 30 ngày). Trọng số mặc định 1 / 3 / 5 / −5
(xem / giỏ / mua / hủy); job shop dùng trọng số của lần `recommend-dataset` thành công gần nhất.

**ALS:** `implicitPrefs`, rank 32, regParam 0,1, maxIter 10, alpha 40, seed 42, `coldStartStrategy=drop`.
Top 20 gợi ý mỗi user. Sản phẩm tương tự bằng cosine trên `itemFactors`: tính chính xác khi
≤ 5000 sản phẩm, nhiều hơn thì dùng `BucketedRandomProjectionLSH`.

**Job shop (`recommend_shop.py`):** đọc HDFS events, bỏ khách chưa đăng nhập và sự kiện trùng
`eventId`, cần ≥ 2 user, ≥ 2 sản phẩm, ≥ 10 tương tác (nếu không thì `SKIPPED`, giữ gợi ý cũ).
Lỗi thì ghi `FAILED`, web vẫn dùng gợi ý cũ. Không có ngưỡng tối thiểu cho từng user: chỉ cần một
sự kiện là user được tính ở lần chạy sau. User không có sự kiện nào thì không có gợi ý (cold start).

**Job dataset (`recommend_dataset.py`):**
1. Chia theo thời gian tại 25/10/2019 00:00 UTC (train 1–24/10, test 25–31/10).
2. **Lấy mẫu user trước mọi phép gộp** (bắt buộc vì 768 MB heap không gộp nổi toàn bộ dataset):
   ước lượng số user bằng `approx_count_distinct`, giữ user có `xxhash64(userId) % k == 0`,
   rồi cắt chính xác để không vượt `ALS_DATASET_MAX_USERS` (100000).
3. Trên mẫu: tính trọng số từ tỷ lệ chuyển đổi (xem → mua, giỏ → mua, trần `ALS_MAX_WEIGHT=20`),
   điểm quan tâm, k-core k = 5 (2 vòng).
4. Huấn luyện ALS, tính precision@10 trên tối đa 20000 user test, so với mốc "phổ biến nhất".
5. Ghi 200 mẫu sản phẩm tương tự cho 20 sản phẩm phổ biến (`bigdata_similar_products`).
   Hãng/danh mục chỉ lấy cho các sản phẩm cần hiển thị.

**Kết quả đo ngày 16/11/2026** (42,4 triệu sự kiện, `local[2]`, 768 MB):

| Lấy mẫu | User sau k-core | Sản phẩm | Đọc + lấy mẫu | Huấn luyện | Gợi ý + đánh giá | precision@10 ALS | Phổ biến nhất |
| --- | --- | --- | --- | --- | --- | --- | --- |
| ~10k | 2.207 | 1.988 | 63,4 s | 5,4 s | 8,3 s | 4,76% | 2,20% |
| ~50k | 14.707 | 10.567 | 69,8 s | 11,8 s | 11,7 s | 3,52% | 2,01% |
| ~100k | 31.273 | 19.015 | 92,8 s | 17,3 s | 13,7 s | 3,25% | 2,06% |

ALS chính xác gấp khoảng 1,6 lần mốc so sánh ở mức 100k. Trọng số tính được: xem 1, giỏ 20,
mua 20 (tỷ lệ xem → mua 2,39%, giỏ → mua 51,1%). Giỏ và mua cùng chạm trần 20; theo tỷ lệ thật
thì giỏ ≈ 21, mua ≈ 42.

**Bảng MySQL của phần khuyến nghị:** `user_recommendations`, `product_recommendations`,
`recommendation_runs` (lịch sử: pipeline SHOP/DATASET/SCALE, trạng thái, số user/sản phẩm,
thời gian từng bước, trọng số, precision), `bigdata_similar_products`.

## 9. Quy ước làm việc

- Ngôn ngữ: giao tiếp, comment, commit message bằng **tiếng Việt**. Commit theo dạng
  `feat(...)`, `fix(...)`, `docs: ...`.
- Quy trình: chốt thiết kế với chủ dự án trước khi code; viết test đỏ trước (TDD); sửa lỗi phải
  tìm nguyên nhân gốc trước. Không push, merge hay xóa dữ liệu khi chưa được đồng ý.
- Không bao giờ commit `.env` hay file dataset.
- Test Spark (gắn thư mục `Ubuntu/` trực tiếp, không cần HDFS/MySQL):

  ```powershell
  docker run --rm -e PYTHONPATH=/workspace/Ubuntu:/opt/spark/python:/opt/spark/python/lib/py4j-0.10.9.7-src.zip `
    -v "${PWD}/Ubuntu:/workspace/Ubuntu" -w /workspace --entrypoint python3 `
    ecommerce-bigdata-spark:3.5.6 -m unittest discover -s Ubuntu/tests -t Ubuntu
  ```

  Hiện có 53 test Spark, tất cả đều qua.

## 10. Cách chạy nhanh

```powershell
docker compose --profile bigdata up -d --wait --wait-timeout 300          # thêm --build khi đã sửa code
docker compose --profile bigdata run --rm spark-job recommend              # huấn luyện ALS shop ngay
docker compose --profile bigdata run --rm spark-job recommend-dataset      # đánh giá trên dataset
docker compose --profile bigdata run --rm spark-job recommend-scale        # đo mở rộng
python scripts/seed_demo_behavior.py                                       # tạo hành vi cho demo1..demo10
```

Web: http://localhost:8088, admin: `/admin/dashboard`, API: http://localhost:8080. Nếu chia sẻ ra
ngoài bằng ngrok thì trỏ vào cổng **8088** (nginx), không phải 8080.

## 11. Trạng thái hiện tại và việc còn lại

**Đã xong:** web bán hàng đầy đủ (giỏ, đặt hàng COD, quản lý đơn), đổi mật khẩu, admin quản lý
sản phẩm, danh mục, đơn, người dùng; pipeline sự kiện outbox → Kafka → HDFS → Spark; dashboard
Big Data; ALS cho shop chạy định kỳ; đánh giá và đo mở rộng trên dataset 2019-Oct; hướng dẫn
triển khai VPS (Caddy, HTTPS) trong README.

**Thay đổi chưa commit (26/11/2026):** phần sửa lỗi thiếu bộ nhớ của `recommend_dataset.py`
(lấy mẫu bằng hàm băm, `similar_samples` gọn hơn), test tương ứng và README. Git trên máy cần đặt
lại `user.name`/`user.email` trước khi commit.

**Đề xuất tiếp theo (chưa làm):**
1. "Sản phẩm đã xem gần đây" cho khách, tận dụng sự kiện VIEW.
2. Phân trang `GET /api/products` (hiện trả toàn bộ, lọc trên trình duyệt).
3. Có thể nâng `ALS_MAX_WEIGHT` (khoảng 50) để phân biệt thêm giỏ và mua.

**Đã cân nhắc và không làm:** vai trò nhân viên (STAFF), thanh toán online, mã giảm giá, gửi email,
quên mật khẩu. Lý do: tốn công mà không phục vụ trọng tâm Big Data.

**Hạn chế đã biết:**
- Spark chỉ có 768 MB heap mỗi container; mọi phép gộp trên toàn bộ dataset phải tránh.
- Docker Desktop chỉ có khoảng 8 GB RAM; ổ ảo Docker nằm ở ổ C (khoảng 39 GB).
- Bốn tài khoản cũ (tạo trước 22/10/2026) không có sự kiện trong HDFS nên chưa có gợi ý ALS.
- Một số điểm nhỏ còn để lại: thông báo khi mốc so sánh bằng 0, hiển thị múi giờ trên dashboard,
  `recommend-loop` chưa có timeout, gợi ý theo luật cũ có thể hiện sản phẩm hết hàng.
