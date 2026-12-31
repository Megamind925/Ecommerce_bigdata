# Hướng dẫn vận hành chi tiết

Tài liệu này giữ toàn bộ chi tiết kỹ thuật; phần giới thiệu ngắn nằm ở [README](../README.md).

Dự án gồm React/Vite, Spring Boot (Java 17), MySQL, Kafka và các job PySpark/HDFS.
Tên project Compose là `ecommerce-bigdata-docker`, tách biệt với các bộ Compose cũ.
Docker Desktop cần ở chế độ Linux containers. Không cần cài Java, Maven, Node, Kafka,
Hadoop hoặc Spark trên Windows. Lần đầu Docker sẽ tải image và dependency nên mất
thời gian hơn các lần sau.

Cấu hình service được tách trong `docker/compose/`; `compose.yaml` dùng `include`
để ghép chúng thành một project. Cần Docker Compose 2.20.3 trở lên. Các lệnh chạy
bên dưới vẫn giữ nguyên. Xem [cách tổ chức service và network](../docker/compose/README.md).

## Khởi động

Chạy PowerShell tại thư mục dự án. Nếu chưa có `.env`:

```powershell
Copy-Item .env.example .env
```

Đặt mật khẩu MySQL trong `.env`. File này được bỏ qua bởi Git và Docker build.
Nếu đã có `.env` do bước cài đặt tạo ra thì giữ nguyên file đó.

Chạy web cùng MySQL và Kafka:

```powershell
docker compose up -d --build --wait
```

Chạy đầy đủ web và Big Data:

```powershell
docker compose --profile bigdata up -d --build --wait --wait-timeout 300
```

| Địa chỉ mặc định | Chức năng |
| --- | --- |
| http://localhost:8088 | Website |
| http://localhost:8088/admin/dashboard | Dashboard (cần tài khoản ADMIN) |
| http://localhost:8080/api/products | Backend API |
| http://localhost:8080/actuator/health/readiness | Trạng thái backend và database |
| http://localhost:9870 | HDFS NameNode UI (khi bật `bigdata`) |
| localhost:13307 | MySQL Docker từ Windows |
| localhost:9092 | Kafka từ Windows |

Các cổng chỉ bind vào loopback của máy này. Đổi cổng trong `.env` nếu đang được dùng,
sau đó chạy lại Compose. Bên trong mạng Docker, các dịch vụ dùng `mysql:3306`,
`kafka:9092`, `namenode:9000`; các cổng Windows không ảnh hưởng đến kết nối này.

Tất cả service được gắn rõ ràng vào mạng bridge `ecommerce-bigdata-network`,
không dùng mạng `default`. Docker cấp IP riêng cho từng container; ứng dụng kết nối
bằng tên service để không phụ thuộc IP. Chạy `docker network inspect ecommerce-bigdata-network`
để xem các container và địa chỉ IP hiện tại.

MySQL tự tạo database và user từ `.env`, sau đó import `ecommerce_bigdata.sql`
**chỉ khi volume database còn trống**. Dump chỉ chứa dữ liệu mẫu: 22 sản phẩm, thống kê
và đơn hàng mẫu, cùng hai tài khoản `admin@example.test` / `admin123456` (ADMIN) và
`customer@example.test` / `customer123456` (CUSTOMER). Có thể đăng ký thêm tài khoản
CUSTOMER trên giao diện. Backend bổ sung bảng còn thiếu qua Hibernate.

`POST /api/orders` yêu cầu `Authorization: Bearer <token>` của tài khoản đang hoạt động.
Backend lấy chủ đơn hàng từ token; body chỉ cần thông tin nhận hàng và `items`.
Trường `userId` từ client cũ được bỏ qua. Frontend tự gửi token đã đăng nhập.
Mỗi lần xác nhận gửi thêm header `Idempotency-Key` (16–100 ký tự chữ, số, `_`, `-`)
và `expectedUnitPrice` trong từng item. Retry cùng tài khoản, key và nội dung trả lại
đơn đã tạo, không trừ kho/gửi PURCHASE lần nữa. Dùng lại key cho nội dung khác trả `409`.
Frontend giữ key qua lỗi mạng và tải lại trang. Khi giá thay đổi, backend trả `409`;
giao diện cập nhật giỏ và yêu cầu người mua kiểm tra, xác nhận lại giá mới.
JSON có số lượng/mã dạng thập phân bị từ chối, không làm tròn xuống số nguyên.
Trang đặt hàng tự điền họ tên, số điện thoại và địa chỉ đã lưu trong tài khoản.
Người mua có thể sửa thông tin người nhận cho từng đơn; các chỉnh sửa này không
thay đổi hồ sơ tài khoản. Trường chưa có thông tin vẫn để trống để bổ sung.
Nhấn biểu tượng/tên tài khoản trên thanh đầu trang để mở `/profile`. Trang cá nhân
hiển thị hồ sơ và cho chỉnh sửa họ tên, số điện thoại, địa chỉ qua **Chỉnh sửa thông tin → Lưu thay đổi**;
**Huỷ** bỏ bản đang sửa. Email đăng nhập hiển thị chỉ đọc. Hồ sơ được lưu trong bảng `users`
bằng `PUT /api/auth/me`, chỉ cập nhật tài khoản xác định từ token; không nhận ID tài khoản đích.
API kiểm tra độ dài/định dạng và chỉ ghi ba trường liên hệ, giữ nguyên quyền và thông tin đăng nhập.
Lưu thành công cập nhật tên trên thanh đầu trang, cache người dùng và phần tự điền đặt hàng ngay.
Lỗi lưu giữ lại nội dung để thử lại; đơn hàng đã tạo giữ nguyên thông tin người nhận cũ.
Các API `/api/statistics/products` và `/api/bigdata/*` yêu cầu quyền ADMIN:
thiếu token, token sai hoặc hết hạn trả `401`; tài khoản CUSTOMER hoặc đã khóa trả `403`.

