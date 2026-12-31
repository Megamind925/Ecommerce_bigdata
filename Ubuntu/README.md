# Đọc code Spark trong dự án

Thư mục này có 11 file Python: 7 file chạy job và 4 file hỗ trợ dùng chung
(trong đó 2 file `recommendation_core.py`, `recommendation_store.py` dành cho luồng khuyến nghị).
Mỗi job có hàm `main()` với các bước đánh số. Cuối file là lệnh gọi `main()`;
import một hàm để kiểm thử sẽ không tự khởi chạy job.

## Luồng realtime

```text
Kafka: ecommerce-events
    ↓
kafka_to_hdfs.py
    ↓
HDFS: /bigdata/ecommerce/events
    ↓
analytics_streaming_to_mysql.py
    ↓
MySQL: product_statistics
    ↓
Spring Boot API → dashboard / sản phẩm nổi bật
```

Đọc `kafka_to_hdfs.py` trước: schema JSON → kiểm tra dữ liệu → ghi Parquet.
Sự kiện sai định dạng được ghi riêng vào `events_rejected`.

Sau đó đọc `analytics_streaming_to_mysql.py`:

1. `main()`: lấy cấu hình, đường dẫn HDFS và checkpoint.
2. `start_statistics_stream()`: dùng `readStream` để nhận file mới.
3. `keyed_events()`: nhận diện sự kiện, hỗ trợ cả dữ liệu cũ thiếu `eventId`.
4. `statistics_deltas()`: `groupBy(product_id)` tính phần tăng/giảm.
5. `StatisticsWriter.publish()`: chống trùng và ghi MySQL trong một transaction.

Ví dụ: `PURCHASE` mua 2 sản phẩm tạo `purchase_count +1`, `purchase_quantity +2`.
Hủy đơn tương ứng tạo `-1`, `-2`. Cùng một `eventId` gửi lại sẽ không cộng thêm.
Đọc phần SQL trong `StatisticsWriter` sau khi đã hiểu các bước nhận và tính dữ liệu.

Streaming 1 có nhịp 10 giây. Streaming 2 kiểm tra file mới mặc định mỗi 5 giây,
điều chỉnh bằng `ANALYTICS_TRIGGER_SECONDS`. Dashboard hiện tải lại khi nhấn **Làm mới**.

## Luồng dataset chạy theo lô

```text
HDFS: dataset/raw/2019-Oct.csv.gz
    ↓ dataset_etl.py
HDFS: dataset/processed/2019-Oct
    ↓ dataset_analysis.py
HDFS: analytics/dataset_2019_oct
    ↓ dataset_analytics_to_mysql.py
MySQL: sáu bảng bigdata_*
```

| File | Nội dung nên đọc |
|---|---|
| `dataset_etl.py` | Đọc CSV, đổi kiểu dữ liệu, chuẩn hóa hành vi, ghi Parquet theo ngày. |
| `dataset_analysis.py` | Tổng quan, funnel, top hãng/danh mục/sản phẩm. Hàm `top_products()` nằm ngay trong file. |
| `dataset_analytics_to_mysql.py` | Đọc sáu kết quả HDFS, đổi tên cột và đưa vào MySQL. |

## Luồng khuyến nghị ALS

```text
HDFS: events/ ──────────────────▶ recommend_shop.py ──▶ MySQL: user_recommendations, product_recommendations
HDFS: dataset/processed/2019-Oct ▶ recommend_dataset.py ▶ MySQL: bigdata_similar_products
                                       cả hai ─────────▶ MySQL: recommendation_runs (lịch sử, thời gian từng bước)
```

Thứ tự nên đọc:

| File | Nội dung nên đọc |
|---|---|
| `recommendation_core.py` | Hàm dùng chung, không có `main()`: trọng số từ tỷ lệ chuyển đổi, điểm quan tâm `log(1 + tổng)`, k-core, ALS, top-N, sản phẩm tương tự (cosine hoặc LSH), precision@10. |
| `recommend_shop.py` | Đọc sự kiện của shop (kể cả file cũ thiếu `eventId`), giảm dần theo thời gian, huấn luyện, công bố hai bảng trong một lần đổi tên. |
| `recommend_dataset.py` | Chia dataset theo ngày 25/10, lấy mẫu user theo hàm băm trước mọi phép gộp (toàn bộ 3,3 triệu user làm Spark 768 MB hết bộ nhớ), so ALS với mốc "phổ biến nhất", ghi mẫu sản phẩm tương tự. `--scale-run` chỉ đo thời gian. |
| `recommendation_store.py` | Ghi lịch sử chạy và đọc trọng số của lần chạy dataset gần nhất. |

Ví dụ điểm quan tâm: xem 1 lần + thêm giỏ + mua = 1 + 3 + 5 = 9, nên `rating = log(10)`.
Mua rồi hủy thì tổng bằng 0 và cặp đó bị bỏ. Job shop dùng trọng số của lần chạy dataset
thành công gần nhất; nếu chưa có thì dùng `1 / 3 / 5 / -5`.

```powershell
docker compose --profile bigdata run --rm spark-job recommend           # shop, chạy một lần
docker compose --profile bigdata run --rm spark-job recommend-dataset   # sau lệnh dataset
docker compose --profile bigdata run --rm spark-job recommend-scale     # 10k/50k/100k user
```

Test đơn vị nằm trong `tests/` và dùng `unittest` với `SparkSession` `local[1]`.

## Hai file hỗ trợ cần giữ

| File | Vai trò |
|---|---|
| `runtime_config.py` | Cấu hình Kafka/MySQL, tạo SparkSession và đường dẫn HDFS dùng chung. |
| `mysql_snapshot.py` | Ghi các bảng dataset vào bảng tạm, sau đó công bố đồng thời để giữ dữ liệu cũ nếu ghi lỗi. |

Phần tính và ghi thống kê streaming đã nằm chung trong `analytics_streaming_to_mysql.py`.
Lệnh chạy một lần cũng dùng chính file đó với `--available-now`.

## Các lệnh chạy

Mở PowerShell tại thư mục gốc `D:\ecommerce-bigdata-docker`:

```powershell
# Khởi động hệ thống, bao gồm hai job streaming
docker compose --profile bigdata up -d

# Theo dõi hai job
docker compose --profile bigdata logs -f spark-stream spark-analytics

# Xử lý các file sự kiện hiện có một lần rồi thoát
docker compose --profile bigdata run --rm spark-job realtime

# Chạy ba bước dataset; file gốc phải được đưa lên HDFS trước
docker compose --profile bigdata run --rm spark-job dataset
```

`run_analytics.sh` tại thư mục gốc chọn job và gọi `spark-submit`.
Code trong thư mục này được chép vào image lúc build. Sau khi sửa code phải build lại image
dùng chung, nếu không cả các lệnh `spark-job` chạy một lần cũng vẫn dùng code cũ:

```powershell
docker compose --profile bigdata build spark-stream
docker compose --profile bigdata up -d --no-deps spark-stream spark-analytics spark-recommend
```
