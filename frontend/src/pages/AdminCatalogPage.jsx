import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import api from "../api/api";
import Icon from "../components/Icon";
import PageState from "../components/PageState";
import { useCatalog } from "../context/CatalogContext";
import { normalizeText } from "../lib/commerce";

const empty = { name: "", icon: "grid", active: true };
const icons = { grid: "Danh mục", phone: "Điện thoại", laptop: "Laptop", tv: "Tivi", washer: "Máy giặt", fridge: "Tủ lạnh", box: "Sản phẩm" };
export default function AdminCatalogPage() {
  const [params, setParams] = useSearchParams();
  const resource = params.get("tab") === "brands" ? "brands" : "categories";
  const label = resource === "brands" ? "hãng" : "danh mục";
  const { refresh } = useCatalog();
  const [entries, setEntries] = useState([]);
  const [draft, setDraft] = useState(empty);
  const [query, setQuery] = useState("");
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [attempt, setAttempt] = useState(0);
  const mutation = useRef(null);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true); setError(""); setMessage(""); setDraft(empty); setQuery("");
    api.get(`/${resource}?all=true`, { signal: controller.signal })
      .then(({ data }) => { if (!controller.signal.aborted) setEntries(data); })
      .catch(() => { if (!controller.signal.aborted) setError("Không thể tải dữ liệu. Vui lòng thử lại."); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [resource, attempt]);
  useEffect(() => () => mutation.current?.abort(), []);
  async function save(event) {
    event.preventDefault();
    if (mutation.current) return;
    if (!draft.name.trim()) { setError("Vui lòng nhập tên."); document.getElementById("catalog-entry-name")?.focus(); return; }
    const controller = new AbortController(); mutation.current = controller;
    setSaving(true); setError(""); setMessage("");
    try {
      const body = { ...draft, name: draft.name.trim(), expectedVersion: draft.version ?? null };
      const response = draft.id ? await api.put(`/${resource}/${draft.id}`, body, { signal: controller.signal })
        : await api.post(`/${resource}`, body, { signal: controller.signal });
      if (controller.signal.aborted) return;
      setEntries(current => draft.id ? current.map(item => item.id === draft.id ? response.data : item) : [...current, response.data]);
      setDraft(empty); setMessage(`Đã lưu ${label}.`); await refresh();
    } catch (err) {
      if (!controller.signal.aborted) setError(err.response?.data?.detail || "Không thể lưu. Thông tin đã nhập vẫn được giữ lại.");
    } finally { if (!controller.signal.aborted) setSaving(false); mutation.current = null; }
  }
  async function archive(entry) {
    if (mutation.current || !window.confirm(`Ngừng sử dụng ${label} “${entry.name}”?`)) return;
    const controller = new AbortController(); mutation.current = controller;
    setSaving(true); setError(""); setMessage("");
    try {
      const { data } = await api.delete(`/${resource}/${entry.id}`, { signal: controller.signal });
      if (controller.signal.aborted) return;
      setEntries(current => current.map(item => item.id === entry.id ? data : item));
      if (draft.id === entry.id) setDraft(empty);
      setMessage(`Đã ngừng sử dụng ${label}.`); await refresh();
    } catch (err) { if (!controller.signal.aborted) setError(err.response?.data?.detail || "Không thể ngừng sử dụng mục này."); }
    finally { if (!controller.signal.aborted) setSaving(false); mutation.current = null; }
  }
  const filtered = entries.filter(item => normalizeText(`${item.id} ${item.name}`).includes(normalizeText(query).trim()));
  return <main className="container admin-page catalog-admin-page">
    <div className="admin-page-heading"><div><span className="eyebrow">DỮ LIỆU CỬA HÀNG</span><h1>Danh mục & hãng</h1><p>Tổ chức sản phẩm và đồng bộ lựa chọn trên cửa hàng.</p></div></div>
    <div className="catalog-admin-tabs" role="group" aria-label="Chọn dữ liệu quản lý">
      {[["categories","Danh mục"],["brands","Hãng"]].map(([value,text]) => <button type="button" key={value} className={`button ${resource === value ? "button-primary" : "button-secondary"}`} aria-pressed={resource === value} disabled={saving} onClick={() => setParams({ tab: value })}>{text}</button>)}
    </div>
    {error && <p className="error-message" role="alert">{error} <button type="button" className="text-button" disabled={saving} onClick={() => {
      if (!draft.name || window.confirm("Tải lại sẽ thay thế bản đang nhập. Tiếp tục?")) setAttempt(value => value + 1);
    }}>Tải lại danh sách</button></p>}
    {message && <p className="success-message" role="status">{message}</p>}
    {loading ? <p role="status">Đang tải...</p> : <div className="catalog-admin-layout">
      <section className="catalog-admin-list" aria-label={`Danh sách ${label}`}>
        <label htmlFor="catalog-entry-search">Tìm {label}</label>
        <input id="catalog-entry-search" className="management-input" type="search" value={query} onChange={event => setQuery(event.target.value)} placeholder={`Tên hoặc mã ${label}...`} />
        {!entries.length && error ? <PageState title="Chưa tải được dữ liệu" description="Hãy thử kết nối lại." icon="refresh" action={() => setAttempt(value => value + 1)} /> : <>
          <p className="management-note">{filtered.length} {label}</p>
          <div className="management-table-wrap" tabIndex={0} role="region" aria-label={`Bảng ${label}, có thể cuộn ngang`}><table className="data-table"><thead><tr><th scope="col">Tên</th><th scope="col">Trạng thái</th><th scope="col">Thao tác</th></tr></thead><tbody>
            {filtered.map(entry => <tr key={entry.id}><td><strong>{entry.name}</strong><small className="management-note">#{entry.id}</small></td><td><span className={`order-status ${entry.active ? "status-confirmed" : "status-cancelled"}`}>{entry.active ? "Đang sử dụng" : "Ngừng sử dụng"}</span></td><td><div className="admin-actions"><button type="button" className="admin-edit-button" disabled={saving} onClick={() => { setDraft(entry); setError(""); setMessage(""); }}>Sửa</button><button type="button" className="admin-delete-button" disabled={saving || !entry.active} onClick={() => archive(entry)}>Ngừng dùng</button></div></td></tr>)}
          </tbody></table></div>
          {!filtered.length && <p className="management-note">Không có {label} phù hợp.</p>}
        </>}
      </section>
      <form className="product-editor-card catalog-entry-form" onSubmit={save} aria-busy={saving}>
        <h2>{draft.id ? `Sửa ${label}` : `Thêm ${label}`}</h2>
        <fieldset disabled={saving}>
          <div className="form-group"><label htmlFor="catalog-entry-name">Tên {label} *</label><input id="catalog-entry-name" value={draft.name} maxLength={120} required onChange={event => setDraft(current => ({ ...current, name: event.target.value }))} /></div>
          {resource === "categories" && <div className="form-group"><label htmlFor="catalog-entry-icon">Biểu tượng</label><select className="management-input" id="catalog-entry-icon" value={draft.icon || "grid"} onChange={event => setDraft(current => ({ ...current, icon: event.target.value }))}>{Object.entries(icons).map(([value,text]) => <option key={value} value={value}>{text}</option>)}</select></div>}
          <label className="management-checkbox"><input type="checkbox" checked={draft.active} onChange={event => setDraft(current => ({ ...current, active: event.target.checked }))} /> Đang sử dụng</label>
          <p className="management-note">Mục đang có sản phẩm sử dụng cần được chuyển hết sản phẩm trước khi ngừng dùng.</p>
          <div className="product-editor-actions">{draft.id && <button type="button" className="button button-secondary" onClick={() => setDraft(empty)}>Hủy sửa</button>}<button type="submit" className="button button-primary">{saving ? "Đang lưu..." : "Lưu"}<Icon name="arrow" size={16} /></button></div>
        </fieldset>
      </form>
    </div>}
  </main>;
}
