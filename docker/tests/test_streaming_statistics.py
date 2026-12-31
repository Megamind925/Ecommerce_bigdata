"""Real Parquet streaming + isolated MySQL fixtures; no business data is used."""
import json
import hashlib
import tempfile
import uuid
from datetime import datetime
from pathlib import Path

from analytics_streaming_to_mysql import EVENT_SCHEMA, StatisticsWriter, start_statistics_stream
from runtime_config import MYSQL_PASSWORD, MYSQL_URL, MYSQL_USER, spark_session


assert MYSQL_URL.startswith("jdbc:mysql://mysql:3306/ecommerce_stock_test?"), "Dedicated fixture DB required"
spark = spark_session("StreamingStatisticsFixtures")
spark.sparkContext.setLogLevel("ERROR")
spark.conf.set("spark.sql.shuffle.partitions", "2")
spark._jvm.java.lang.Class.forName("com.mysql.cj.jdbc.Driver")
connection = spark._jvm.java.sql.DriverManager.getConnection(MYSQL_URL, MYSQL_USER, MYSQL_PASSWORD)
statement = connection.createStatement()
checks = []


def sql(value):
    statement.execute(value)


def scalar(value):
    result = statement.executeQuery(value)
    try:
        assert result.next()
        return result.getString(1)
    finally:
        result.close()


def stats(product_id):
    result = statement.executeQuery(
        f"SELECT view_count,cart_count,purchase_count,purchase_quantity FROM product_statistics WHERE product_id={product_id}")
    try:
        assert result.next(), f"Missing product {product_id}"
        return tuple(result.getLong(index) for index in range(1, 5))
    finally:
        result.close()


def event(kind="VIEW", product_id=10, quantity=1, **changes):
    value = dict(userId=1, productId=product_id, eventType=kind, quantity=quantity,
                 event_time=datetime(2026, 10, 23, 12), eventId=str(uuid.uuid4()), orderId=None)
    value.update(changes)
    return value


tables = ["product_statistics", "stream_statistics_state", "stream_statistics_events",
          "stream_statistics_totals", "stream_statistics_event_stage", "stream_statistics_delta_stage"]
sql("DROP TABLE IF EXISTS " + ",".join(tables))
sql("CREATE TABLE product_statistics (product_id BIGINT PRIMARY KEY,view_count BIGINT,cart_count BIGINT,purchase_count BIGINT,purchase_quantity BIGINT,updated_at DATETIME(6)) ENGINE=InnoDB")
sql("INSERT INTO product_statistics VALUES(999,99,0,0,0,NOW(6))")

