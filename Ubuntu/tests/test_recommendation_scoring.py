import math
import uuid
from datetime import datetime, timedelta

from pyspark.sql import Row

from recommendation_core import (
    DEFAULT_WEIGHTS,
    clean_shop_events,
    conversion_weights,
    drop_out_of_range_ids,
    drop_removed_carts,
    interaction_scores,
    k_core,
    sample_users,
)
from tests.spark_case import SparkCase

T0 = datetime(2026, 11, 1)
SCHEMA = "userId long, productId long, eventType string, quantity int, event_time timestamp, eventId string"


class ScoringTests(SparkCase):
    def events(self, rows):
        """rows: (userId, productId, eventType[, eventId[, event_time[, quantity]]])."""
        full = []
        for row in rows:
            user, product, kind = row[:3]
            event_id = row[3] if len(row) > 3 and row[3] is not None else str(uuid.uuid4())
            when = row[4] if len(row) > 4 else T0
            quantity = row[5] if len(row) > 5 else 1
            full.append((user, product, kind, quantity, when, event_id))
        return self.spark.createDataFrame(full, SCHEMA)

    def scores(self, pairs):
        return self.spark.createDataFrame(
            [Row(user=u, item=i, rating=1.0) for u, i in pairs],
            "user int, item int, rating double",
        )

    def test_weighted_sum_and_log(self):
        scores = interaction_scores(
            self.events([(1, 1, "VIEW"), (1, 1, "ADD_TO_CART"), (1, 1, "PURCHASE")]),
            DEFAULT_WEIGHTS,
        )
        self.assertAlmostEqual(scores.first().rating, math.log1p(9.0))

    def test_output_columns(self):
        scores = interaction_scores(self.events([(1, 1, "VIEW")]), DEFAULT_WEIGHTS)
        self.assertEqual(scores.columns, ["user", "item", "rating"])

    def test_purchase_then_cancel_dropped(self):
        scores = interaction_scores(
            self.events([(1, 1, "PURCHASE"), (1, 1, "ORDER_CANCELLED")]), DEFAULT_WEIGHTS
        )
        self.assertEqual(scores.count(), 0)

    def test_quantity_ignored(self):
        scores = interaction_scores(self.events([(1, 1, "PURCHASE", None, T0, 10)]), DEFAULT_WEIGHTS)
        self.assertAlmostEqual(scores.first().rating, math.log1p(5.0))

    def test_duplicate_event_id_counted_once(self):
        cleaned = clean_shop_events(self.events([(1, 1, "VIEW", "e1"), (1, 1, "VIEW", "e1")]))
        self.assertEqual(cleaned.count(), 1)

    def test_legacy_events_without_id_all_kept(self):
        rows = [(1, 1, "VIEW", None, T0, 1), (1, 1, "VIEW", None, T0, 1)]
        df = self.spark.createDataFrame(
            [(u, p, k, q, w, None) for u, p, k, _, w, q in rows], SCHEMA
        )
        self.assertEqual(clean_shop_events(df).count(), 2)

    def test_null_user_dropped(self):
        cleaned = clean_shop_events(self.events([(None, 1, "VIEW"), (2, 1, "VIEW")]))
        self.assertEqual([r.userId for r in cleaned.collect()], [2])

    def rating_after_removals(self, steps):
        """steps: danh sách (userId, eventType) theo thứ tự thời gian, cùng sản phẩm 1."""
        rows = [(u, 1, kind, None, T0 + timedelta(minutes=i)) for i, (u, kind) in enumerate(steps)]
        scores = interaction_scores(drop_removed_carts(self.events(rows)), DEFAULT_WEIGHTS)
        return {r.user: r.rating for r in scores.collect()}

    def test_removed_cart_keeps_only_the_view(self):
        ratings = self.rating_after_removals([(1, "VIEW"), (1, "ADD_TO_CART"), (1, "REMOVE_FROM_CART")])
        self.assertAlmostEqual(ratings[1], math.log1p(1.0))

    def test_one_removal_cancels_every_earlier_add(self):
        ratings = self.rating_after_removals(
            [(1, "VIEW"), (1, "ADD_TO_CART"), (1, "ADD_TO_CART"), (1, "REMOVE_FROM_CART")]
        )
        self.assertAlmostEqual(ratings[1], math.log1p(1.0))

    def test_adding_again_after_removal_counts(self):
        ratings = self.rating_after_removals(
            [(1, "ADD_TO_CART"), (1, "REMOVE_FROM_CART"), (1, "ADD_TO_CART")]
        )
        self.assertAlmostEqual(ratings[1], math.log1p(3.0))

    def test_removal_without_add_keeps_view_and_purchase(self):
        ratings = self.rating_after_removals([(1, "VIEW"), (1, "PURCHASE"), (1, "REMOVE_FROM_CART")])
        self.assertAlmostEqual(ratings[1], math.log1p(6.0))

    def test_removal_only_affects_the_same_user_and_product(self):
        events = self.events([
            (1, 1, "ADD_TO_CART"), (2, 1, "ADD_TO_CART"), (1, 2, "ADD_TO_CART"),
            (1, 1, "REMOVE_FROM_CART", None, T0 + timedelta(minutes=1)),
        ])
        scores = interaction_scores(drop_removed_carts(events), DEFAULT_WEIGHTS)
        self.assertEqual({(r.user, r.item) for r in scores.collect()}, {(2, 1), (1, 2)})

    def test_half_life(self):
        scores = interaction_scores(
            self.events([(1, 1, "VIEW", None, T0 - timedelta(days=30))]),
            DEFAULT_WEIGHTS,
            now=T0,
            half_life_days=30,
        )
        self.assertAlmostEqual(scores.first().rating, math.log1p(0.5), places=6)

    def test_out_of_range_ids(self):
        kept, dropped = drop_out_of_range_ids(
            self.events([(1, 1, "VIEW"), (2 ** 31, 1, "VIEW"), (3, 0, "VIEW")])
        )
        self.assertEqual((kept.count(), dropped), (1, 2))

    def conversion_fixture(self):
        rows = [(1, p, "VIEW") for p in range(1, 11)]
        rows += [(1, p, "ADD_TO_CART") for p in (1, 2, 3, 4)]
        rows += [(1, p, "PURCHASE") for p in (1, 2)]
        return self.events(rows)

    def test_conversion_weights(self):
        result = conversion_weights(self.conversion_fixture())
        self.assertAlmostEqual(result["view_purchase_rate"], 0.2)
        self.assertAlmostEqual(result["cart_purchase_rate"], 0.5)
        self.assertAlmostEqual(result["weights"]["VIEW"], 1.0)
        self.assertAlmostEqual(result["weights"]["ADD_TO_CART"], 2.5)
        self.assertAlmostEqual(result["weights"]["PURCHASE"], 5.0)
        self.assertAlmostEqual(result["weights"]["ORDER_CANCELLED"], -5.0)

    def test_conversion_weights_capped(self):
        rows = [(1, p, "VIEW") for p in range(1, 101)] + [(1, 1, "PURCHASE")]
        result = conversion_weights(self.events(rows), max_weight=20.0)
        self.assertEqual(result["weights"]["PURCHASE"], 20.0)
        self.assertEqual(result["weights"]["ORDER_CANCELLED"], -20.0)

    def test_conversion_cart_weight_not_below_view(self):
        rows = [(1, p, "VIEW") for p in range(1, 11)] + [(1, 1, "PURCHASE"), (1, 5, "ADD_TO_CART")]
        self.assertEqual(conversion_weights(self.events(rows))["weights"]["ADD_TO_CART"], 1.0)

    def test_conversion_weights_no_purchase_uses_default(self):
        result = conversion_weights(self.events([(1, 1, "VIEW")]))
        self.assertEqual(result["weights"], DEFAULT_WEIGHTS)
        self.assertEqual(result["view_purchase_rate"], 0.0)

    def test_k_core(self):
        # user 3 chỉ có một item nên bị bỏ; những user/item còn lại đều đủ 2 tương tác.
        pairs = [(1, 1), (1, 2), (2, 1), (2, 2), (3, 1), (4, 4), (4, 1), (5, 4), (5, 2)]
        result = k_core(self.scores(pairs), k=2, rounds=2)
        users = result.groupBy("user").count().collect()
        items = result.groupBy("item").count().collect()
        self.assertTrue(all(r["count"] >= 2 for r in users))
        self.assertTrue(all(r["count"] >= 2 for r in items))
        self.assertNotIn(3, [r.user for r in users])

    def test_sample_users_caps_distinct_users_and_keeps_their_events(self):
        events = self.events([(u, i, "VIEW") for u in range(1, 51) for i in (1, 2, 3)])
        sampled = sample_users(events, 10)
        users = sampled.select("userId").distinct().count()
        self.assertTrue(1 <= users <= 10, users)
        self.assertEqual(sampled.count(), users * 3)
        self.assertEqual(sorted(sampled.columns), sorted(events.columns))

    def test_sample_users_is_repeatable(self):
        events = self.events([(u, 1, "VIEW") for u in range(1, 201)])
        first = {r.userId for r in sample_users(events, 20).select("userId").collect()}
        again = {r.userId for r in sample_users(events, 20).select("userId").collect()}
        self.assertEqual(first, again)

    def test_sample_users_filters_by_user_hash(self):
        # Lọc theo hàm băm chỉ cần xét từng dòng; distinct + sắp xếp ngẫu nhiên trên toàn bộ
        # 3,3 triệu user làm Spark hết bộ nhớ.
        events = self.events([(u, 1, "VIEW") for u in range(1, 201)])
        plan = sample_users(events, 20)._jdf.queryExecution().optimizedPlan().toString()
        self.assertIn("xxhash64", plan)

    def test_sample_users_keeps_everything_when_under_cap(self):
        events = self.events([(u, 1, "VIEW") for u in range(1, 6)])
        self.assertEqual(sample_users(events, 10).count(), 5)
