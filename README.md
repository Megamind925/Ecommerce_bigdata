# Hệ thống gợi ý sản phẩm thương mại điện tử

Website bán đồ điện tử (ElectroStore) thu thập hành vi người dùng qua Kafka, lưu trữ trên
HDFS, xử lý bằng PySpark và gợi ý sản phẩm bằng mô hình ALS của Spark MLlib. Toàn bộ hệ
thống chạy trên một máy bằng Docker Compose.

## Kiến trúc

Hệ thống theo hướng kiến trúc Lambda: nhánh nhanh cập nhật thống kê sau vài giây, nhánh lô
huấn luyện lại ALS mỗi 30 phút.

```mermaid
flowchart LR
  Web[React + nginx] -->|REST| API[Spring Boot]
  API --> DB[(MySQL)]
  API -->|outbox| Kafka[[Kafka]]
  Kafka --> Ingest[Spark Streaming<br/>kafka_to_hdfs]
  Ingest --> HDFS[(HDFS<br/>Parquet)]
  HDFS --> Stats[Spark Streaming<br/>thống kê realtime]
  HDFS --> ALS[Spark MLlib ALS<br/>mỗi 30 phút]
  Stats --> DB
  ALS --> DB
```

1. Backend ghi sự kiện (xem, thêm giỏ, xóa khỏi giỏ, mua, hủy đơn) vào bảng outbox trong
   cùng transaction, rồi gửi sang Kafka. Không mất sự kiện khi Kafka tạm ngừng.
2. Spark Streaming đọc Kafka, kiểm tra định dạng, loại trùng theo `eventId` và ghi Parquet xuống HDFS.
3. Một job streaming khác tổng hợp lượt xem, thêm giỏ, mua của từng sản phẩm vào MySQL cho dashboard.
4. Job ALS (implicit feedback) huấn luyện trên lịch sử hành vi, ghi gợi ý cho từng người và
   danh sách sản phẩm tương tự vào MySQL.
5. Website lấy gợi ý qua REST API: mục "Gợi ý cho bạn" ở trang chủ và "Sản phẩm tương tự" ở trang chi tiết.

## Hệ thống chạy thật

**1. Sự kiện hành vi trong topic Kafka `ecommerce-events`**

![Message trong topic Kafka](docs/images/01-kafka-messages.png)

**2. Job Spark ALS huấn luyện thành công**

![Job Spark chạy thành công](docs/images/02-spark-job.png)

**3. Sự kiện lưu dạng Parquet trên HDFS**

![File dữ liệu trên HDFS](docs/images/03-hdfs-files.png)

**4. Sản phẩm được gợi ý cho người dùng trên website**

![Sản phẩm được gợi ý](docs/images/04-recommendations.png)

## Công nghệ

| Thành phần | Công nghệ |
|---|---|
| Thu thập | Kafka 3.9 (KRaft), outbox pattern |
| Xử lý, ML | PySpark 3.5.6, Structured Streaming, Spark MLlib (ALS) |
| Lưu trữ | HDFS (Hadoop 3.4, Parquet), MySQL 8.0 |
| Ứng dụng | Spring Boot 4 (Java 17), React 19 + Vite |
| Triển khai | Docker Compose, nginx |

## Kết quả