Đặt hàng khóa các sản phẩm theo thứ tự ID cho tới khi transaction kết thúc; chức năng
sửa/xóa sản phẩm cũng dùng khóa khi đọc để cập nhật. Sản phẩm ngừng bán hoặc thiếu
tồn kho trả `409` kèm thông báo; toàn bộ đơn bị từ chối nếu có một sản phẩm không hợp lệ.
Số lượng phải dương, được gộp theo mã sản phẩm và kiểm tra tràn số trước khi đọc tồn kho.
Giới hạn mặc định là 1.000 đơn vị/mỗi mã/mỗi đơn; chỉnh `ORDER_MAX_QUANTITY_PER_PRODUCT`
trong `.env` rồi tạo lại container backend để đổi giới hạn.

Khi bấm thêm vào giỏ, frontend đọc lại tồn kho và kiểm tra tổng số lượng đã có trong
giỏ cộng với lần thêm mới. Hết hàng, vượt tồn hoặc không kiểm tra được tồn kho đều
giữ nguyên giỏ; sự kiện `ADD_TO_CART` chỉ được gửi sau khi thêm thành công.
Thêm giỏ chưa giữ hàng; backend vẫn kiểm tra và trừ tồn kho khi tạo đơn.

Quản lý sản phẩm tại `/admin/products` bằng tài khoản ADMIN. Trang thêm/sửa hỗ trợ
tên, danh mục, thương hiệu, giá, tồn kho, mô tả và đường dẫn ảnh có xem trước.
Danh sách quản trị hỗ trợ tìm theo tên/mã/hãng không dấu, lọc danh mục/hãng/tồn kho
và sắp xếp theo tên, giá hoặc tồn kho. Bộ lọc lưu trong URL và được giữ khi quay lại
từ trang thêm/sửa sản phẩm.
Ảnh dùng URL `http`/`https`, đường dẫn nội bộ `/images/...` hoặc ảnh tải lên (xem mục Ảnh sản phẩm), tối đa 255 ký tự.
Xóa là xóa mềm: sản phẩm ngừng hiển thị và không thể đặt mua, dữ liệu đơn hàng cũ vẫn còn.
`PUT /api/products/{id}` yêu cầu `expectedStockQuantity` bằng tồn kho tại lúc mở form.
Backend so sánh giá trị này sau khi khóa sản phẩm; nếu tồn kho đã thay đổi thì trả `409`
và không cập nhật. Giao diện giữ bản nhập và cho phép tải lại dữ liệu mới nhất trước khi lưu.

### Đơn hàng và danh mục/hãng

Khách xem lịch sử, lọc và mở chi tiết tại `/orders`. ADMIN quản lý tại `/admin/orders`.
Luồng trạng thái: `PENDING → CONFIRMED → SHIPPING → DELIVERED`. Khách được hủy khi
còn `PENDING`; ADMIN được hủy ở `PENDING` hoặc `CONFIRMED`. Đơn đã giao hoặc hủy
không chuyển tiếp. API `PATCH /api/orders/{id}/status` nhận `status` và `expectedStatus`.
Huỷ đơn khoá đơn trước, hoàn kho và ghi sự kiện trong cùng transaction. Huỷ đồng thời
hoặc gửi lại không hoàn kho hai lần. Chi tiết lưu tên/ảnh/đơn giá tại lúc mua;
đơn cũ chưa có snapshot dùng thông tin sản phẩm hiện tại.

ADMIN xem, tìm và khóa tài khoản khách tại `/admin/users` (`GET /api/admin/users`,
`PATCH /api/admin/users/{id}/active`). Không khóa được tài khoản ADMIN. Khóa sẽ xóa mọi
phiên đăng nhập của tài khoản đó; đơn hàng cũ giữ nguyên.

