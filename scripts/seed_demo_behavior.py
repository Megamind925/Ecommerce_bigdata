"""Tạo hành vi demo cho hệ thống khuyến nghị qua API thật của shop.

Mỗi khách demo được gán một "gu" (một trong 3 danh mục có nhiều sản phẩm nhất),
rồi xem, thêm giỏ và mua hàng qua chính các API website đang dùng. Dữ liệu vì vậy
đi qua toàn bộ luồng: backend → outbox → Kafka → HDFS → Spark ALS → MySQL.

Lưu ý: phần mua hàng tạo đơn thật và trừ tồn kho thật (tắt bằng --no-orders).

Chạy: python scripts/seed_demo_behavior.py [--customers 10] [--seed 42] [--no-orders]
"""
import argparse
import json
import random
import sys
import urllib.error
import urllib.request
import uuid
from collections import Counter

GROUPS = 3
TASTE_PRODUCTS = 8
OTHER_PRODUCTS = 2
CART_RATE = 0.4
ORDER_PRODUCTS = 2
MIN_STOCK_FOR_ORDER = 5


# 1. KẾ HOẠCH (hàm thuần, không gọi mạng)
def taste_groups(products, groups=GROUPS):
    """Sản phẩm đang bán của `groups` danh mục có nhiều sản phẩm nhất."""
    active = [p for p in products if p.get("active", True)]
    sizes = Counter(p["categoryId"] for p in active)
    top = [category for category, _ in sorted(sizes.items(), key=lambda kv: (-kv[1], kv[0]))[:groups]]
    return [[p for p in active if p["categoryId"] == category] for category in top]


def plan_customer(index, groups, all_products, rng):
    """Khách thứ index (từ 1) thuộc nhóm (index - 1) % số nhóm."""
    taste = groups[(index - 1) % len(groups)]
    taste_ids = {p["productId"] for p in taste}
    others = [p for p in all_products if p.get("active", True) and p["productId"] not in taste_ids]

    chosen = rng.sample(taste, min(TASTE_PRODUCTS, len(taste)))
    chosen += rng.sample(others, min(OTHER_PRODUCTS, len(others)))
    views = []
    for p in chosen:
        views += [p["productId"]] * rng.randint(1, 3)
    carts = [p["productId"] for p in chosen if rng.random() < CART_RATE]

    buyable = [p for p in chosen if p["productId"] in taste_ids and p["stockQuantity"] >= MIN_STOCK_FOR_ORDER]
    order = [p["productId"] for p in buyable[:ORDER_PRODUCTS]]
    return {
        "email": f"demo{index}@example.test",
        "name": f"Khách demo {index}",
        "views": views,
        "carts": carts,
        "order": order,
    }


# 2. GỌI API
class Api:
    def __init__(self, base_url):
        self.base_url = base_url.rstrip("/")

    def call(self, method, path, body=None, token=None, headers=None):
        request = urllib.request.Request(
            f"{self.base_url}{path}",
            method=method,
            data=None if body is None else json.dumps(body).encode(),
            headers={"Content-Type": "application/json", **(headers or {})},
        )
        if token:
            request.add_header("Authorization", f"Bearer {token}")
        with urllib.request.urlopen(request, timeout=15) as response:
            raw = response.read()
            return json.loads(raw) if raw else None


def login(api, email, name, password):
    try:
        return api.call("POST", "/api/auth/register", {"fullName": name, "email": email, "password": password})["token"]
    except urllib.error.HTTPError as error:
        if error.code != 409:
            raise
    return api.call("POST", "/api/auth/login", {"email": email, "password": password})["token"]


def attempt(description, action):
    try:
        action()
        return True
    except urllib.error.HTTPError as error:
        print(f"Bỏ qua {description}: HTTP {error.code}")
    except urllib.error.URLError as error:
        print(f"Bỏ qua {description}: {error.reason}")
    return False


def send_event(api, token, product_id, event_type):
    api.call("POST", "/api/events", {
        "productId": product_id,
        "eventType": event_type,
        "quantity": 1,
        "eventId": str(uuid.uuid4()),
    }, token=token)


def place_order(api, token, product_ids, prices):
    api.call("POST", "/api/orders", {
        "customerName": "Khách demo",
        "phone": "0000000000",
        "shippingAddress": "Địa chỉ demo",
        "items": [{"productId": pid, "quantity": 1, "expectedUnitPrice": prices[pid]} for pid in product_ids],
    }, token=token, headers={"Idempotency-Key": str(uuid.uuid4())})


def use_utf8_console(stream):
    """Console Windows mặc định cp1252 không in được tiếng Việt."""
    if hasattr(stream, "reconfigure"):
        stream.reconfigure(encoding="utf-8", errors="replace")


def main(argv=None):
    use_utf8_console(sys.stdout)
    parser = argparse.ArgumentParser(description="Tạo hành vi demo cho hệ thống khuyến nghị.")
    # 127.0.0.1 thay vì localhost: trên Windows urllib thử IPv6 trước, chậm ~2 giây mỗi request.
    parser.add_argument("--base-url", default="http://127.0.0.1:8080")
    parser.add_argument("--customers", type=int, default=10)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--password", default="demo123456")
    parser.add_argument("--no-orders", action="store_true", help="không tạo đơn hàng, không trừ tồn kho")
    args = parser.parse_args(argv)

    # 3. LẤY SẢN PHẨM VÀ CHIA GU
    api = Api(args.base_url)
    products = api.call("GET", "/api/products")
    groups = taste_groups(products)
    if not groups:
        raise SystemExit("Không có sản phẩm đang bán để tạo hành vi demo.")
    prices = {p["productId"]: p["price"] for p in products}
    rng = random.Random(args.seed)

    # 4. MỖI KHÁCH: ĐĂNG NHẬP → XEM → THÊM GIỎ → MUA
    events = orders = 0
    for index in range(1, args.customers + 1):
        plan = plan_customer(index, groups, products, rng)
        try:
            token = login(api, plan["email"], plan["name"], args.password)
        except urllib.error.HTTPError as error:
            print(f"Bỏ qua {plan['email']}: không đăng nhập được (HTTP {error.code})")
            continue
        for pid in plan["views"]:
            events += attempt(f"VIEW sản phẩm {pid}", lambda pid=pid: send_event(api, token, pid, "VIEW"))
        for pid in plan["carts"]:
            events += attempt(f"ADD_TO_CART sản phẩm {pid}", lambda pid=pid: send_event(api, token, pid, "ADD_TO_CART"))
        if plan["order"] and not args.no_orders:
            orders += attempt(f"đơn hàng của {plan['email']}", lambda: place_order(api, token, plan["order"], prices))
        print(f"{plan['email']}: {len(plan['views'])} lượt xem, {len(plan['carts'])} thêm giỏ")

    # 5. TÓM TẮT
    print(f"\nĐã gửi {events} sự kiện và tạo {orders} đơn hàng cho {args.customers} khách demo.")
    print(f"Mật khẩu các tài khoản demo: {args.password}")
    print("Chạy tiếp để huấn luyện ngay: docker compose --profile bigdata run --rm spark-job recommend")


if __name__ == "__main__":
    main()
