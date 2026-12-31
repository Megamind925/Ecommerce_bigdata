"""STREAMING 2: HDFS Parquet → thống kê theo sản phẩm → MySQL.

Luồng đọc: main() → start_statistics_stream() → StatisticsWriter.publish().
Mỗi micro-batch chỉ xử lý file mới; mã sự kiện được lưu trong MySQL để chống trùng.
File này chứa cả phần tính thống kê và ghi MySQL để có thể đọc toàn bộ luồng tại đây.
"""
import argparse
import hashlib
import os

from pyspark.sql.functions import (
    col,
    concat,
    count,
    input_file_name,
    lit,
    sha2,
    struct,
    sum as spark_sum,
    to_json,
    when,
)
from pyspark.sql.types import (
    IntegerType,
    LongType,
    StringType,
    StructField,
    StructType,
    TimestampType,
)

from runtime_config import MYSQL_PASSWORD, MYSQL_URL, MYSQL_USER, hdfs_path, spark_session


# 1. SCHEMA PARQUET DO STREAMING 1 GHI XUỐNG HDFS
EVENT_SCHEMA = StructType([
    StructField("userId", LongType(), True),
    StructField("productId", LongType(), True),
    StructField("eventType", StringType(), True),
    StructField("quantity", IntegerType(), True),
    StructField("event_time", TimestampType(), True),
    StructField("eventId", StringType(), True),
    StructField("orderId", LongType(), True),
])


# 2. CHUẨN HÓA VÀ TẠO KHÓA NHẬN DIỆN SỰ KIỆN
def keyed_events(events):
    """Giữ eventId của dữ liệu mới và đủ số dòng của dữ liệu cũ thiếu ID."""
    # File Parquet cũ có thể chưa có hai cột này.
    for name, data_type in [("eventId", "string"), ("orderId", "long")]:
        if name not in events.columns:
            events = events.withColumn(name, lit(None).cast(data_type))

    if "_source_file" not in events.columns:
        events = events.withColumn("_source_file", input_file_name())

    events = events.where(
        (col("productId") > 0)
        & (col("quantity") > 0)
        & col("event_time").isNotNull()
        & col("eventType").isin(
            "VIEW", "ADD_TO_CART", "PURCHASE", "ORDER_CANCELLED",
        )
    )

    missing_file = col("_source_file").isNull() | (col("_source_file") == "")
    if events.where(col("eventId").isNull() & missing_file).limit(1).count():
        raise ValueError("Legacy events require their source file for replay-safe identities")

    # Băm nội dung để phát hiện một eventId bị dùng cho hai nội dung khác nhau.
    # Giữ nguyên thứ tự các cột: các mã đã lưu trong MySQL phải luôn ổn định.
    events = (
        events
        .withColumn(
            "payload_hash",
            sha2(
                to_json(
                    struct(
                        "userId", "productId", "eventType",
                        "quantity", "event_time", "orderId",
                    ),
                    {"ignoreNullFields": "false"},
                ),
                256,
            ),
        )
        .withColumnRenamed("productId", "product_id")
        .withColumnRenamed("eventType", "event_type")
    )

    columns = [
        "event_key", "payload_hash", "product_id", "event_type", "quantity",
    ]

    # Dữ liệu mới: cùng eventId chỉ có một lần xuất hiện được tính.
    identified = (
        events
        .where(col("eventId").isNotNull())
        .withColumn("event_key", sha2(concat(lit("id:"), col("eventId")), 256))
        .select(*columns)
        .dropDuplicates(["event_key", "payload_hash"])
        .withColumn("occurrences", lit(1).cast("long"))
    )

    # Dữ liệu cũ: nhận diện bằng đường dẫn file + nội dung.
    # Hai dòng giống nhau trong cùng file vẫn được giữ bằng occurrences = 2.
    legacy = (
        events
        .where(col("eventId").isNull())
        .withColumn(
            "event_key",
            sha2(
                concat(
                    lit("file:"), col("_source_file"),
                    lit(":"), col("payload_hash"),
                ),
                256,
            ),
        )
        .groupBy(*columns)
        .agg(count("*").alias("occurrences"))
    )

    return identified.unionByName(legacy)


# 3. TÍNH PHẦN TĂNG / GIẢM CỦA MICRO-BATCH
def statistics_deltas(events):
    """Mua: +1 / +quantity. Hủy: -1 / -quantity."""
    sign = (
        when(col("event_type") == "PURCHASE", 1)
        .when(col("event_type") == "ORDER_CANCELLED", -1)
        .otherwise(0)
    )

    return (
        events
        .groupBy("product_id")
        .agg(
            spark_sum(
                when(col("event_type") == "VIEW", col("occurrences")).otherwise(0)
            ).alias("view_count"),
            spark_sum(
                when(col("event_type") == "ADD_TO_CART", col("occurrences"))
                .otherwise(0)
            ).alias("cart_count"),
            spark_sum(
                sign * col("occurrences")
            ).alias("purchase_count"),
            spark_sum(
                sign * col("quantity") * col("occurrences")
            ).alias("purchase_quantity"),
        )
    )