ADMIN tạo/sửa/ngừng sử dụng danh mục và hãng tại `/admin/catalog`. API công khai
`GET /api/categories`, `GET /api/brands` chỉ trả mục đang dùng. `?all=true` và các
thao tác ghi yêu cầu ADMIN. Sửa gửi `expectedVersion`; dữ liệu cũ trả `409`.
Không ngừng sử dụng mục còn sản phẩm đang bán. Đổi tên hãng cập nhật tên trên sản phẩm,
không ghi đè tồn kho. Form sản phẩm chọn từ dữ liệu này, có liên kết tạo thêm và tải lại.
Backend khởi tạo `catalog_entries` từ danh mục/hãng cũ, giữ ID danh mục và nối `brand_id`;
chạy lại không ghi đè tên đã sửa. Không cần xoá volume hoặc import lại SQL.

### Ảnh sản phẩm

Trong form sản phẩm, ADMIN bấm **"Chọn ảnh từ máy"** để tải ảnh JPG, PNG hoặc WEBP
(tối đa 2 MB) qua `POST /api/admin/uploads/product-image` (multipart, trường `file`).
Backend nhận diện loại ảnh bằng các byte đầu file, không tin đuôi file, rồi lưu với tên
UUID vào volume `product-uploads` (`/app/uploads/products`). API trả `{"url":
"/uploads/products/<uuid>.jpg"}` và form tự điền đường dẫn này vào `imageUrl`. nginx
chuyển `/uploads/` sang backend; ảnh còn nguyên khi build lại container. Vẫn có thể dán
URL `https://...` hoặc dùng ảnh có sẵn trong `frontend/public/images/products/`.
Ảnh đã tải lên nhưng không gắn vào sản phẩm nào vẫn nằm trong volume (chưa tự dọn).

## Luồng sự kiện

Code Spark nằm trong thư mục `Ubuntu/`. Xem [hướng dẫn đọc code theo từng bước](../Ubuntu/README.md)
để theo dõi hai job streaming và ba bước batch dataset.

```mermaid
flowchart LR
  Browser[React / Nginx] --> Backend[Spring Boot]
  Backend --> MySQL
  Backend --> Outbox[event_outbox trong MySQL]
  Outbox --> Publisher[Publisher sau commit]
  Publisher --> Kafka
  Kafka --> Stream[Streaming 1: kafka_to_hdfs.py]
  Stream --> HDFS
  HDFS --> Analytics[Streaming 2: analytics_streaming_to_mysql.py]
  Analytics --> Statistics[MySQL product_statistics]
  Statistics --> API[Spring Boot API]
  API --> Dashboard[React Dashboard / sản phẩm nổi bật]
```

Backend khai báo topic `ecommerce-events` bằng `KafkaTopicConfig`. Khi khởi động,
Spring KafkaAdmin kết nối tới Kafka và tạo topic nếu chưa tồn tại (1 partition,
1 replica). Producer dùng cùng cấu hình tên topic để gửi sự kiện VIEW,
ADD_TO_CART, REMOVE_FROM_CART, PURCHASE và ORDER_CANCELLED. Compose chờ Kafka healthy trước khi chạy backend;
Spark chờ backend healthy trước khi đọc topic. `spring.kafka.admin.fail-fast=true`
khiến backend dừng khởi động nếu Kafka không sẵn sàng. Broker vẫn tắt cơ chế
tự tạo topic khi client truy cập tên chưa tồn tại; KafkaAdmin chủ động gọi API tạo topic.

`POST /api/events` chỉ nhận VIEW/ADD_TO_CART/REMOVE_FROM_CART của sản phẩm đang bán và trả `202` sau
khi ghi outbox. `userId` lấy từ token nếu có; khách chưa đăng nhập là anonymous.
PURCHASE/ORDER_CANCELLED chỉ phát sinh từ xử lý đơn hàng. Frontend chỉ gửi một VIEW cho mỗi
người và sản phẩm trong 30 phút (lưu trong `localStorage`), nên F5 không làm tăng lượt xem.
Khi khách xóa khỏi giỏ, ALS bỏ các lượt ADD_TO_CART trước đó của cặp khách và sản phẩm này;
số lượt thêm giỏ trên dashboard không giảm vì dùng để đo phễu chuyển đổi. Client có thể gửi UUID
`eventId` để retry cùng sự kiện; cùng ID nhưng nội dung khác trả `409`.
Publisher chỉ đọc sự kiện đã commit, chờ Kafka ACK rồi đánh dấu đã gửi. Lỗi broker
được retry với khoảng nghỉ tăng dần. Giao hàng sự kiện là **at least once**: nếu dừng
đúng sau ACK trước khi ghi trạng thái DB, sự kiện có thể gửi lại. Spark loại trùng
theo `eventId`; dữ liệu lịch sử chưa có ID vẫn giữ nguyên vì không thể xác định trùng chắc chắn.

