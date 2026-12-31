"""HTTP integration check; --write also creates a test customer/order and events."""
import argparse
import json
import os
import secrets
import time
import uuid
from urllib.error import HTTPError
from urllib.request import Request, urlopen


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://localhost:8088")
    parser.add_argument("--write", action="store_true", help="Create a test customer and order")
    parser.add_argument("--wait-analytics", type=int, default=0, metavar="SECONDS")
    args = parser.parse_args()
    if args.wait_analytics and not args.write:
        parser.error("--wait-analytics requires --write")
    admin_token = os.getenv("SMOKE_ADMIN_TOKEN", "").strip()
    if args.wait_analytics and not admin_token:
        parser.error("--wait-analytics requires an ADMIN login token in SMOKE_ADMIN_TOKEN")

    def request(path, payload=None, token=None, idempotency_key=None, method=None):
        headers = {"Content-Type": "application/json"}
        if idempotency_key:
            headers["Idempotency-Key"] = idempotency_key
        if token:
            headers["Authorization"] = f"Bearer {token}"
        data = json.dumps(payload).encode() if payload is not None else None
        with urlopen(Request(args.url.rstrip("/") + path, data=data, headers=headers, method=method), timeout=30) as response:
            raw = response.read()
            return json.loads(raw) if "application/json" in response.headers.get("Content-Type", "") else raw

    def expect_status(path, expected_status, token=None):
        try:
            request(path, token=token)
        except HTTPError as error:
            assert error.code == expected_status, f"{path}: expected {expected_status}, got {error.code}"
        else:
            raise AssertionError(f"{path}: expected HTTP {expected_status}, but access was allowed")

    if admin_token:
        assert request("/api/auth/me", token=admin_token)["role"] == "ADMIN", "SMOKE_ADMIN_TOKEN must belong to an ADMIN"

    assert request("/healthz").strip() == b"ok"
    assert b'<div id="root">' in request("/admin/dashboard"), "SPA fallback failed"
    assert b'<div id="root">' in request("/profile"), "Profile SPA route failed"
    products = request("/api/products")
    assert products, "No seed products were imported"
    statistics_paths = ["/api/statistics/products"] + [
        f"/api/bigdata/{endpoint}"
        for endpoint in ("overview", "events", "funnel", "top-brands", "top-categories", "top-products")
    ]
    for path in statistics_paths:
        expect_status(path, 401)
        if admin_token:
            request(path, token=admin_token)
    print(f"PASS: Nginx, SPA routing, API proxy, {len(products)} products, statistics require authentication")
    if admin_token:
        print("PASS: ADMIN can read all dashboard endpoints")
    if not args.write:
        return

    product = next(p for p in products if (p.get("stockQuantity") or 0) > 0)
    product_id = product["productId"]
    email = f"docker-smoke-{secrets.token_hex(6)}@example.test"
    password = secrets.token_urlsafe(18)
    registered = request("/api/auth/register", {
        "fullName": "Docker Smoke Test", "email": email, "password": password,
        "phone": "0900000000", "address": "Docker test address",
    })
    logged_in = request("/api/auth/login", {"email": email, "password": password})
    token = logged_in["token"]
    assert logged_in["userId"] == registered["userId"]
    assert request("/api/auth/me", token=token)["email"] == email
    saved_profile = request("/api/auth/me", {
        "fullName": "Docker Smoke Test Updated", "phone": "0900000001", "address": "Updated test address",
    }, token=token, method="PUT")
    assert saved_profile["fullName"] == "Docker Smoke Test Updated"
    assert saved_profile["phone"] == "0900000001" and saved_profile["email"] == email
    assert request("/api/auth/me", token=token) == saved_profile

    for path in statistics_paths:
        expect_status(path, 403, token)
    print("PASS: CUSTOMER cannot read dashboard statistics")

    before = {}
    if args.wait_analytics:
        before = next((r for r in request("/api/statistics/products", token=admin_token)
                       if r["productId"] == product_id), {})
    for event_type in ("VIEW", "ADD_TO_CART"):
        request("/api/events", {"eventId": str(uuid.uuid4()), "productId": product_id,
                                "eventType": event_type, "quantity": 1}, token=token)
    order = request("/api/orders", {
        "customerName": "Docker Smoke Test",
        "phone": "0900000000", "shippingAddress": "Docker test address",
        "items": [{"productId": product_id, "quantity": 1, "expectedUnitPrice": str(product["price"])}],
    }, token=token, idempotency_key=str(uuid.uuid4()))
    assert order["orderId"] and order["totalAmount"] == product["price"]
    assert order["userId"] == registered["userId"], "Order owner must come from the login token"
    assert request(f"/api/products/{product_id}")["stockQuantity"] == product["stockQuantity"] - 1
    request("/api/auth/logout", {}, token)
    request("/api/auth/logout", {}, registered["token"])
    print(f"PASS: registration, login, profile, order {order['orderId']}, stock update, logout, event submission")

    if args.wait_analytics:
        deadline = time.monotonic() + args.wait_analytics
        while time.monotonic() < deadline:
            rows = request("/api/statistics/products", token=admin_token)
            row = next((r for r in rows if r["productId"] == product_id), None)
            # Fresh Kafka/HDFS starts from zero even when MySQL has imported statistics.
            if row and row.get("updatedAt") != before.get("updatedAt") and all(
                row.get(key, 0) >= 1 for key in ("viewCount", "cartCount", "purchaseCount", "purchaseQuantity")
            ):
                print("PASS: Kafka -> Spark -> HDFS -> analytics -> MySQL -> API")
                return
            time.sleep(5)
        raise AssertionError("Analytics did not reflect the events before the timeout")


if __name__ == "__main__":
    main()