# 4. GHI MYSQL VÀ CHỐNG CỘNG TRÙNG KHI SPARK CHẠY LẠI
class StatisticsWriter:
    """Giữ kết nối cấu hình cho từng lượt gọi publish(batch, batch_id).

    Ba bảng lưu lâu dài:
    - stream_statistics_events: sổ các sự kiện đã tính.
    - stream_statistics_totals: tổng có dấu, có thể tạm âm nếu hủy đến trước mua.
    - stream_statistics_state: nguồn dữ liệu và trạng thái khởi tạo.

    Hai bảng stage chỉ chứa dữ liệu tạm của lượt ghi hiện tại.
    """
    EVENT_STAGE = "stream_statistics_event_stage"
    DELTA_STAGE = "stream_statistics_delta_stage"

    def __init__(self, spark, source_path):
        self.spark = spark
        self.source_path = source_path.rstrip("/")

        # Dùng chung khóa với job batch để các lượt ghi không chồng nhau.
        self.lock_name = (
            "ecommerce_snapshot_"
            + hashlib.sha256(MYSQL_URL.encode()).hexdigest()[:24]
        )

    def _connect(self):
        self.spark._jvm.java.lang.Class.forName("com.mysql.cj.jdbc.Driver")
        return self.spark._jvm.java.sql.DriverManager.getConnection(
            MYSQL_URL, MYSQL_USER, MYSQL_PASSWORD,
        )

    def _ensure_tables(self, statement):
        """Tạo bảng hỗ trợ nếu đây là lần chạy đầu."""
        statement.execute("""
            CREATE TABLE IF NOT EXISTS stream_statistics_state (
                sink VARCHAR(64) PRIMARY KEY,
                source_path VARCHAR(1024) NOT NULL,
                schema_version INT NOT NULL,
                last_batch_id BIGINT NOT NULL,
                updated_at DATETIME(6) NOT NULL
            ) ENGINE=InnoDB
        """)
        statement.execute("""
            CREATE TABLE IF NOT EXISTS stream_statistics_events (
                event_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
                payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
                occurrences BIGINT NOT NULL
            ) ENGINE=InnoDB
        """)
        statement.execute("""
            CREATE TABLE IF NOT EXISTS stream_statistics_totals (
                product_id BIGINT PRIMARY KEY,
                view_count BIGINT NOT NULL DEFAULT 0,
                cart_count BIGINT NOT NULL DEFAULT 0,
                purchase_count BIGINT NOT NULL DEFAULT 0,
                purchase_quantity BIGINT NOT NULL DEFAULT 0
            ) ENGINE=InnoDB
        """)
        statement.execute(f"""
            CREATE TABLE IF NOT EXISTS {self.EVENT_STAGE} (
                event_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
                payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
                product_id BIGINT NOT NULL,
                event_type VARCHAR(24) NOT NULL,
                quantity BIGINT NOT NULL,
                occurrences BIGINT NOT NULL
            ) ENGINE=InnoDB
        """)
        statement.execute(f"""
            CREATE TABLE IF NOT EXISTS {self.DELTA_STAGE}
            LIKE stream_statistics_totals
        """)

    def _write(self, dataframe, table):
        """Ghi DataFrame vào bảng stage bằng JDBC."""
        (
            dataframe.coalesce(2).write
            .format("jdbc")
            .option("url", MYSQL_URL)
            .option("dbtable", table)
            .option("user", MYSQL_USER)
            .option("password", MYSQL_PASSWORD)
            .option("driver", "com.mysql.cj.jdbc.Driver")
            .option("batchsize", "1000")
            .mode("append")
            .save()
        )

    @staticmethod
    def _exists(statement, sql):
        result = statement.executeQuery(sql)
        try:
            return result.next()
        finally:
            result.close()

    def publish(self, batch, batch_id):
        """Spark gọi hàm này cho từng micro-batch mới."""
        prepared = keyed_events(batch).persist()
        connection = None
        statement = None
        locked = False

        try:
            # 4.1. BỎ QUA BATCH RỖNG VÀ KIỂM TRA EVENT ID XUNG ĐỘT
            if prepared.isEmpty():
                return

            conflicts = (
                prepared
                .groupBy("event_key")
                .count()
                .where(col("count") > 1)
            )
            if conflicts.limit(1).count():
                raise ValueError("An event ID has conflicting payloads in the same batch")

            # 4.2. KẾT NỐI MYSQL VÀ LẤY KHÓA GHI
            connection = self._connect()
            statement = connection.createStatement()

            result = statement.executeQuery(
                f"SELECT GET_LOCK('{self.lock_name}', 30)"
            )
            try:
                locked = result.next() and result.getInt(1) == 1
            finally:
                result.close()

            if not locked:
                raise RuntimeError("Another statistics publisher is still active")

            self._ensure_tables(statement)

            # Không tự dùng số liệu của một nguồn HDFS khác.
            state = statement.executeQuery("""
                SELECT source_path, schema_version
                FROM stream_statistics_state
                WHERE sink='product_statistics'
            """)
            try:
                initialized = state.next()
                if initialized:
                    same_source = state.getString(1) == self.source_path
                    same_version = state.getInt(2) == 1
                    if not same_source or not same_version:
                        raise RuntimeError(
                            "Statistics source or schema changed; an explicit migration is required"
                        )
            finally:
                state.close()

            if not initialized and self._exists(
                statement,
                "SELECT 1 FROM stream_statistics_events LIMIT 1",
            ):
                raise RuntimeError("Statistics ledger exists without its initialization state")

            # 4.3. GHI SỰ KIỆN VÀO STAGE VÀ ĐỐI CHIẾU SỔ ĐÃ XỬ LÝ
            statement.execute(f"TRUNCATE TABLE {self.EVENT_STAGE}")
            statement.execute(f"TRUNCATE TABLE {self.DELTA_STAGE}")
            self._write(prepared, self.EVENT_STAGE)

            if self._exists(statement, f"""
                SELECT 1
                FROM {self.EVENT_STAGE} s
                JOIN stream_statistics_events e USING(event_key)
                WHERE s.payload_hash<>e.payload_hash
                   OR s.occurrences<>e.occurrences
                LIMIT 1
            """):
                raise ValueError("An event ID was already processed with a different payload")

            # Chỉ lấy sự kiện chưa xuất hiện trong sổ MySQL.
            new_events = (
                self.spark.read
                .format("jdbc")
                .option("url", MYSQL_URL)
                .option("dbtable", f"""(
                    SELECT s.*
                    FROM {self.EVENT_STAGE} s
                    LEFT JOIN stream_statistics_events e USING(event_key)
                    WHERE e.event_key IS NULL
                ) incoming_events""")
                .option("user", MYSQL_USER)
                .option("password", MYSQL_PASSWORD)
                .option("driver", "com.mysql.cj.jdbc.Driver")
                .load()
            )

            if new_events.isEmpty():
                print(
                    f"Statistics batch {batch_id}: all events already processed",
                    flush=True,
                )
                return

            # 4.4. SPARK GROUP BY PRODUCT VÀ GHI PHẦN TĂNG / GIẢM VÀO STAGE
            deltas = statistics_deltas(new_events)
            self._write(deltas, self.DELTA_STAGE)

            # 4.5. BẮT ĐẦU TRANSACTION: TỔNG + BẢNG PHỤC VỤ + SỔ SỰ KIỆN
            connection.setAutoCommit(False)

            if not initialized:
                # Chỉ thay số liệu demo khi HDFS đã có sự kiện hợp lệ.
                statement.execute("DELETE FROM product_statistics")
                statement.execute("DELETE FROM stream_statistics_totals")

            statement.execute(f"""
                INSERT INTO stream_statistics_totals (
                    product_id, view_count, cart_count,
                    purchase_count, purchase_quantity
                )
                SELECT product_id, view_count, cart_count,
                       purchase_count, purchase_quantity
                FROM {self.DELTA_STAGE}
                ON DUPLICATE KEY UPDATE
                    view_count = stream_statistics_totals.view_count + VALUES(view_count),
                    cart_count = stream_statistics_totals.cart_count + VALUES(cart_count),
                    purchase_count = stream_statistics_totals.purchase_count + VALUES(purchase_count),
                    purchase_quantity = stream_statistics_totals.purchase_quantity + VALUES(purchase_quantity)
            """)

            # Giữ tổng âm ở bảng totals để xử lý hủy đến trước mua.
            # Bảng phục vụ dashboard hiển thị lượt mua / số lượng tối thiểu là 0.
            statement.execute(f"""
                INSERT INTO product_statistics (
                    product_id, view_count, cart_count,
                    purchase_count, purchase_quantity, updated_at
                )
                SELECT t.product_id, t.view_count, t.cart_count,
                       GREATEST(0, t.purchase_count),
                       GREATEST(0, t.purchase_quantity),
                       CURRENT_TIMESTAMP(6)
                FROM stream_statistics_totals t
                JOIN {self.DELTA_STAGE} d USING(product_id)
                ON DUPLICATE KEY UPDATE
                    view_count = VALUES(view_count),
                    cart_count = VALUES(cart_count),
                    purchase_count = VALUES(purchase_count),
                    purchase_quantity = VALUES(purchase_quantity),
                    updated_at = VALUES(updated_at)
            """)

            statement.execute(f"""
                INSERT INTO stream_statistics_events (
                    event_key, payload_hash, occurrences
                )
                SELECT s.event_key, s.payload_hash, s.occurrences
                FROM {self.EVENT_STAGE} s
                LEFT JOIN stream_statistics_events e USING(event_key)
                WHERE e.event_key IS NULL
            """)

            save_state = connection.prepareStatement("""
                INSERT INTO stream_statistics_state (
                    sink, source_path, schema_version, last_batch_id, updated_at
                )
                VALUES ('product_statistics', ?, 1, ?, CURRENT_TIMESTAMP(6))
                ON DUPLICATE KEY UPDATE
                    last_batch_id = VALUES(last_batch_id),
                    updated_at = VALUES(updated_at)
            """)
            try:
                save_state.setString(1, self.source_path)
                save_state.setLong(2, int(batch_id))
                save_state.executeUpdate()
            finally:
                save_state.close()

            connection.commit()
            print(
                f"Statistics batch {batch_id}: MySQL counters and event ledger committed",
                flush=True,
            )

        except Exception:
            # Một bước ghi lỗi: hoàn tác cả số liệu lẫn sổ sự kiện.
            if connection is not None and not connection.getAutoCommit():
                connection.rollback()
            raise

        finally:
            # 4.6. DỌN STAGE, GIẢI PHÓNG KHÓA VÀ BỘ NHỚ
            if connection is not None:
                try:
                    connection.setAutoCommit(True)
                    if locked:
                        statement.execute(f"TRUNCATE TABLE {self.EVENT_STAGE}")
                        statement.execute(f"TRUNCATE TABLE {self.DELTA_STAGE}")
                except Exception:
                    print("Statistics staging cleanup deferred", flush=True)

                try:
                    if locked:
                        statement.execute(
                            f"DO RELEASE_LOCK('{self.lock_name}')"
                        )
                finally:
                    if statement is not None:
                        statement.close()
                    connection.close()

            prepared.unpersist()