`spark-stream` ghi sự kiện vào HDFS dưới dạng Parquet và lưu checkpoint lâu dài.
Sự kiện sai định dạng chuyển vào `/bigdata/ecommerce/events_rejected`; stream dừng
nếu Kafka mất offset cần đọc để tránh bỏ qua dữ liệu âm thầm. Event cũ chưa có ID được
gán ID từ topic/partition/offset. Spark đặt `dfs.replication=HDFS_REPLICATION` (mặc định 1
cho một DataNode). File cũ cần sửa riêng bằng `hdfs dfs -setrep -R 1 /bigdata/ecommerce/events`.
`spark-analytics` chạy liên tục bằng `analytics_streaming_to_mysql.py`, dùng
`readStream` đọc các file Parquet mới từ `/bigdata/ecommerce/events`. Checkpoint riêng
lưu tại `/bigdata/ecommerce/checkpoints/statistics`; checkpoint của Streaming 1 được giữ nguyên.
Nhịp kiểm tra mặc định là 5 giây (`ANALYTICS_TRIGGER_SECONDS`), mỗi micro-batch đọc tối đa
100 file (`ANALYTICS_MAX_FILES_PER_TRIGGER`). Streaming 1 vẫn có nhịp 10 giây;
độ trễ thực tế còn phụ thuộc thời gian xử lý và thao tác tải lại giao diện.
`ANALYTICS_INTERVAL_SECONDS` của vòng lặp batch cũ không còn được sử dụng.

Spark chuẩn hóa sự kiện, loại các ID đã xử lý và `groupBy(product_id)` để tính phần tăng/giảm
của từng micro-batch. Giao dịch MySQL cập nhật đồng thời `product_statistics`, tổng có dấu
trong `stream_statistics_totals` và sổ sự kiện `stream_statistics_events`.
`stream_statistics_state` lưu nguồn dữ liệu và phiên bản xử lý; các bảng hỗ trợ được tạo tự động.
Hai bảng `stream_statistics_event_stage` / `stream_statistics_delta_stage` dùng cho ghi JDBC tạm.
Lượt ghi thất bại được rollback, chạy lại không cộng trùng; sổ sự kiện vẫn chống trùng nếu
phải đọc lại từ checkpoint mới. Dữ liệu cũ thiếu `eventId` được nhận diện bằng file và nội dung,
giữ đủ số dòng giống nhau trong cùng file. Các file nguồn phải được giữ bất biến sau khi ghi.

Khi chưa có sự kiện hợp lệ, job giữ số liệu đã import. Micro-batch thành công đầu tiên
thay thống kê mẫu bằng số liệu từ HDFS, sau đó tiếp tục đọc bù lịch sử và chỉ cập nhật sản phẩm
có sự kiện mới. Đơn hủy được trừ khỏi lượt mua/số lượng; tổng có dấu giúp kết quả đúng cả khi
hủy đến trước sự kiện mua. API chỉ trả số mua tối thiểu bằng 0.
Không sửa/xóa riêng các bảng `stream_statistics_*` hoặc ghi đè `product_statistics` bằng snapshot
khi stream đang chạy; việc đổi nguồn hoặc xây dựng lại số liệu cần thực hiện cùng checkpoint.

Pipeline dataset vẫn dùng snapshot: ghi vào bảng tạm giữ cấu trúc/khóa của bảng đích,
chỉ khi tất cả ghi thành công mới đổi tên bảng nguyên tử trong MySQL.
Pipeline dataset công bố cả 6 bảng trong một lần đổi tên; top sản phẩm nhóm duy nhất theo
productId, lấy metadata mới nhất để tránh trùng khóa khi hãng/danh mục của sản phẩm thay đổi.

Các bảng `bigdata_*` trên dashboard được nạp từ dump hoặc pipeline dataset bên dưới;
job realtime cập nhật bảng `product_statistics`.

Chạy xử lý các file hiện có một lượt rồi thoát (cùng cơ chế chống trùng với stream,
checkpoint riêng tại `checkpoints/statistics-once`):

Lệnh này gọi `analytics_streaming_to_mysql.py --available-now`; không cần file trung gian.

```powershell
docker compose --profile bigdata run --rm spark-job realtime
```

Code trong `Ubuntu/` được **chép vào image Spark lúc build**, không gắn từ thư mục máy.
Sau khi sửa script phải build lại image, nếu không mọi container Spark, kể cả các lệnh
`spark-job` chạy một lần, vẫn chạy code cũ. Test Spark gắn thư mục trực tiếp nên vẫn qua,
dễ khiến tưởng job đã có code mới.

```powershell
docker compose --profile bigdata build spark-stream
docker compose --profile bigdata up -d --no-deps spark-stream spark-analytics spark-recommend
docker compose --profile bigdata logs -f spark-analytics
```

