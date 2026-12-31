import { useEffect, useState } from "react";
import { Link, useLocation, useSearchParams } from "react-router-dom";
import api from "../api/api";
import Icon from "../components/Icon";
import PageState from "../components/PageState";
import { formatPrice } from "../lib/commerce";
import { orderDate, orderStatuses } from "../lib/orders";

export default function OrdersPage({ admin = false }) {
  const [params, setParams] = useSearchParams();
  const location = useLocation();
  const status = params.get("status") || "";
  const query = params.get("q") || "";
  const page = Math.max(0, Number.parseInt(params.get("page"), 10) || 0);
  const [search, setSearch] = useState(query);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  useEffect(() => setSearch(query), [query]);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true); setError("");
    api.get(admin ? "/admin/orders" : "/orders", { params: { status, q: query, page, size: 10 }, signal: controller.signal })
      .then(({ data }) => { if (!controller.signal.aborted) setData(data); })
      .catch(err => { if (!controller.signal.aborted) setError(err.response?.data?.detail || "Không thể tải danh sách đơn hàng."); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [admin, status, query, page, attempt]);
  function applyParams(next) {
    if (next.toString() === window.location.search.slice(1)) return;
    setLoading(true);
    setParams(next);
  }
  function filter(key, value) {
    // Read the current URL so successive filters preserve a navigation still rendering.
    const next = new URLSearchParams(window.location.search); next.delete("page");
    if (value) next.set(key, value); else next.delete(key);
    applyParams(next);
  }
  function changePage(nextPage) {
    const next = new URLSearchParams(window.location.search);
    if (nextPage) next.set("page", String(nextPage)); else next.delete("page");
    applyParams(next);
  }
  const returnTo = location.pathname + location.search;
  return <main className={`container admin-page orders-page${admin ? " admin-orders-page" : ""}`}>
    <div className="admin-page-heading"><div><span className="eyebrow">{admin ? "QUẢN LÝ CỬA HÀNG" : "TÀI KHOẢN CỦA BẠN"}</span><h1>{admin ? "Quản lý đơn hàng" : "Đơn hàng của tôi"}</h1><p>{admin ? "Xác nhận, giao hàng và xử lý các đơn đặt tại cửa hàng." : "Theo dõi các lần mua và trạng thái giao hàng."}</p></div><button type="button" className="button button-secondary" disabled={loading} onClick={() => setAttempt(value => value + 1)}><Icon name="refresh" size={17} />Làm mới</button></div>
    <form className="orders-filters product-editor-card" onSubmit={event => { event.preventDefault(); filter("q", search.trim()); }}>
      <div className="admin-filter-field"><label htmlFor="order-search">Tìm đơn hàng</label><div className="admin-filter-query"><Icon name="search" size={18} /><input id="order-search" type="search" value={search} maxLength={100} placeholder="Mã đơn, tên hoặc số điện thoại..." onChange={event => setSearch(event.target.value)} /></div></div>
      <div className="admin-filter-field"><label htmlFor="order-status-filter">Trạng thái</label><select id="order-status-filter" value={status} onChange={event => filter("status", event.target.value)}><option value="">Tất cả trạng thái</option>{Object.entries(orderStatuses).map(([value,label]) => <option key={value} value={value}>{label}</option>)}</select></div>
      <button className="button button-primary" type="submit">Tìm kiếm</button>
      {(query || status) && <button type="button" className="text-button" onClick={() => setParams({})}>Xóa bộ lọc</button>}
    </form>
    {loading ? <p className="product-editor-state" role="status">Đang tải đơn hàng...</p> : error ? <PageState title="Chưa thể tải đơn hàng" description={error} icon="refresh" action={() => setAttempt(value => value + 1)} /> : data?.content?.length ? <>
      <p className="management-note" role="status">{data.totalElements} đơn hàng · Trang {data.page + 1}/{Math.max(1, data.totalPages)}</p>
      <div className="management-table-wrap" role="region" aria-label="Danh sách đơn hàng, có thể cuộn ngang" tabIndex={0}><table className="data-table orders-table"><thead><tr><th scope="col">Đơn hàng</th>{admin && <th scope="col">Khách hàng</th>}<th scope="col">Tổng tiền</th><th scope="col">Trạng thái</th><th scope="col">Thao tác</th></tr></thead><tbody>
        {data.content.map(order => <tr key={order.orderId}><td><strong>#{order.orderId}</strong><small className="management-note">{orderDate(order.createdAt)}</small></td>{admin && <td>{order.customerName}<small className="management-note">{order.phone}</small></td>}<td>{formatPrice(order.totalAmount)}</td><td><span className={`order-status status-${order.orderStatus.toLowerCase()}`}>{orderStatuses[order.orderStatus] || order.orderStatus}</span></td><td><Link className="button button-secondary order-detail-link" to={`${admin ? "/admin" : ""}/orders/${order.orderId}`} state={{ returnTo }}>Chi tiết<Icon name="arrow" size={16} /></Link></td></tr>)}
      </tbody></table></div>
      <div className="orders-pagination"><button type="button" className="button button-secondary" disabled={page <= 0} onClick={() => changePage(page - 1)}>Trang trước</button><span>Trang {page + 1}</span><button type="button" className="button button-secondary" disabled={page + 1 >= data.totalPages} onClick={() => changePage(page + 1)}>Trang sau</button></div>
    </> : <PageState title={query || status ? "Không có đơn phù hợp" : "Chưa có đơn hàng"} description={query || status ? "Thử thay đổi hoặc xóa bộ lọc." : "Đơn hàng mới sẽ xuất hiện tại đây."}>{query || status ? <button className="button button-secondary" onClick={() => setParams({})} type="button">Xem tất cả đơn hàng</button> : !admin && <Link to="/products" className="button button-primary">Khám phá sản phẩm</Link>}</PageState>}
  </main>;
}
