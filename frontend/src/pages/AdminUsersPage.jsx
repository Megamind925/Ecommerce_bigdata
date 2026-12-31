import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import api, { apiErrorMessage } from "../api/api";
import Icon from "../components/Icon";
import PageState from "../components/PageState";
import { orderDate } from "../lib/orders";

const roles = { CUSTOMER: "Khách hàng", ADMIN: "Quản trị viên" };

export default function AdminUsersPage() {
  const [params, setParams] = useSearchParams();
  const query = params.get("q") || "";
  const role = params.get("role") || "";
  const active = params.get("active") || "";
  const page = Math.max(0, Number.parseInt(params.get("page"), 10) || 0);
  const [search, setSearch] = useState(query);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [actionError, setActionError] = useState("");
  const [changingId, setChangingId] = useState(null);
  const [attempt, setAttempt] = useState(0);
  const changeRequest = useRef(null);
  useEffect(() => setSearch(query), [query]);
  useEffect(() => () => changeRequest.current?.abort(), []);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true); setError("");
    api.get("/admin/users", { params: { q: query, role, active: active || undefined, page, size: 10 }, signal: controller.signal })
      .then(({ data }) => { if (!controller.signal.aborted) setData(data); })
      .catch(err => { if (!controller.signal.aborted) setError(err.response?.data?.detail || "Không thể tải danh sách người dùng."); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [query, role, active, page, attempt]);
  function applyParams(next) {
    if (next.toString() === window.location.search.slice(1)) return;
    setLoading(true);
    setParams(next);
  }
  function filter(key, value) {
    const next = new URLSearchParams(window.location.search); next.delete("page");
    if (value) next.set(key, value); else next.delete(key);
    applyParams(next);
  }
  function changePage(nextPage) {
    const next = new URLSearchParams(window.location.search);
    if (nextPage) next.set("page", String(nextPage)); else next.delete("page");
    applyParams(next);
  }
  async function changeActive(user) {
    if (changeRequest.current) return;
    if (user.active && !window.confirm(`Khóa tài khoản ${user.email}? Người dùng sẽ bị đăng xuất ngay.`)) return;
    const controller = new AbortController();
    changeRequest.current = controller; setChangingId(user.userId); setActionError("");
    try {
      const { data: updated } = await api.patch(`/admin/users/${user.userId}/active`, { active: !user.active }, { signal: controller.signal });
      if (controller.signal.aborted) return;
      setData(current => ({ ...current, content: current.content.map(item => item.userId === updated.userId ? updated : item) }));
    } catch (err) {
      if (!controller.signal.aborted) setActionError(apiErrorMessage(err, "Chưa thể cập nhật tài khoản. Vui lòng thử lại."));
    } finally {
      if (changeRequest.current === controller) { changeRequest.current = null; if (!controller.signal.aborted) setChangingId(null); }
    }
  }
  const filtered = query || role || active;
  return <main className="container admin-page orders-page">
    <div className="admin-page-heading"><div><span className="eyebrow">QUẢN LÝ CỬA HÀNG</span><h1>Quản lý người dùng</h1><p>Xem tài khoản và khóa những tài khoản vi phạm.</p></div><button type="button" className="button button-secondary" disabled={loading} onClick={() => setAttempt(value => value + 1)}><Icon name="refresh" size={17} />Làm mới</button></div>
    <form className="orders-filters product-editor-card" onSubmit={event => { event.preventDefault(); filter("q", search.trim()); }}>
      <div className="admin-filter-field"><label htmlFor="user-search">Tìm người dùng</label><div className="admin-filter-query"><Icon name="search" size={18} /><input id="user-search" type="search" value={search} maxLength={100} placeholder="Tên, email hoặc số điện thoại..." onChange={event => setSearch(event.target.value)} /></div></div>
      <div className="admin-filter-field"><label htmlFor="user-role-filter">Vai trò</label><select id="user-role-filter" value={role} onChange={event => filter("role", event.target.value)}><option value="">Tất cả vai trò</option>{Object.entries(roles).map(([value,label]) => <option key={value} value={value}>{label}</option>)}</select></div>
      <div className="admin-filter-field"><label htmlFor="user-active-filter">Trạng thái</label><select id="user-active-filter" value={active} onChange={event => filter("active", event.target.value)}><option value="">Tất cả trạng thái</option><option value="true">Đang hoạt động</option><option value="false">Đã khóa</option></select></div>
      <button className="button button-primary" type="submit">Tìm kiếm</button>
      {filtered && <button type="button" className="text-button" onClick={() => setParams({})}>Xóa bộ lọc</button>}
    </form>
    {actionError && <p className="profile-error-summary" role="alert">{actionError}</p>}
    {loading ? <p className="product-editor-state" role="status">Đang tải người dùng...</p> : error ? <PageState title="Chưa thể tải người dùng" description={error} icon="refresh" action={() => setAttempt(value => value + 1)} /> : data?.content?.length ? <>
      <p className="management-note" role="status">{data.totalElements} người dùng · Trang {data.page + 1}/{Math.max(1, data.totalPages)}</p>
      <div className="management-table-wrap" role="region" aria-label="Danh sách người dùng, có thể cuộn ngang" tabIndex={0}><table className="data-table orders-table"><thead><tr><th scope="col">Người dùng</th><th scope="col">Số điện thoại</th><th scope="col">Vai trò</th><th scope="col">Trạng thái</th><th scope="col">Ngày tạo</th><th scope="col">Thao tác</th></tr></thead><tbody>
        {data.content.map(user => <tr key={user.userId}><td><strong>{user.fullName}</strong><small className="management-note">{user.email}</small></td><td>{user.phone || "Chưa cập nhật"}</td><td>{roles[user.role] || user.role}</td><td><span className={`order-status status-${user.active ? "confirmed" : "cancelled"}`}>{user.active ? "Đang hoạt động" : "Đã khóa"}</span></td><td>{orderDate(user.createdAt)}</td><td>{(user.role !== "ADMIN" || !user.active) && <button type="button" className="button button-secondary" disabled={changingId !== null} onClick={() => changeActive(user)}>{changingId === user.userId ? "Đang lưu..." : user.active ? "Khóa" : "Mở khóa"}</button>}</td></tr>)}
      </tbody></table></div>
      <div className="orders-pagination"><button type="button" className="button button-secondary" disabled={page <= 0} onClick={() => changePage(page - 1)}>Trang trước</button><span>Trang {page + 1}</span><button type="button" className="button button-secondary" disabled={page + 1 >= data.totalPages} onClick={() => changePage(page + 1)}>Trang sau</button></div>
    </> : <PageState title={filtered ? "Không có người dùng phù hợp" : "Chưa có người dùng"} description={filtered ? "Thử thay đổi hoặc xóa bộ lọc." : "Tài khoản mới sẽ xuất hiện tại đây."}>{filtered && <button className="button button-secondary" onClick={() => setParams({})} type="button">Xem tất cả người dùng</button>}</PageState>}
  </main>;
}
