from recommendation_core import (
    StageTimer,
    popular_baseline,
    precision_at_k,
    similar_items,
    top_n_for_users,
    train_als,
)
from tests.spark_case import SparkCase


class ModelTests(SparkCase):
    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        # Hai nhóm rõ ràng: user 1-4 dùng item 1-3, user 5-8 dùng item 4-6.
        rows = [(u, i, 1.0) for u in range(1, 5) for i in (1, 2, 3)]
        rows += [(u, i, 1.0) for u in range(5, 9) for i in (4, 5, 6)]
        cls.scores = cls.spark.createDataFrame(rows, "user int, item int, rating double")
        cls.model = train_als(cls.scores, alpha=40.0)

    def test_top_n_shape(self):
        recs = top_n_for_users(self.model, 3)
        self.assertEqual(recs.columns, ["user_id", "rank_no", "product_id", "score"])
        rows = recs.where("user_id = 1").orderBy("rank_no").collect()
        self.assertEqual([r.rank_no for r in rows], [1, 2, 3])
        scores = [r.score for r in rows]
        self.assertEqual(scores, sorted(scores, reverse=True))

    def test_top_n_for_subset(self):
        users = self.spark.createDataFrame([(1,), (5,)], "user int")
        recs = top_n_for_users(self.model, 2, users=users)
        self.assertEqual(sorted({r.user_id for r in recs.collect()}), [1, 5])

    def test_similar_items_excludes_self_and_bounded(self):
        sim = similar_items(self.model, 2)
        self.assertEqual(sim.columns, ["product_id", "rank_no", "similar_product_id", "score"])
        self.assertEqual(sim.where("product_id = similar_product_id").count(), 0)
        self.assertEqual(sim.where("score < 0 or score > 1").count(), 0)
        self.assertEqual(sim.where("product_id = 1").count(), 2)

    def test_similar_items_groups(self):
        top = similar_items(self.model, 1).where("product_id = 1").first()
        self.assertIn(top.similar_product_id, (2, 3))

    def test_similar_items_query_subset(self):
        query = self.spark.createDataFrame([(4,)], "item int")
        sim = similar_items(self.model, 2, query_items=query)
        self.assertEqual({r.product_id for r in sim.collect()}, {4})

    def test_similar_items_lsh_path(self):
        sim = similar_items(self.model, 2, exact_max_items=1)
        self.assertGreater(sim.count(), 0)
        self.assertEqual(sim.where("product_id = similar_product_id").count(), 0)
        self.assertEqual(sim.where("score < 0 or score > 1 or rank_no > 2").count(), 0)

    def test_lsh_path_prunes_dissimilar_pairs(self):
        # Hai nhóm không liên quan: LSH phải loại các cặp khác nhóm thay vì giữ gần như mọi cặp.
        sim = similar_items(self.model, 5, exact_max_items=1)
        self.assertEqual(sim.where("score < 0.3").count(), 0)
        cross = sim.where("(product_id <= 3 and similar_product_id >= 4) or (product_id >= 4 and similar_product_id <= 3)")
        self.assertEqual(cross.count(), 0)

    def test_precision_at_k(self):
        rec = self.spark.createDataFrame([(1, 1, 10), (1, 2, 11)], "user_id long, rank_no int, product_id long")
        truth = self.spark.createDataFrame([(1, 10)], "user_id long, product_id long")
        self.assertAlmostEqual(precision_at_k(rec, truth, k=2), 0.5)

    def test_precision_counts_users_without_recommendations(self):
        rec = self.spark.createDataFrame([(1, 1, 10)], "user_id long, rank_no int, product_id long")
        truth = self.spark.createDataFrame([(1, 10), (2, 10)], "user_id long, product_id long")
        self.assertAlmostEqual(precision_at_k(rec, truth, k=1), 0.5)

    def test_popular_baseline_same_for_all(self):
        events = self.spark.createDataFrame(
            [(1, 7, "PURCHASE"), (2, 7, "ADD_TO_CART"), (3, 8, "ADD_TO_CART"), (4, 9, "VIEW")],
            "userId long, productId long, eventType string",
        )
        users = self.spark.createDataFrame([(1,), (2,)], "user_id long")
        base = popular_baseline(events, users, k=2)
        self.assertEqual(base.columns, ["user_id", "rank_no", "product_id"])
        for user in (1, 2):
            items = [r.product_id for r in base.where(f"user_id = {user}").orderBy("rank_no").collect()]
            self.assertEqual(items, [7, 8])

    def test_stage_timer(self):
        timer = StageTimer()
        with timer.stage("read"):
            pass
        self.assertIn("read", timer.ms)
        self.assertGreaterEqual(timer.ms["read"], 0)