# 5. ĐỌC FILE PARQUET MỚI VÀ GỌI HÀM GHI MYSQL
def start_statistics_stream(
    spark,
    source_path,
    checkpoint_path,
    *,
    available_now=False,
    trigger_seconds=5,
    max_files=100,
):
    if trigger_seconds < 1 or max_files < 1:
        raise ValueError("Streaming intervals and file limits must be positive")

    # Schema rõ ràng cho phép khởi động ngay cả khi chưa có file đầu tiên.
    source = (
        spark.readStream
        .schema(EVENT_SCHEMA)
        .option("maxFilesPerTrigger", max_files)
        .parquet(source_path)
        .withColumn("_source_file", input_file_name())
    )

    writer = StatisticsWriter(spark, source_path)
    output = (
        source.writeStream
        .queryName("EcommerceHDFSToMySQL")
        .option("checkpointLocation", checkpoint_path)
        .foreachBatch(writer.publish)
    )

    if available_now:
        # Chạy hết các file hiện có rồi thoát: dùng cho lệnh realtime một lần.
        output = output.trigger(availableNow=True)
    else:
        output = output.trigger(
            processingTime=f"{trigger_seconds} seconds"
        )

    return output.start()


# 6. ĐỌC CẤU HÌNH VÀ KHỞI CHẠY
def positive_setting(name, default):
    value = os.getenv(name, str(default))
    if not value.isascii() or not value.isdigit() or int(value) < 1:
        raise ValueError(f"{name} must be a positive integer")
    return int(value)


def main(available_now=False):
    interval = positive_setting("ANALYTICS_TRIGGER_SECONDS", 5)
    max_files = positive_setting("ANALYTICS_MAX_FILES_PER_TRIGGER", 100)

    spark = spark_session("EcommerceHDFSToMySQL")
    spark.sparkContext.setLogLevel("WARN")

    source = hdfs_path(spark, "events")
    checkpoint_folder = (
        "checkpoints/statistics-once"
        if available_now
        else "checkpoints/statistics"
    )
    checkpoint = hdfs_path(spark, checkpoint_folder)

    print(
        f"Streaming statistics: source={source}, "
        f"checkpoint={checkpoint}, trigger={interval}s",
        flush=True,
    )

    try:
        query = start_statistics_stream(
            spark,
            source,
            checkpoint,
            available_now=available_now,
            trigger_seconds=interval,
            max_files=max_files,
        )
        query.awaitTermination()
    finally:
        spark.stop()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--available-now",
        action="store_true",
        help="Xử lý các file hiện có rồi thoát",
    )
    main(parser.parse_args().available_now)
