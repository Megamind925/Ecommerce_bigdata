"""Isolated Spark fixtures; never point this script at the business database."""
import json
import gzip
import os
import tempfile
import uuid
from pathlib import Path
from pyspark.sql.functions import col, current_timestamp, greatest, lit, to_timestamp
from runtime_config import MYSQL_URL, MYSQL_USER, MYSQL_PASSWORD, spark_session
from kafka_to_hdfs import classify_events
from analytics_streaming_to_mysql import keyed_events, statistics_deltas
from dataset_analysis import top_products
from mysql_snapshot import publish_snapshots
import dataset_etl
import dataset_analysis
import dataset_analytics_to_mysql

assert MYSQL_URL.startswith("jdbc:mysql://mysql:3306/ecommerce_stock_test?"), "Dedicated fixture DB required"
spark = spark_session("FoundationFixtures")
spark.sparkContext.setLogLevel("ERROR")
spark.conf.set("spark.sql.shuffle.partitions", "2")
checks = []

def event(kind="VIEW", **changes):
    value = dict(userId=1, productId=10, eventType=kind, quantity=2,
                 timestamp="2026-10-21T12:00:00", eventId=str(uuid.uuid4()), orderId=None)
    value.update(changes)
    return value

purchase = event("PURCHASE", orderId=100)
cancel = event("ORDER_CANCELLED", orderId=100)
messages = [event(), event("ADD_TO_CART"), purchase, purchase, cancel,
            event(eventId=None), event(quantity=0), event(productId=-1),
            event("PURCHASE"), event(eventId="invalid"), event(quantity=1.9)]
source = spark.createDataFrame([(json.dumps(value), "fixture", 0, index)
                               for index, value in enumerate(messages)] + [("bad-json", "fixture", 0, 99)],
                              "value string, topic string, partition int, offset long")
accepted, rejected = classify_events(source)
assert accepted.count() == 6 and rejected.count() == 6
assert accepted.where(col("eventId").isNull()).count() == 0
stats = (
    statistics_deltas(keyed_events(accepted))
    .withColumn("purchase_count", greatest(lit(0), col("purchase_count")))
    .withColumn("purchase_quantity", greatest(lit(0), col("purchase_quantity")))
    .withColumn("updated_at", current_timestamp())
    .cache()
)
row = stats.first()
assert (row.view_count, row.cart_count, row.purchase_count, row.purchase_quantity) == (2, 1, 0, 0)
checks.append("invalid events quarantined; legacy IDs derived; duplicate deliveries deduplicated; cancellations net purchases")

dataset = spark.createDataFrame([
    (10, "VIEW", 100.0, "Old", "old.category", "2026-10-20T12:00:00"),
    (10, "PURCHASE", 100.0, "New", "new.category", "2026-10-21T12:00:00")],
    "productId long, eventType string, price double, brand string, categoryCode string, time string")
dataset = dataset.withColumn("event_time", to_timestamp("time"))
top = top_products(dataset).cache()
assert top.count() == 1 and top.first().brand == "New" and top.first().purchases == 1
checks.append("dataset metadata changes preserve one aggregate per product")

# Use the real Spark JDBC class loader and MySQL table constraints.
spark._jvm.java.lang.Class.forName("com.mysql.cj.jdbc.Driver")
connection = spark._jvm.java.sql.DriverManager.getConnection(MYSQL_URL, MYSQL_USER, MYSQL_PASSWORD)
statement = connection.createStatement()
def sql(text):
    statement.execute(text)
def scalar(text):
    result = statement.executeQuery(text)
    try:
        assert result.next()
        return result.getString(1)
    finally:
        result.close()

sql("DROP TABLE IF EXISTS product_statistics, bigdata_top_products")
sql("CREATE TABLE product_statistics (product_id BIGINT PRIMARY KEY,view_count BIGINT,cart_count BIGINT,purchase_count BIGINT,purchase_quantity BIGINT,updated_at DATETIME(6)) ENGINE=InnoDB")
sql("CREATE TABLE bigdata_top_products (product_id BIGINT PRIMARY KEY,brand VARCHAR(10),category_code VARCHAR(255),views BIGINT,carts BIGINT,purchases BIGINT) ENGINE=InnoDB")
sql("INSERT INTO product_statistics(product_id,view_count) VALUES(10,99)")
sql("INSERT INTO bigdata_top_products(product_id,brand) VALUES(10,'Original')")
top_db = top.withColumnRenamed("productId", "product_id").withColumnRenamed("categoryCode", "category_code")

try:
    publish_snapshots(spark, [("product_statistics", stats.unionByName(stats))])
    raise AssertionError("Duplicate snapshot key accepted")
except ValueError:
    pass
assert scalar("SELECT view_count FROM product_statistics WHERE product_id=10") == "99"
try:
    publish_snapshots(spark, [("product_statistics", stats), ("bigdata_top_products", top_db.withColumn("brand", lit("x"*80)))])
    raise AssertionError("Invalid second table was published")
except Exception as error:
    assert not isinstance(error, AssertionError)