try:
    with tempfile.TemporaryDirectory(prefix="stream-statistics-") as directory:
        root = Path(directory)
        inbox = root / "events"
        inbox.mkdir()
        checkpoint = str(root / "checkpoint")

        def append(values, legacy=False):
            frame = spark.createDataFrame(values, EVENT_SCHEMA)
            if legacy:
                frame = frame.drop("eventId", "orderId")
            frame.coalesce(1).write.mode("append").parquet(str(inbox))

        def run(path=checkpoint):
            query = start_statistics_stream(spark, str(inbox), path, available_now=True, max_files=1)
            try:
                assert query.awaitTermination(120), "Streaming fixture timed out"
            finally:
                if query.isActive:
                    query.stop()

        run()
        assert stats(999) == (99, 0, 0, 0)
        checks.append("empty source starts and preserves imported counts")

        # Two genuinely separate old rows with identical content must both count.
        legacy = event(eventId=None)
        append([legacy, legacy], legacy=True)
        writer = StatisticsWriter(spark, str(inbox))
        writer._ensure_tables(statement)
        sql("ALTER TABLE stream_statistics_events ADD CONSTRAINT fixture_reject_events CHECK(occurrences<0)")
        try:
            run()
            raise AssertionError("Injected transaction failure was ignored")
        except Exception as error:
            assert "fixture_reject_events" in str(error), str(error)
        assert stats(999) == (99, 0, 0, 0)
        assert scalar("SELECT COUNT(*) FROM stream_statistics_events") == "0"
        assert scalar("SELECT COUNT(*) FROM stream_statistics_totals") == "0"
        assert scalar("SELECT COUNT(*) FROM stream_statistics_state") == "0"
        sql("ALTER TABLE stream_statistics_events DROP CHECK fixture_reject_events")
        run()
        assert stats(10) == (2, 0, 0, 0)
        assert scalar("SELECT COUNT(*) FROM product_statistics WHERE product_id=999") == "0"
        checks.append("initial failure rolls back imported-count replacement and ledger; checkpoint retry succeeds")

        view = event(product_id=20)
        append([view, view])
        run()
        assert stats(20) == (1, 0, 0, 0)
        unchanged = scalar("SELECT updated_at FROM product_statistics WHERE product_id=20")

        append([view, event("ADD_TO_CART", quantity=3), event("PURCHASE", quantity=4, orderId=101),
                event("ORDER_CANCELLED", product_id=12, quantity=2, orderId=200), event(quantity=0)])
        run()
        assert stats(10) == (2, 1, 1, 4)
        assert stats(20) == (1, 0, 0, 0)
        assert stats(12) == (0, 0, 0, 0)
        assert scalar("SELECT purchase_count FROM stream_statistics_totals WHERE product_id=12") == "-1"
        assert scalar("SELECT updated_at FROM product_statistics WHERE product_id=20") == unchanged
        checks.append("new files update only affected products; duplicates within/across batches are ignored")

        append([event("PURCHASE", product_id=12, quantity=2, orderId=200),
                event("ORDER_CANCELLED", quantity=4, orderId=101), event()])
        run()
        assert stats(10) == (3, 1, 0, 0)
        assert stats(12) == (0, 0, 0, 0)
        assert scalar("SELECT purchase_count FROM stream_statistics_totals WHERE product_id=12") == "0"
        checks.append("late purchases reconcile earlier cancellations; signed totals do not lose negative deltas")

        ledger_count = scalar("SELECT COUNT(*) FROM stream_statistics_events")
        timestamp = scalar("SELECT updated_at FROM product_statistics WHERE product_id=10")
        run()
        run(str(root / "replayed-checkpoint"))
        assert stats(10) == (3, 1, 0, 0) and stats(20) == (1, 0, 0, 0)
        assert scalar("SELECT COUNT(*) FROM stream_statistics_events") == ledger_count
        assert scalar("SELECT updated_at FROM product_statistics WHERE product_id=10") == timestamp
        checks.append("restart and replay with a fresh checkpoint preserve totals and duplicate legacy-row multiplicity")

        changed = dict(view, quantity=99)
        try:
            writer.publish(spark.createDataFrame([changed], EVENT_SCHEMA), 900)
            raise AssertionError("Conflicting event payload accepted")
        except ValueError:
            pass
        try:
            writer.publish(spark.createDataFrame([view, changed], EVENT_SCHEMA), 901)
            raise AssertionError("Conflicting payloads in one batch accepted")
        except ValueError:
            pass
        assert stats(20) == (1, 0, 0, 0)
        assert scalar("SELECT COUNT(*) FROM stream_statistics_events") == ledger_count
        checks.append("conflicting event IDs fail without changing statistics or the ledger")

        pending = event()
        rejected_key = hashlib.sha256(("id:" + pending["eventId"]).encode()).hexdigest()
        sql(f"ALTER TABLE stream_statistics_events ADD CONSTRAINT fixture_reject_events CHECK(event_key<>'{rejected_key}')")
        append([pending])
        try:
            run()
            raise AssertionError("Injected incremental failure was ignored")
        except Exception as error:
            assert "fixture_reject_events" in str(error), str(error)
        assert stats(10) == (3, 1, 0, 0)
        assert scalar("SELECT COUNT(*) FROM stream_statistics_events") == ledger_count
        sql("ALTER TABLE stream_statistics_events DROP CHECK fixture_reject_events")
        run()
        assert stats(10) == (4, 1, 0, 0)
        assert scalar("SELECT COUNT(*) FROM stream_statistics_events") == str(int(ledger_count) + 1)
        checks.append("incremental SQL failure rolls back counters and ledger; restart applies pending events once")
        assert scalar("SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='product_statistics' AND index_name='PRIMARY'") == "1"
        assert scalar("SELECT COUNT(*) FROM stream_statistics_event_stage") == "0"
        assert scalar("SELECT COUNT(*) FROM stream_statistics_delta_stage") == "0"
        live = start_statistics_stream(spark, str(inbox), checkpoint, trigger_seconds=1)
        try:
            live.processAllAvailable()
            query_id = str(live.id)
            incoming = event()
            append([incoming])
            live.processAllAvailable()
            assert live.isActive and str(live.id) == query_id
            assert stats(10) == (5, 1, 0, 0)
            timestamp = scalar("SELECT updated_at FROM product_statistics WHERE product_id=10")
            append([incoming])
            live.processAllAvailable()
            assert stats(10) == (5, 1, 0, 0)
            assert scalar("SELECT updated_at FROM product_statistics WHERE product_id=10") == timestamp
        finally:
            live.stop()
        checks.append("a running processing-time stream picks up new files and ignores redelivery without restarting")
finally:
    if scalar("SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema=DATABASE() AND constraint_name='fixture_reject_events'") == "1":
        sql("ALTER TABLE stream_statistics_events DROP CHECK fixture_reject_events")
    statement.close()
    connection.close()
    spark.stop()

print("STREAMING_STATISTICS_PASS " + json.dumps(checks))