Bốn service Spark dùng chung image `ecommerce-bigdata-spark:3.5.6`, nên build một lần là đủ;
lệnh `run --rm spark-job ...` sau đó tự dùng image mới.

Dashboard hiện tải dữ liệu khi mở trang hoặc nhấn **Làm mới**; việc chuyển pipeline sang
streaming không tự bổ sung polling/SSE vào giao diện.

Spark chạy `local[2]` trong mỗi container, phù hợp chạy demo trên một máy.
`SPARK_MASTER` và `SPARK_DRIVER_MEMORY` có thể chỉnh trong `.env`.
Connector Kafka và JDBC được đóng gói sẵn trong image, không tải lại mỗi lần chạy job.

## Phân tích dataset 2019-Oct

Dataset gốc **không đi kèm repository**. Đặt file vào `data/2019-Oct.csv.gz`, sau đó:

```powershell
docker compose --profile bigdata exec -T namenode hdfs dfs -put -f /dataset/2019-Oct.csv.gz /bigdata/ecommerce/dataset/raw/2019-Oct.csv.gz
docker compose --profile bigdata run --rm spark-job dataset
```

Lệnh thứ hai chạy lần lượt ETL, phân tích, rồi ghi kết quả vào MySQL, bao gồm bảng
`bigdata_top_products`. Kết quả dataset trước đó trong HDFS/MySQL được thay thế.
Dataset đầy đủ cần thêm RAM, dung lượng đĩa và thời gian xử lý so với fixture nhỏ.

## Hệ thống khuyến nghị (Spark MLlib ALS)

Gợi ý sản phẩm được tính theo lô bằng ALS (implicit feedback) của Spark MLlib, rồi ghi
vào MySQL để backend đọc ra. Hệ thống tổ chức theo hướng kiến trúc Lambda:

```text
Web → Backend → Kafka → HDFS events/
  ├─ Speed layer (có sẵn): kafka_to_hdfs → analytics_streaming_to_mysql → product_statistics
  └─ Batch layer (ALS):    recommend_shop.py, mỗi 30 phút → user_recommendations, product_recommendations
Serving layer: MySQL → Spring Boot API → "Gợi ý cho bạn" (trang chủ), "Sản phẩm tương tự" (trang chi tiết)
```

Service `spark-recommend` (profile `bigdata`) tự huấn luyện lại mỗi `RECOMMEND_INTERVAL_MINUTES`.
Mỗi lần chạy là một `spark-submit` mới, chạy xong thì trả lại RAM. Các lệnh chạy tay:

| Lệnh | Việc làm |
| --- | --- |
| `docker compose --profile bigdata run --rm spark-job recommend` | Huấn luyện ngay trên sự kiện của shop |
| `docker compose --profile bigdata run --rm spark-job recommend-dataset` | Trên dataset 2019-Oct: tính trọng số từ tỷ lệ chuyển đổi, precision@10 của ALS so với mốc "phổ biến nhất", mẫu sản phẩm tương tự. Chạy sau lệnh `dataset` |
| `docker compose --profile bigdata run --rm spark-job recommend-scale` | Đo thời gian từng bước với 10k / 50k / 100k user |

Dataset có 42,4 triệu sự kiện và 3,3 triệu user, trong khi mỗi container Spark chỉ có
768 MB heap. Mọi phép gộp trên toàn bộ dataset, kể cả `distinct userId`, đều làm Spark hết
bộ nhớ, nên `recommend-dataset` **lấy mẫu user trước mọi phép gộp**:

1. Ước lượng tổng số user bằng HyperLogLog (`approx_count_distinct`, bộ nhớ cố định).
2. Giữ user có `xxhash64(userId) % k == 0`, với `k = ⌈tổng / ALS_DATASET_MAX_USERS⌉`. Đây là
   phép lọc từng dòng, không cần gộp hay sắp xếp. Cùng seed thì luôn ra cùng nhóm user.
3. Trên mẫu đã nhỏ, cắt chính xác để không vượt quá `ALS_DATASET_MAX_USERS`.

Tỷ lệ chuyển đổi (xem → mua, giỏ → mua) và trọng số được ước lượng trên nhóm mẫu này. Số
user thực tế xấp xỉ, không vượt quá giới hạn; các mức của `recommend-scale` cũng xấp xỉ.
Cột "user" trên dashboard là số user **sau k-core** (mỗi user và sản phẩm cần ít nhất 5
tương tác), nên nhỏ hơn số user lấy mẫu. Lấy mẫu chạy trên toàn bộ dataset nên bước đọc
gần như không đổi (khoảng 65–90 giây) ở mọi mức.

Kết quả đo ngày 16/11/2026 (42,4 triệu sự kiện, `local[2]`, 768 MB heap):

