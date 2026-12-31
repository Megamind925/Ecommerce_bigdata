import json
import uuid

from analytics_streaming_to_mysql import keyed_events, statistics_deltas
from kafka_to_hdfs import classify_events
from tests.spark_case import SparkCase


class EventIngestTests(SparkCase):
    def accepted(self, *kinds):
        rows = [
            (json.dumps(dict(
                userId=1, productId=10, eventType=kind, quantity=1,
                timestamp="2026-12-10T12:00:00", eventId=str(uuid.uuid4()), orderId=None,
            )), "fixture", 0, offset)
            for offset, kind in enumerate(kinds)
        ]
        source = self.spark.createDataFrame(rows, "value string, topic string, partition int, offset long")
        return classify_events(source)[0]

    def test_cart_removal_is_stored(self):
        kinds = {r.eventType for r in self.accepted("ADD_TO_CART", "REMOVE_FROM_CART", "UNKNOWN").collect()}
        self.assertEqual(kinds, {"ADD_TO_CART", "REMOVE_FROM_CART"})

    def test_cart_removal_does_not_change_statistics(self):
        # Số lượt thêm giỏ trên dashboard đo phễu chuyển đổi nên không giảm khi khách xóa.
        row = statistics_deltas(keyed_events(self.accepted("ADD_TO_CART", "REMOVE_FROM_CART"))).first()
        self.assertEqual((row.view_count, row.cart_count, row.purchase_count), (0, 1, 0))