assert scalar("SELECT view_count FROM product_statistics WHERE product_id=10") == "99"
assert scalar("SELECT brand FROM bigdata_top_products WHERE product_id=10") == "Original"
publish_snapshots(spark, [("product_statistics", stats), ("bigdata_top_products", top_db)])
assert scalar("SELECT view_count FROM product_statistics WHERE product_id=10") == "2"
assert scalar("SELECT brand FROM bigdata_top_products WHERE product_id=10") == "New"
assert scalar("SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='product_statistics' AND index_name='PRIMARY'") == "1"
assert scalar("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND (table_name LIKE '%_stage_%' OR table_name LIKE '%_old_%')") == "0"
checks.append("failed multi-table snapshot leaves both serving tables intact; successful swap preserves primary keys and cleans staging")

# Restart a stateless sink at a legacy checkpoint with the new event columns.
with tempfile.TemporaryDirectory(prefix="spark-fixture-") as directory:
    root = Path(directory)
    inbox = root / "input"
    inbox.mkdir()
    checkpoint, output = str(root / "checkpoint"), str(root / "events")
    def write_input(name, offset):
        (inbox / name).write_text(json.dumps(dict(value=json.dumps(event()),topic="fixture",partition=0,offset=offset))+"\n")
    write_input("first.json", 1)
    def run_batch(legacy=False):
        raw = spark.readStream.schema(source.schema).json(str(inbox))
        good, _ = classify_events(raw)
        if legacy:
            good = good.drop("eventId", "orderId")
        query = (good.writeStream.format("parquet").option("path", output)
                 .option("checkpointLocation", checkpoint).trigger(availableNow=True).start())
        assert query.awaitTermination(60)
    run_batch(True)
    write_input("second.json", 2)
    run_batch()
    recovered = spark.read.option("mergeSchema", "true").parquet(output)
    assert recovered.count() == 2 and "eventId" in recovered.columns
checks.append("stream resumes legacy checkpoint and merges legacy/new Parquet schemas")
assert spark.sparkContext._jsc.hadoopConfiguration().get("dfs.replication") == "1"

# Run the three public dataset entry points against local files and the fixture DB.
# Share this Spark context so each main() can retain its normal stop() call.
class SharedSpark:
    def __getattr__(self, name):
        return getattr(spark, name)

    def stop(self):
        pass


with tempfile.TemporaryDirectory(prefix="dataset-fixture-") as directory:
    root = Path(directory)
    raw = root / "dataset" / "raw"
    raw.mkdir(parents=True)
    with gzip.open(raw / "2019-Oct.csv.gz", "wb") as output:
        output.write(Path("/tests/sample-events.csv").read_bytes())

    dataset_tables = {
        "bigdata_overview": "id INT PRIMARY KEY,total_events BIGINT,unique_users BIGINT,unique_products BIGINT,unique_categories BIGINT,updated_at DATETIME(6)",
        "bigdata_event_summary": "event_type VARCHAR(24) PRIMARY KEY,event_count BIGINT,updated_at DATETIME(6)",
        "bigdata_funnel": "id INT PRIMARY KEY,views BIGINT,carts BIGINT,purchases BIGINT,view_to_cart_rate DOUBLE,cart_to_purchase_rate DOUBLE,view_to_purchase_rate DOUBLE,updated_at DATETIME(6)",
        "bigdata_top_brands": "brand VARCHAR(120) PRIMARY KEY,views BIGINT,carts BIGINT,purchases BIGINT,purchase_revenue DOUBLE,updated_at DATETIME(6)",
        "bigdata_top_categories": "category VARCHAR(255) PRIMARY KEY,views BIGINT,carts BIGINT,purchases BIGINT,updated_at DATETIME(6)",
        "bigdata_top_products": "product_id BIGINT PRIMARY KEY,brand VARCHAR(120),category_code VARCHAR(255),views BIGINT,carts BIGINT,purchases BIGINT,updated_at DATETIME(6)",
    }
    for table, columns in dataset_tables.items():
        sql(f"DROP TABLE IF EXISTS {table}")
        sql(f"CREATE TABLE {table} ({columns}) ENGINE=InnoDB")

    previous_base = os.environ.get("HDFS_BASE_PATH")
    previous_timezone = spark.conf.get("spark.sql.session.timeZone")
    os.environ["HDFS_BASE_PATH"] = directory

    def shared_session(name, timezone="Asia/Ho_Chi_Minh"):
        spark.conf.set("spark.sql.session.timeZone", timezone)
        return SharedSpark()

    try:
        for module in [dataset_etl, dataset_analysis, dataset_analytics_to_mysql]:
            original_factory = module.spark_session
            module.spark_session = shared_session
            try:
                module.main()
            finally:
                module.spark_session = original_factory
    finally:
        if previous_base is None:
            os.environ.pop("HDFS_BASE_PATH", None)
        else:
            os.environ["HDFS_BASE_PATH"] = previous_base
        spark.conf.set("spark.sql.session.timeZone", previous_timezone)
        spark.sparkContext.setLogLevel("ERROR")

    assert scalar("SELECT CONCAT_WS(',',total_events,unique_users,unique_products,unique_categories) FROM bigdata_overview") == "8,3,2,2"
    assert scalar("SELECT CONCAT_WS(',',views,carts,purchases) FROM bigdata_funnel") == "4,2,2"
    assert scalar("SELECT COUNT(*) FROM bigdata_top_products") == "2"
    for table in dataset_tables:
        assert int(scalar(f"SELECT COUNT(*) FROM {table}")) > 0

checks.append("all three dataset main functions publish six MySQL tables from the CSV fixture with expected counts")
statement.close()
connection.close()
stats.unpersist()
top.unpersist()
spark.stop()
print("FOUNDATION_SPARK_PASS " + json.dumps(checks))
