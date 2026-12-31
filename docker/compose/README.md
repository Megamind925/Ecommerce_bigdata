# Cấu hình Docker Compose theo nhóm service

Mở terminal tại thư mục gốc dự án. `compose.yaml` đọc các file bên dưới bằng
`include`, nên vẫn dùng các lệnh `docker compose` quen thuộc, không cần thêm `-f`.
Cần Docker Compose 2.20.3 trở lên; kiểm tra bằng `docker compose version`.

| File | Service | Khi cần sửa |
| --- | --- | --- |
| `mysql.yaml` | `mysql` | Phiên bản MySQL, cổng, cấu hình database, healthcheck. |
| `kafka.yaml` | `kafka`, `kafka-storage-init` | Listener, địa chỉ Kafka, dung lượng bộ nhớ và quyền volume. |
| `backend.yaml` | `backend` | Build Spring Boot, kết nối MySQL/Kafka, CORS và healthcheck. |
| `frontend.yaml` | `frontend` | Build React/Nginx, cổng website và healthcheck. |
| `hdfs.yaml` | `namenode`, `datanode`, `hdfs-init` | HDFS, mount cấu hình Hadoop, volume và bước khởi tạo. |
| `spark.yaml` | `spark-stream`, `spark-analytics`, `spark-job` | Image chung, kết nối, bộ nhớ và lệnh chạy Spark. |

`project_directory: .` trong file gốc giữ các đường dẫn build và mount tính từ
thư mục gốc dự án. Không chạy riêng các file trên bằng `-f`: chúng tham chiếu
service, network và volume được ghép từ các file còn lại.

## Network do dự án khai báo

File gốc khai báo network có khóa `ecommerce`, tên thực tế
`ecommerce-bigdata-network`, dùng driver `bridge`. Mỗi service đều được gắn vào
network này; ba service Spark kế thừa phần `networks` từ `x-spark`.
Không có service nào dùng network `default`.

Mỗi container nhận IP riêng do Docker cấp. IP có thể đổi sau khi tạo lại
container, nên các ứng dụng dùng tên service:

| Service cần kết nối | Địa chỉ bên trong Docker |
| --- | --- |
| Backend API | `http://backend:8080` |
| MySQL | `mysql:3306` |
| Kafka | `kafka:9092` |
| HDFS | `hdfs://namenode:9000` |

Tên service được phân giải trong Docker network. Trên Windows vẫn truy cập
bằng cổng đã publish, ví dụ `http://localhost:8088` cho website và
`localhost:13307` cho MySQL nếu không đổi cổng trong `.env`.

```powershell
# Xem network và IP hiện tại của các container
docker network inspect ecommerce-bigdata-network

# Xem service trong cấu hình, không in mật khẩu
docker compose --profile bigdata --profile tools config --services
```

Compose tự tạo network khi chạy hệ thống, không cần `docker network create`.

## Chạy và cập nhật

```powershell
# Web, MySQL và Kafka
docker compose up -d

# Toàn bộ hệ thống, gồm HDFS và hai job streaming
docker compose --profile bigdata up -d

# Chạy dataset một lần
docker compose --profile bigdata run --rm spark-job dataset

# Theo dõi trạng thái và log
docker compose --profile bigdata ps -a
docker compose --profile bigdata logs -f spark-stream spark-analytics
```

Sau khi sửa cấu hình Compose, chạy lại lệnh `up -d` phù hợp để áp dụng.
Đổi network khiến các container liên quan được tạo lại, không cần build lại image.
Tên project `ecommerce-bigdata-docker` và bốn named volume được giữ nguyên để tiếp
tục dùng dữ liệu MySQL, Kafka và HDFS đã có. Không dùng `down -v` để cập nhật cấu hình.

Các file Compose trong `docker/tests/` vẫn dành riêng cho kiểm thử và giữ network
của môi trường test, không tham gia network chạy ứng dụng.
