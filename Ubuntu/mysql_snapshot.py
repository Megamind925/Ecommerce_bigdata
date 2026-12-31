"""Ghi kết quả batch vào MySQL mà vẫn giữ bộ dữ liệu cũ khi ghi lỗi.

Bước 1: kiểm tra dữ liệu và ghi tất cả bảng tạm.
Bước 2: dùng một lệnh RENAME TABLE để công bố toàn bộ kết quả.
"""
import hashlib
import uuid
from functools import reduce
from operator import or_

from pyspark.sql.functions import col

from runtime_config import MYSQL_PASSWORD, MYSQL_URL, MYSQL_USER


# Chỉ cho phép ghi vào những bảng thống kê đã biết.
# Khóa chính nhiều cột được khai báo bằng tuple.
KEYS = {
    "product_statistics": "product_id",
    "bigdata_overview": "id",
    "bigdata_event_summary": "event_type",
    "bigdata_funnel": "id",
    "bigdata_top_brands": "brand",
    "bigdata_top_categories": "category",
    "bigdata_top_products": "product_id",
    "user_recommendations": ("user_id", "rank_no"),
    "product_recommendations": ("product_id", "rank_no"),
    "bigdata_similar_products": ("product_id", "rank_no"),
}


def key_columns(table_name):
    if table_name not in KEYS:
        raise ValueError("Unsupported snapshot table")
    key = KEYS[table_name]
    return [key] if isinstance(key, str) else list(key)


def validate_snapshot(table_name, dataframe):
    """Khóa chính không được null và không được trùng trước khi ghi bảng tạm."""
    columns = key_columns(table_name)
    has_null = reduce(or_, [col(name).isNull() for name in columns])
    if dataframe.where(has_null).limit(1).count():
        raise ValueError(f"Null snapshot key: {table_name}")
    if dataframe.groupBy(*columns).count().where(col("count") > 1).limit(1).count():
        raise ValueError(f"Duplicate snapshot key: {table_name}")


def publish_snapshots(spark, tables):
    """tables là danh sách (tên bảng MySQL, DataFrame kết quả)."""
    connection = None
    statement = None
    staged = []
    published = False

    # Dùng chung khóa với Streaming 2 để các lượt ghi không chồng nhau.
    lock_name = (
        "ecommerce_snapshot_"
        + hashlib.sha256(MYSQL_URL.encode()).hexdigest()[:24]
    )

    try:
        # 1. KẾT NỐI MYSQL VÀ LẤY KHÓA GHI
        spark._jvm.java.lang.Class.forName("com.mysql.cj.jdbc.Driver")
        connection = spark._jvm.java.sql.DriverManager.getConnection(
            MYSQL_URL, MYSQL_USER, MYSQL_PASSWORD,
        )
        statement = connection.createStatement()

        lock = statement.executeQuery(f"SELECT GET_LOCK('{lock_name}', 30)")
        try:
            if not lock.next() or lock.getInt(1) != 1:
                raise RuntimeError("Another snapshot publisher is still active")
        finally:
            lock.close()

        # 2. KIỂM TRA KHÓA CHÍNH VÀ GHI TỪNG BẢNG TẠM
        for table_name, dataframe in tables:
            validate_snapshot(table_name, dataframe)

            suffix = uuid.uuid4().hex[:12]
            stage = f"{table_name}_stage_{suffix}"
            backup = f"{table_name}_old_{suffix}"

            # LIKE giữ cấu trúc, khóa chính và chỉ mục của bảng đang phục vụ.
            statement.execute(f"CREATE TABLE `{stage}` LIKE `{table_name}`")
            staged.append((table_name, stage, backup))

            (
                dataframe.write
                .format("jdbc")
                .option("url", MYSQL_URL)
                .option("dbtable", stage)
                .option("user", MYSQL_USER)
                .option("password", MYSQL_PASSWORD)
                .option("driver", "com.mysql.cj.jdbc.Driver")
                .mode("append")
                .save()
            )

        # 3. CHỈ CÔNG BỐ KHI TẤT CẢ BẢNG TẠM ĐÃ GHI THÀNH CÔNG
        if staged:
            renames = [
                f"`{table}` TO `{backup}`, `{stage}` TO `{table}`"
                for table, stage, backup in staged
            ]
            statement.execute("RENAME TABLE " + ", ".join(renames))
            published = True

    finally:
        # 4. DỌN BẢNG TẠM / BẢN CŨ VÀ GIẢI PHÓNG KẾT NỐI
        # Nếu ghi thất bại, bảng đang phục vụ vẫn giữ nguyên.
        if statement is not None:
            for _, stage, backup in staged:
                try:
                    unused_table = backup if published else stage
                    statement.execute(f"DROP TABLE IF EXISTS `{unused_table}`")
                except Exception:
                    print("Snapshot cleanup deferred")

            try:
                statement.execute(f"DO RELEASE_LOCK('{lock_name}')")
            except Exception:
                print("Snapshot lock cleanup deferred")

            try:
                statement.close()
            except Exception:
                pass

        if connection is not None:
            try:
                connection.close()
            except Exception:
                pass
