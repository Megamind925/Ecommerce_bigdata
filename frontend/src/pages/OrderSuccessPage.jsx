import {
  Link,
  useLocation,
  useParams,
} from "react-router-dom";

function OrderSuccessPage() {
  const { orderId } = useParams();
  const location = useLocation();

  const order = location.state?.order;

  const formatPrice = (price) => {
    return Number(price).toLocaleString("vi-VN");
  };

  return (
    <main className="container">
      <section className="order-success">
        <div className="success-icon">
          ✓
        </div>

        <h1>Đặt hàng thành công</h1>

        <p>
          Cảm ơn bạn đã đặt hàng tại
          ElectroStore.
        </p>

        <div className="success-information">
          <p>
            <strong>Mã đơn hàng:</strong>{" "}
            #{orderId}
          </p>

          {order && (
            <>
              <p>
                <strong>Trạng thái:</strong>{" "}
                {order.orderStatus}
              </p>

              <p>
                <strong>Tổng tiền:</strong>{" "}
                {formatPrice(
                  order.totalAmount
                )}{" "}
                VNĐ
              </p>
            </>
          )}
        </div>

        <Link
          className="continue-shopping"
          to="/products"
        >
          Tiếp tục mua hàng
        </Link>
        <div className="order-status-actions"><Link className="button button-primary" to={`/orders/${orderId}`}>Xem chi tiết đơn hàng</Link><Link className="button button-secondary" to="/orders">Lịch sử đơn hàng</Link></div>
      </section>
    </main>
  );
}

export default OrderSuccessPage;
