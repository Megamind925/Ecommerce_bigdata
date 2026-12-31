import { useEffect, useRef, useState } from "react";
import {
  Link,
  useNavigate,
} from "react-router-dom";

import { useAuth } from "../auth/AuthContext.jsx";
import api from "../api/api";
import { useCart } from "../context/CartContext.jsx";

function CheckoutPage() {
  const navigate = useNavigate();

  const {
    user,
    isAuthenticated,
    clearSession,
  } = useAuth();

  const {
    cartItems,
    totalAmount,
    completeCheckout,
    refreshCartProducts,
  } = useCart();

  const [recipientDraft, setRecipientDraft] = useState({
    userId: null,
    fields: {},
  });
  const currentUserId = user?.userId ?? null;
  const formData = {
    customerName: user?.fullName ?? "",
    phone: user?.phone ?? "",
    shippingAddress: user?.address ?? "",
    ...(recipientDraft.userId === currentUserId ? recipientDraft.fields : {}),
  };

  const [isSubmitting, setIsSubmitting] =
    useState(false);

  const [error, setError] = useState("");
  const submitRequest = useRef(null);
  useEffect(() => () => submitRequest.current?.abort(), []);

  const formatPrice = (price) => {
    return Number(price).toLocaleString("vi-VN");
  };

  const handleChange = (event) => {
    const { name, value } = event.target;

    setRecipientDraft((currentDraft) => ({
      userId: currentUserId,
      fields: {
        ...(currentDraft.userId === currentUserId ? currentDraft.fields : {}),
        [name]: value,
      },
    }));
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    if (submitRequest.current) return;

    // Chưa đăng nhập thì chuyển sang trang đăng nhập.
    if (!isAuthenticated || !user) {
      navigate("/login", {
        state: {
          from: "/checkout",
        },
      });

      return;
    }

    if (cartItems.length === 0) {
      setError("Giỏ hàng đang trống.");
      return;
    }

    if (
      !formData.customerName.trim() ||
      !formData.phone.trim() ||
      !formData.shippingAddress.trim()
    ) {
      setError(
        "Vui lòng nhập đầy đủ thông tin nhận hàng."
      );
      return;
    }

    const controller = new AbortController();
    submitRequest.current = controller;
    const purchased = cartItems.map(item => ({ productId: item.productId, quantity: item.quantity }));
    const storageKey = `checkoutAttempt:${user.userId}`;
    let requestKey;
    try {
      setIsSubmitting(true);
      setError("");

      const orderRequest = {
        customerName:
          formData.customerName.trim(),

        phone:
          formData.phone.trim(),

        shippingAddress:
          formData.shippingAddress.trim(),

        items: cartItems.map((item) => ({
          productId: item.productId,
          quantity: item.quantity,
          expectedUnitPrice: String(item.price),
        })),
      };

      const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(JSON.stringify(orderRequest)));
      if (controller.signal.aborted) return;
      const fingerprint = Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, "0")).join("");
      let previous;
      try { previous = JSON.parse(localStorage.getItem(storageKey)); } catch { previous = null; }
      requestKey = previous?.fingerprint === fingerprint && /^[A-Za-z0-9_-]{16,100}$/.test(previous?.key || "") ? previous.key : crypto.randomUUID();
      localStorage.setItem(storageKey, JSON.stringify({ fingerprint, key: requestKey }));

      const response = await api.post(
        "/orders",
        orderRequest,
        { signal: controller.signal, headers: { "Idempotency-Key": requestKey } }
      );
      if (controller.signal.aborted) return;

      try {
        if (JSON.parse(localStorage.getItem(storageKey))?.key === requestKey) localStorage.removeItem(storageKey);
      } catch { /* A committed order still succeeds if browser storage was changed. */ }
      completeCheckout(purchased);

      navigate(
        `/orders/success/${response.data.orderId}`,
        {
          state: {
            order: response.data,
          },
          replace: true,
        }
      );
    } catch (err) {
      if (controller.signal.aborted) return;

      const backendMessage =
        err.response?.data?.detail ||
        err.response?.data?.message ||
        err.response?.data?.error;

      if (err.response?.status === 401) {
        clearSession();

        navigate("/login", {
          state: {
            from: "/checkout",
          },
        });

        return;
      }

      if (err.response?.status === 409) {
        try {
          await refreshCartProducts({ signal: controller.signal });
          if (!controller.signal.aborted) setError(`${backendMessage || "Thông tin sản phẩm đã thay đổi."} Giỏ hàng đã được cập nhật; hãy kiểm tra rồi xác nhận lại.`);
        } catch {
          if (!controller.signal.aborted) setError(`${backendMessage || "Thông tin sản phẩm đã thay đổi."} Chưa thể cập nhật giỏ hàng, vui lòng thử lại.`);
        }
        return;
      }

      setError(
        backendMessage ||
          "Không thể tạo đơn hàng. Vui lòng thử lại."
      );
    } finally {
      if (submitRequest.current === controller) {
        submitRequest.current = null;
        if (!controller.signal.aborted) setIsSubmitting(false);
      }
    }
  };

  if (cartItems.length === 0) {
    return (
      <main className="container">
        <h1>Thanh toán</h1>

        <div className="empty-cart">
          <p>Giỏ hàng đang trống.</p>

          <Link
            className="continue-shopping"
            to="/products"
          >
            Quay lại mua hàng
          </Link>
        </div>
      </main>
    );
  }

  return (
    <main className="container">
      <Link
        className="back-link"
        to="/cart"
      >
        ← Quay lại giỏ hàng
      </Link>

      <h1>Thông tin đặt hàng</h1>

      {!isAuthenticated && (
        <p className="checkout-login-notice">
          Bạn cần đăng nhập trước khi xác nhận
          đặt hàng.
        </p>
      )}

      <div className="checkout-layout">
        <form
          className="checkout-form"
          onSubmit={handleSubmit}
        >
          <h2>Thông tin người nhận</h2>

          {isAuthenticated && (
            <p className="checkout-prefill-note">
              Thông tin được điền từ tài khoản. Bạn có thể chỉnh sửa cho đơn hàng này.
            </p>
          )}

          <div className="form-group">
            <label htmlFor="customerName">
              Họ và tên
            </label>

            <input
              id="customerName"
              name="customerName"
              type="text"
              value={formData.customerName}
              onChange={handleChange}
              placeholder="Nhập họ và tên"
              autoComplete="name"
              required
            />
          </div>

          <div className="form-group">
            <label htmlFor="phone">
              Số điện thoại
            </label>

            <input
              id="phone"
              name="phone"
              type="tel"
              value={formData.phone}
              onChange={handleChange}
              placeholder="Nhập số điện thoại"
              autoComplete="tel"
              required
            />
          </div>

          <div className="form-group">
            <label htmlFor="shippingAddress">
              Địa chỉ nhận hàng
            </label>

            <textarea
              id="shippingAddress"
              name="shippingAddress"
              value={formData.shippingAddress}
              onChange={handleChange}
              placeholder="Nhập địa chỉ nhận hàng"
              rows="4"
              autoComplete="street-address"
              required
            />
          </div>

          {error && (
            <p className="error-message" role="alert">
              {error}
            </p>
          )}
          {error && <p className="management-note"><Link className="text-button" to="/cart">Kiểm tra giỏ hàng</Link> · <Link className="text-button" to="/orders">Xem lịch sử đơn hàng</Link></p>}

          <button
            type="submit"
            className="place-order-button"
            disabled={isSubmitting}
          >
            {isSubmitting
              ? "Đang xử lý đơn hàng..."
              : "Xác nhận đặt hàng"}
          </button>
        </form>

        <aside className="checkout-summary">
          <h2>Đơn hàng của bạn</h2>

          <div className="checkout-items">
            {cartItems.map((item) => (
              <div
                className="checkout-item"
                key={item.productId}
              >
                <div>
                  <strong>
                    {item.productName}
                  </strong>

                  <p>
                    Số lượng: {item.quantity}
                  </p>

                  <p>
                    Đơn giá:{" "}
                    {formatPrice(item.price)} VNĐ
                  </p>
                </div>

                <span>
                  {formatPrice(
                    Number(item.price) *
                      item.quantity
                  )}{" "}
                  VNĐ
                </span>
              </div>
            ))}
          </div>

          <div className="summary-row">
            <span>Tạm tính</span>

            <span>
              {formatPrice(totalAmount)} VNĐ
            </span>
          </div>

          <div className="summary-row">
            <span>Phí vận chuyển</span>

            <span>0 VNĐ</span>
          </div>

          <div className="summary-row">
            <span>Thanh toán</span>

            <span>Khi nhận hàng (COD)</span>
          </div>

          <div className="summary-total">
            <span>Tổng cộng</span>

            <span>
              {formatPrice(totalAmount)} VNĐ
            </span>
          </div>

          
        </aside>
      </div>
    </main>
  );
}

export default CheckoutPage;
