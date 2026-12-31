import { Link } from "react-router-dom";
import { useCart } from "../context/CartContext.jsx";
import { sendBehaviorEvent } from "../lib/events";

function CartPage() {
  const {
    cartItems,
    updateQuantity,
    removeFromCart,
    clearCart,
    totalAmount,
  } = useCart();

  const formatPrice = (price) => {
    return Number(price).toLocaleString("vi-VN");
  };

  const removeItem = (item) => {
    removeFromCart(item.productId);
    void sendBehaviorEvent(item.productId, "REMOVE_FROM_CART", item.quantity);
  };

  const removeAllItems = () => {
    clearCart();
    cartItems.forEach((item) => {
      void sendBehaviorEvent(item.productId, "REMOVE_FROM_CART", item.quantity);
    });
  };

  if (cartItems.length === 0) {
    return (
      <main className="container">
        <h1>Giỏ hàng</h1>

        <div className="empty-cart">
          <p>Giỏ hàng của bạn đang trống.</p>

          <Link className="continue-shopping" to="/products">
            Tiếp tục mua hàng
          </Link>
        </div>
      </main>
    );
  }

  return (
    <main className="container">
      <div className="cart-heading">
        <div>
          <h1>Giỏ hàng</h1>
          <p>{cartItems.length} loại sản phẩm</p>
        </div>

        <button
          type="button"
          className="clear-cart-button"
          onClick={removeAllItems}
        >
          Xóa toàn bộ
        </button>
      </div>

      <div className="cart-layout">
        <section className="cart-list">
          {cartItems.map((item) => (
            <article
              className="cart-item"
              key={item.productId}
            >
              <div className="cart-item-image">
                {item.imageUrl ? (
                  <img
                    src={item.imageUrl}
                    alt={item.productName}
                  />
                ) : (
                  <span>Chưa có ảnh</span>
                )}
              </div>

              <div className="cart-item-info">
                <Link
                  to={`/products/${item.productId}`}
                  className="cart-product-name"
                >
                  {item.productName}
                </Link>

                <p>Thương hiệu: {item.brand}</p>

                <p className="cart-item-price">
                  {formatPrice(item.price)} VNĐ
                </p>

                <div className="cart-quantity-control">
                  <button
                    type="button"
                    onClick={() =>
                      updateQuantity(
                        item.productId,
                        item.quantity - 1
                      )
                    }
                    disabled={item.quantity <= 1}
                  >
                    −
                  </button>

                  <span>{item.quantity}</span>

                  <button
                    type="button"
                    onClick={() =>
                      updateQuantity(
                        item.productId,
                        item.quantity + 1
                      )
                    }
                    disabled={
                      item.quantity >= item.stockQuantity
                    }
                  >
                    +
                  </button>
                </div>

                <button
                  type="button"
                  className="remove-item-button"
                  onClick={() =>
                    removeItem(item)
                  }
                >
                  Xóa sản phẩm
                </button>
              </div>

              <div className="cart-item-total">
                {formatPrice(
                  Number(item.price) * item.quantity
                )}{" "}
                VNĐ
              </div>
            </article>
          ))}
        </section>

        <aside className="cart-summary">
          <h2>Thông tin đơn hàng</h2>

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

          <div className="summary-total">
            <span>Tổng cộng</span>
            <span>
              {formatPrice(totalAmount)} VNĐ
            </span>
          </div>

            <Link
                className="checkout-button"
                to="/checkout"
                >
                Tiến hành đặt hàng
            </Link>

          <Link
            className="continue-shopping"
            to="/products"
          >
            Tiếp tục mua hàng
          </Link>
        </aside>
      </div>
    </main>
  );
}

export default CartPage;