| Lấy mẫu | User sau k-core | Sản phẩm | Tương tác | Đọc + lấy mẫu | Huấn luyện | Gợi ý + đánh giá | precision@10 ALS | "Phổ biến nhất" |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ~10k | 2.207 | 1.988 | 23.490 | 63,4 s | 5,4 s | 8,3 s | 4,76% | 2,20% |
| ~50k | 14.707 | 10.567 | 197.402 | 69,8 s | 11,8 s | 11,7 s | 3,52% | 2,01% |
| ~100k | 31.273 | 19.015 | 449.369 | 92,8 s | 17,3 s | 13,7 s | 3,25% | 2,06% |

Trọng số tính được: xem 1, thêm giỏ 20, mua 20 (tỷ lệ xem → mua 2,39%, giỏ → mua 51,1%).
Giỏ và mua cùng chạm trần `ALS_MAX_WEIGHT=20`; theo tỷ lệ thật thì giỏ ≈ 21, mua ≈ 42.

Kết quả và lịch sử chạy hiển thị ở tab **Khuyến nghị** trong `/admin/dashboard`. Khi chưa
đủ dữ liệu, lần chạy được ghi `SKIPPED` và gợi ý cũ được giữ nguyên. Khi lỗi, lần chạy
được ghi `FAILED` và web vẫn dùng gợi ý cũ. Khách chưa có gợi ý hoặc sản phẩm mới sẽ dùng
sản phẩm nổi bật hoặc luật cũ (cùng danh mục, hãng, giá gần nhau).

Tạo hành vi demo (10 khách thuộc 3 nhóm gu, gửi qua API thật nên đi qua đủ Kafka → HDFS):

```powershell
python scripts/seed_demo_behavior.py
docker compose --profile bigdata run --rm spark-job recommend
```

Tài khoản `demo1..demo10@example.test`, mật khẩu `demo123456`. Script **tạo đơn hàng thật và
trừ tồn kho thật** (mỗi sản phẩm 1 cái, bỏ qua sản phẩm còn dưới 5 cái). Thêm `--no-orders`
để chỉ gửi lượt xem và thêm giỏ.

| Biến môi trường | Mặc định | Ý nghĩa |
| --- | --- | --- |
| `RECOMMEND_INTERVAL_MINUTES` | 30 | Chu kỳ huấn luyện của `spark-recommend` |
| `RECOMMEND_STALE_MINUTES` | 90 | Quá thời gian này dashboard cảnh báo gợi ý đã cũ |
| `ALS_SHOP_MIN_INTERACTIONS` | 10 | Số cặp (user, sản phẩm) tối thiểu để huấn luyện |
| `ALS_SHOP_EXACT_MAX_ITEMS` | 5000 | Vượt ngưỡng này thì tính sản phẩm tương tự bằng LSH |
| `ALS_HALF_LIFE_DAYS` | 30 | Tín hiệu hành vi giảm một nửa sau số ngày này |
| `ALS_DATASET_MAX_USERS` | 100000 | Số user tối đa lấy mẫu từ dataset |
| `ALS_MAX_WEIGHT` | 20 | Trọng số tối đa tính từ tỷ lệ chuyển đổi |
| `ALS_SCALE_STEPS` | `10000 50000 100000` | Các mức số user của `recommend-scale` |

Kiểm thử Spark của phần khuyến nghị (không cần HDFS hay MySQL):

```powershell
docker run --rm -e PYTHONPATH=/workspace/Ubuntu:/opt/spark/python:/opt/spark/python/lib/py4j-0.10.9.7-src.zip `
  -v "${PWD}/Ubuntu:/workspace/Ubuntu" -w /workspace --entrypoint python3 `
  ecommerce-bigdata-spark:3.5.6 -m unittest discover -s Ubuntu/tests -t Ubuntu
python -m unittest scripts/test_seed_demo_behavior.py
```