Đo trên dataset công khai [eCommerce behavior data, tháng 10/2019](https://www.kaggle.com/datasets/mkechinov/ecommerce-behavior-data-from-multi-category-store),
mỗi container Spark chỉ có `local[2]` và 768 MB heap:

- **Số sự kiện đã xử lý:** 42,4 triệu sự kiện của 3,3 triệu người dùng.
- **Thời gian huấn luyện ALS:** 5,4 s / 11,8 s / 17,3 s khi lấy mẫu khoảng 10 nghìn / 50 nghìn / 100 nghìn người dùng.
- **Chất lượng gợi ý:** ở mức 100 nghìn người dùng, precision@10 của ALS đạt **3,25%**, gấp khoảng
  1,6 lần mốc so sánh "sản phẩm phổ biến nhất" (2,06%).

| Lấy mẫu | User sau lọc k-core | Sản phẩm | Tương tác | Huấn luyện | precision@10 ALS | Phổ biến nhất |
|---|---|---|---|---|---|---|
| ~10k | 2.207 | 1.988 | 23.490 | 5,4 s | 4,76% | 2,20% |
| ~50k | 14.707 | 10.567 | 197.402 | 11,8 s | 3,52% | 2,01% |
| ~100k | 31.273 | 19.015 | 449.369 | 17,3 s | 3,25% | 2,06% |

Cột "User sau lọc k-core" chỉ giữ người dùng và sản phẩm có từ 5 tương tác trở lên. Trọng số hành vi được
tính từ tỷ lệ chuyển đổi thật của dataset (xem → mua 2,39%, giỏ → mua 51,1%).

## Cách chạy

Yêu cầu: Docker Desktop (Linux containers) hoặc Docker Engine với Compose 2.20.3 trở lên.
RAM tối thiểu 8 GB nếu chỉ chạy website, 16 GB nếu chạy đầy đủ phần Big Data.

```bash
git clone https://github.com/Megamind925/Ecommerce_bigdata.git
cd Ecommerce_bigdata
cp .env.example .env          # đặt mật khẩu MySQL trong file này

# Chỉ website: MySQL, Kafka, backend, frontend
docker compose up -d --build --wait

# Đầy đủ: thêm HDFS và các job Spark (streaming + ALS)
docker compose --profile bigdata up -d --build --wait --wait-timeout 300
```

Mở `http://localhost:8088`. Dữ liệu mẫu có sẵn hai tài khoản:

| Vai trò | Email | Mật khẩu |
|---|---|---|
| Quản trị (`/admin/dashboard`) | `admin@example.test` | `admin123456` |
| Khách hàng | `customer@example.test` | `customer123456` |

Đổi mật khẩu admin nếu đưa hệ thống lên internet.

Để có dữ liệu gợi ý ngay, tạo hành vi mẫu cho 10 tài khoản `demo1..demo10@example.test`
(mật khẩu `demo123456`) rồi huấn luyện:

```bash
python scripts/seed_demo_behavior.py
docker compose --profile bigdata run --rm spark-job recommend
```

Phân tích dataset 2019-Oct, các biến cấu hình, kiểm thử và triển khai lên VPS:
xem [hướng dẫn vận hành chi tiết](docs/HUONG_DAN_VAN_HANH.md).

## Cấu trúc thư mục

| Thư mục | Nội dung |
|---|---|
| `frontend/` | Website React (cửa hàng và trang quản trị) |
| `backend/` | API Spring Boot: tài khoản, sản phẩm, đơn hàng, sự kiện, gợi ý |
| `Ubuntu/` | Các job PySpark: streaming, phân tích dataset, ALS ([hướng dẫn đọc code](Ubuntu/README.md)) |
| `docker/` | File Compose từng nhóm service, cấu hình HDFS, image Spark, bộ kiểm thử |
| `scripts/` | Script tạo hành vi demo |
| `docs/` | Tài liệu vận hành và thiết kế |

## Vai trò của tôi

_[Phần bạn trực tiếp làm; ghi rõ nếu làm nhóm]_

## Hạn chế và hướng phát triển

- **Cold start:** người dùng mới và sản phẩm mới chưa có gợi ý riêng; hệ thống tạm dùng sản phẩm
  nổi bật hoặc luật cùng danh mục, hãng, giá gần nhau.
- Gợi ý được tính lại theo lô 30 phút một lần, nên hành vi mới không đổi gợi ý ngay lập tức.
- Chạy trên một máy (Spark `local[2]`, một DataNode, hệ số nhân bản 1); dataset phải lấy mẫu người
  dùng vì giới hạn bộ nhớ.
- Lượt xem chỉ được chống tính lặp ở phía trình duyệt (một lượt mỗi 30 phút).
- Dự kiến thêm CDC với Debezium để đọc bảng outbox thay cho publisher tự viết, và kiểm tra chất lượng dữ liệu.
