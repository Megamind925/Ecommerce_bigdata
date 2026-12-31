import { useEffect, useRef, useState } from "react";
import { Link, useLocation, useParams } from "react-router-dom";
import api, { apiErrorMessage } from "../api/api";
import Icon from "../components/Icon";
import PageState from "../components/PageState";
import ProductImage from "../components/ProductImage";
import { formatPrice } from "../lib/commerce";
import { orderDate, orderStatuses } from "../lib/orders";

const nextStatuses = { PENDING: ["CONFIRMED","Xác nhận đơn"], CONFIRMED: ["SHIPPING","Bắt đầu giao hàng"], SHIPPING: ["DELIVERED","Hoàn tất giao hàng"] };
const paymentMethods = { COD: "Thanh toán khi nhận hàng (COD)" };
export default function OrderDetailPage({ admin = false }) {
  const { id } = useParams();
  const location = useLocation();
  const fallback = admin ? "/admin/orders" : "/orders";
  const candidate = location.state?.returnTo;
  const returnTo = typeof candidate === "string" && (admin ? /^\/admin\/orders(?:\?[^#]*)?$/ : /^\/orders(?:\?[^#]*)?$/).test(candidate) ? candidate : fallback;
  const [order, setOrder] = useState(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [attempt, setAttempt] = useState(0);
  const mutation = useRef(null);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true); setSaving(false); setMessage(""); setOrder(null); setError("");
    api.get(`/orders/${id}`, { signal: controller.signal })
      .then(({ data }) => { if (!controller.signal.aborted) setOrder(data); })
      .catch(err => { if (!controller.signal.aborted) setError(err.response?.data?.detail || "Không thể tải đơn hàng."); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => { controller.abort(); mutation.current?.abort(); mutation.current = null; };
  }, [id, attempt]);
  async function change(status) {
    if (!order || mutation.current) return;
    if (status === "CANCELLED" && !window.confirm(`Hủy đơn #${order.orderId}? Số lượng sản phẩm sẽ được hoàn lại vào kho.`)) return;
    const controller = new AbortController(); mutation.current = controller;
    setSaving(true); setError(""); setMessage("");
    try {
      const { data } = await api.patch(`/orders/${id}/status`, { status, expectedStatus: order.orderStatus }, { signal: controller.signal });
      if (!controller.signal.aborted) { setOrder(data); setMessage(status === "CANCELLED" ? "Đã hủy đơn và hoàn kho." : "Đã cập nhật trạng thái đơn hàng."); }
    } catch (err) { if (!controller.signal.aborted) setError(apiErrorMessage(err, "Không thể cập nhật đơn. Vui lòng tải lại để kiểm tra trạng thái.")); }
    finally { if (mutation.current === controller) { mutation.current = null; if (!controller.signal.aborted) setSaving(false); } }
  }
  const canCancel = order && (order.orderStatus === "PENDING" || admin && order.orderStatus === "CONFIRMED");
  const next = admin && order ? nextStatuses[order.orderStatus] : null;
  return <main className="container admin-page order-detail-page">
    <div className="admin-page-heading"><div><span className="eyebrow">THÔNG TIN ĐẶT HÀNG</span><h1>Đơn hàng #{id}</h1>{order && <p>Đặt lúc {orderDate(order.createdAt)}</p>}</div><Link className="button button-secondary" to={returnTo}><Icon name="back" size={17} />Danh sách đơn hàng</Link></div>
    {loading ? <p role="status">Đang tải đơn hàng...</p> : !order ? <PageState icon="refresh" title="Chưa thể mở đơn hàng" description={error} action={() => setAttempt(value => value + 1)} /> : <>
      {error && <div className="error-message" role="alert">{error} <button type="button" className="text-button" disabled={saving} onClick={() => setAttempt(value => value + 1)}>Tải lại đơn</button></div>}
      {message && <p className="success-message" role="status">{message}</p>}
      <section className="product-editor-card order-status-card" aria-label="Trạng thái đơn hàng">
        <span className={`order-status status-${order.orderStatus.toLowerCase()}`}>{orderStatuses[order.orderStatus] || order.orderStatus}</span>
        {order.orderStatus !== "CANCELLED" && <ol className="order-progress">{["PENDING","CONFIRMED","SHIPPING","DELIVERED"].map((status,index,array) => <li key={status} className={index <= array.indexOf(order.orderStatus) ? "complete" : ""} aria-current={status === order.orderStatus ? "step" : undefined}><span>{index + 1}</span>{orderStatuses[status]}</li>)}</ol>}
        <div className="order-status-actions" aria-busy={saving}>{next && <button type="button" className="button button-primary" disabled={saving} onClick={() => change(next[0])}>{saving ? "Đang xử lý..." : next[1]}</button>}{canCancel && <button type="button" className="button button-danger" disabled={saving} onClick={() => change("CANCELLED")}>Hủy đơn hàng</button>}</div>
        {!admin && order.orderStatus === "PENDING" && <p className="management-note">Bạn có thể hủy đơn trước khi cửa hàng xác nhận.</p>}
      </section>
      <div className="order-detail-layout"><section className="product-editor-card"><h2>Sản phẩm đã đặt</h2><div className="order-items">{order.items.map((item,index) => <article className="order-item" key={`${item.productId}-${index}`}><div className="order-item-image"><ProductImage src={item.imageUrl} alt={item.productName} /></div><div><h3>{item.productName}</h3><p>#{item.productId} · {item.quantity} × {formatPrice(item.unitPrice)}</p></div><strong>{formatPrice(item.subtotal)}</strong></article>)}</div><div className="order-total"><span>Tổng tiền</span><strong>{formatPrice(order.totalAmount)}</strong></div></section><aside className="product-editor-card order-recipient"><h2>Thông tin nhận hàng</h2><dl><dt>Người nhận</dt><dd>{order.customerName}</dd><dt>Số điện thoại</dt><dd>{order.phone}</dd><dt>Địa chỉ</dt><dd>{order.shippingAddress}</dd><dt>Thanh toán</dt><dd>{paymentMethods[order.paymentMethod] || order.paymentMethod}</dd></dl></aside></div>
    </>}
  </main>;
}