Chi tiết từng job: [Ubuntu/README.md](../Ubuntu/README.md#luồng-khuyến-nghị-als).

## Triển khai lên VPS

Hosting dùng chung không chạy được Docker nên cần VPS Linux. Chạy toàn bộ hệ thống
(profile `bigdata`) có tổng `mem_limit` khoảng 9 GB, nên chọn VPS Ubuntu 12–16 GB RAM.
Phần dưới dùng `shop.example.com` làm ví dụ; trỏ bản ghi A của tên này về IP VPS trước
khi bật HTTPS.

Cài Docker, Caddy và firewall. Các cổng Compose chỉ bind vào loopback, vì vậy MySQL,
Kafka và HDFS UI không lộ ra internet; Caddy là điểm vào duy nhất.

```bash
apt update && apt upgrade -y
curl -fsSL https://get.docker.com | sh
apt install -y caddy
ufw allow OpenSSH && ufw allow 80 && ufw allow 443 && ufw enable
```

Lấy mã nguồn và tạo `.env` riêng trên VPS:

```bash
git clone <url-repo> /opt/ecommerce && cd /opt/ecommerce
cp .env.example .env
```

Trong `.env`, đặt mật khẩu mạnh cho `MYSQL_ROOT_PASSWORD`, `MYSQL_PASSWORD` trước lần
chạy đầu tiên và khai báo domain. Backend dùng danh sách này để nhận request `POST`,
`PUT`, `PATCH`, `DELETE` từ trình duyệt khác địa chỉ. Khi chạy sau Caddy hoặc ngrok,
nginx giữ nguyên `X-Forwarded-Proto: https` của proxy ngoài nên request từ chính trang
web được coi là cùng địa chỉ; danh sách này chủ yếu cần cho domain khác trang web.

```bash
APP_CORS_ALLOWED_ORIGINS=https://shop.example.com
```

Khởi động toàn bộ hệ thống. Nếu cần phân tích dataset, tải file vào `data/` trên VPS
vì thư mục này không nằm trong Git.

```bash
docker compose --profile bigdata up -d --build --wait --wait-timeout 300
```

Thay nội dung `/etc/caddy/Caddyfile` rồi chạy `systemctl reload caddy`. Caddy tự xin
và gia hạn chứng chỉ HTTPS.

```text
shop.example.com {
    reverse_proxy 127.0.0.1:8088
}
```

Cập nhật phiên bản mới và sao lưu database:

```bash
git pull
docker compose --profile bigdata up -d --build --wait --wait-timeout 300

docker compose exec -T mysql sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction "$MYSQL_DATABASE"' \
  > "backup-$(date +%F).sql"
```

Lưu bản sao lưu ra ngoài VPS. Không dùng `down -v` khi cập nhật vì lệnh này xóa volume.
Mật khẩu của hai tài khoản mẫu được công khai trong tài liệu này, nên **đổi mật khẩu
`admin@example.test` ngay sau lần chạy đầu tiên** trên VPS (trang cá nhân → Đổi mật khẩu).

## Kiểm tra và vận hành

Kiểm thử tự động xác thực đặt hàng, quản lý sản phẩm và phân quyền thống kê (giả lập repository/Kafka,
không cần khởi động MySQL hoặc Kafka):

```powershell
mvn -f backend/pom.xml test
```

Các trường hợp gồm thiếu/sai/hết hạn token, tài khoản bị khóa, CUSTOMER bị chặn,
ADMIN đọc thống kê và việc bỏ qua `userId` giả mạo trong body đặt hàng.
Kiểm thử đơn hàng còn bao gồm số lượng không hợp lệ, tổng số lượng vượt giới hạn,
tràn số, sản phẩm ngừng bán, hết hàng và thông báo khi không lấy được khóa.
Kiểm thử quản lý sản phẩm bao gồm quyền ADMIN cho cả ba thao tác, dữ liệu không hợp lệ,
tồn kho dạng thập phân/tràn số, xóa mềm và form sửa có tồn kho đã lỗi thời.

Kiểm thử đặt hàng đồng thời dùng MySQL tạm riêng, dữ liệu nằm trong RAM và Kafka
được giả lập. Bộ test chỉ chấp nhận database `ecommerce_stock_test` trên loopback:

```powershell
try {
    docker compose -f docker/tests/compose.stock-test.yaml up -d --wait --wait-timeout 120
    if ($LASTEXITCODE -ne 0) { throw "Không khởi động được MySQL kiểm thử" }
    $stockTestEndpoint = docker compose -f docker/tests/compose.stock-test.yaml port mysql 3306
    if ($LASTEXITCODE -ne 0) { throw "Không đọc được cổng MySQL kiểm thử" }
    $env:STOCK_TEST_JDBC_URL = "jdbc:mysql://$($stockTestEndpoint.Trim())/ecommerce_stock_test?useSSL=false&allowPublicKeyRetrieval=true"
    mvn -f backend/pom.xml "-Dtest=OrderStockConcurrencyTests" test
} finally {
    Remove-Item Env:STOCK_TEST_JDBC_URL -ErrorAction SilentlyContinue
    docker compose -f docker/tests/compose.stock-test.yaml down
}
```

Khi không có `STOCK_TEST_JDBC_URL`, lớp test đồng thời tự bỏ qua. Không trỏ biến này
vào database ứng dụng; container kiểm thử không dùng các volume dữ liệu của dự án.
Lớp này cũng kiểm tra idempotency đồng thời, giá thay đổi, hoàn kho đúng một lần,
rollback huỷ đơn, phân quyền lịch sử đơn, snapshot sản phẩm, outbox ACK/retry và migration danh mục.
`ProfileManagementTests` kiểm tra API hồ sơ, phân quyền và dữ liệu sai; lớp MySQL còn
kiểm tra lưu hồ sơ đúng tài khoản, giữ thông tin đăng nhập, tài khoản khác và đơn hàng cũ.
Kiểm thử Spark dùng cùng MySQL tạm (chạy trước lệnh `down`, không chạy đồng thời Maven):

```powershell
docker compose --profile bigdata build spark-stream
docker compose -f docker/tests/compose.stock-test.yaml -f docker/tests/compose.spark-test.yaml run --rm spark-test
docker compose -f docker/tests/compose.stock-test.yaml -f docker/tests/compose.spark-test.yaml run --rm streaming-test
```

Fixture Spark chỉ chấp nhận database `ecommerce_stock_test`, dùng thư mục checkpoint local tạm;
không ghi sự kiện hoặc dataset vào HDFS của ứng dụng. Kiểm tra cả lỗi ghi snapshot,
giữ khóa chính, metadata đổi theo thời gian, loại trùng và phục hồi checkpoint cũ.
Fixture `streaming-test` đọc Parquet thật qua `readStream`, kiểm tra khởi động khi chưa có
file, tăng dần theo file mới, replay checkpoint, dữ liệu cũ thiếu ID, sự kiện trùng/xung đột,
hủy đến trước mua và rollback MySQL rồi phục hồi đúng một lần.

```powershell
docker compose --profile bigdata ps -a
docker compose logs -f backend
docker compose --profile bigdata logs -f spark-stream spark-analytics
```

Kiểm tra HTTP công khai và việc chặn truy cập thống kê khi chưa đăng nhập:

```powershell
python docker/tests/smoke.py
```

Kiểm tra thêm đăng ký, đăng nhập, đặt hàng và việc chặn CUSTOMER đọc thống kê:

```powershell
python docker/tests/smoke.py --write
```

Để kiểm tra cả dữ liệu dashboard và luồng Big Data, cung cấp token đăng nhập ADMIN
còn hiệu lực qua biến môi trường (không ghi token vào source code):

```powershell
$env:SMOKE_ADMIN_TOKEN = "<token đăng nhập của ADMIN>"
python docker/tests/smoke.py --write --wait-analytics 300
```

Chế độ `--write` tạo một tài khoản và đơn hàng thử, trừ một sản phẩm trong database
Docker và gửi sự kiện Kafka. Fixture `docker/tests/sample-events.csv` dành cho kiểm
thử dataset: sau ETL có 8 sự kiện hợp lệ, 3 user, 2 sản phẩm, 4 view, 2 cart, 2 purchase.
Không tự động dùng fixture để thay dataset gốc.

Dừng container, giữ dữ liệu:

```powershell
docker compose --profile bigdata down
```

MySQL, Kafka, NameNode và DataNode lưu dữ liệu trong named volume. Không dùng
`down -v` nếu muốn giữ chúng. Thay mật khẩu `.env` sau khi MySQL đã khởi tạo cần cập
nhật mật khẩu user trong database tương ứng; đổi file không tự đổi user đã tồn tại.

Chạy frontend ngoài Docker vẫn dùng `npm run dev` tại `frontend`; Vite chuyển tiếp
`/api` đến `http://localhost:8080`. `VITE_API_BASE_URL` là biến tại thời điểm build.

Tham khảo: [Compose networking](https://docs.docker.com/compose/how-tos/networking/),
[healthcheck và thứ tự khởi động](https://docs.docker.com/compose/how-tos/startup-order/),
[Spark Kafka connector](https://spark.apache.org/docs/3.5.6/structured-streaming-kafka-integration.html).

## Kết quả kiểm tra

- Build thành công frontend, backend và image Spark có connector Kafka/MySQL.
- HTTP: Nginx, route React, API proxy, 22 sản phẩm và các endpoint dashboard.
- Đăng ký, đăng nhập, đọc profile, đặt hàng, trừ tồn kho và đăng xuất thành công.
- Sự kiện VIEW/ADD_TO_CART/PURCHASE đi qua Kafka, Spark, HDFS và được tổng hợp vào MySQL.
- Dataset mẫu chạy trong schema/thư mục HDFS riêng: cả 6 bảng thống kê có kết quả đúng;
  dữ liệu kiểm tra riêng đã được dọn sau khi chạy.
- Sau `down` rồi `up`, đơn hàng, thống kê và checkpoint còn nguyên; sự kiện không bị tính lặp.
- Frontend lint chạy thành công, còn cảnh báo Fast Refresh có sẵn trong AuthContext và CartContext.

- Dataset đầy đủ 2019-Oct (42,4 triệu sự kiện) đã chạy ETL, phân tích và ALS; kết quả đo ở
  mục Hệ thống khuyến nghị.

Bài kiểm tra HTTP
có ghi dữ liệu đã để lại một tài khoản và đơn hàng mang tên `Docker Smoke Test`
trong database Docker mới.
