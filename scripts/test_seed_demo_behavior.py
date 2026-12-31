"""Chạy: python -m unittest scripts/test_seed_demo_behavior.py -v (từ thư mục gốc)."""
import os
import random
import sys
import unittest

sys.path.insert(0, os.path.dirname(__file__))

from seed_demo_behavior import plan_customer, taste_groups  # noqa: E402


def product(pid, category, stock=10, active=True):
    return {"productId": pid, "categoryId": category, "stockQuantity": stock, "active": active, "price": 100.0}


PRODUCTS = (
    [product(i, 1) for i in range(1, 11)]
    + [product(i, 2) for i in range(11, 19)]
    + [product(i, 3, stock=2 if i < 23 else 10) for i in range(19, 25)]
    + [product(i, 4) for i in range(25, 27)]
    + [product(99, 1, active=False)]
)


class SeedPlanTests(unittest.TestCase):
    def test_groups_pick_largest_categories(self):
        groups = taste_groups(PRODUCTS)
        self.assertEqual([g[0]["categoryId"] for g in groups], [1, 2, 3])
        self.assertNotIn(99, [p["productId"] for g in groups for p in g])

    def test_plan_is_deterministic(self):
        groups = taste_groups(PRODUCTS)
        first = plan_customer(1, groups, PRODUCTS, random.Random(42))
        second = plan_customer(1, groups, PRODUCTS, random.Random(42))
        self.assertEqual(first, second)
        self.assertEqual(first["email"], "demo1@example.test")

    def test_views_mostly_in_taste(self):
        groups = taste_groups(PRODUCTS)
        plan = plan_customer(2, groups, PRODUCTS, random.Random(7))
        taste = {p["productId"] for p in groups[1]}
        viewed = set(plan["views"])
        self.assertEqual(len(viewed), 10)
        self.assertGreaterEqual(len(viewed & taste), 8)
        self.assertTrue(set(plan["carts"]) <= viewed)

    def test_order_skips_low_stock(self):
        groups = taste_groups(PRODUCTS)
        stock = {p["productId"]: p["stockQuantity"] for p in PRODUCTS}
        for index in range(1, 10):
            plan = plan_customer(index, groups, PRODUCTS, random.Random(index))
            self.assertLessEqual(len(plan["order"]), 2)
            self.assertTrue(all(stock[pid] >= 5 for pid in plan["order"]))

    def test_customer_index_round_robin(self):
        groups = taste_groups(PRODUCTS)
        group_of = {p["productId"]: g for g, group in enumerate(groups) for p in group}
        for index in (1, 4, 7):
            plan = plan_customer(index, groups, PRODUCTS, random.Random(index))
            self.assertEqual(group_of[plan["order"][0]], 0)


class ConsoleTests(unittest.TestCase):
    def test_vietnamese_output_on_cp1252_console(self):
        import io
        from seed_demo_behavior import use_utf8_console

        raw = io.BytesIO()
        stream = io.TextIOWrapper(raw, encoding="cp1252")
        use_utf8_console(stream)
        print("thêm giỏ", file=stream)
        stream.flush()
        self.assertIn("thêm giỏ".encode("utf-8"), raw.getvalue())


if __name__ == "__main__":
    unittest.main()
