import { useEffect, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import api from "../api/api";
import { useAuth } from "../auth/AuthContext";
import Icon from "../components/Icon";

const labels = { fullName: "Họ và tên", phone: "Số điện thoại", address: "Địa chỉ" };
const contactFields = user => ({ fullName: user.fullName || "", phone: user.phone || "", address: user.address || "" });
const phonePattern = /^(?:\+?[0-9][0-9 ()\-.]{4,28}[0-9])?$/;

const passwordFields = [
  ["currentPassword", "Mật khẩu hiện tại", "current-password"],
  ["newPassword", "Mật khẩu mới", "new-password"],
  ["confirmPassword", "Nhập lại mật khẩu mới", "new-password"],
];
const emptyPasswords = { currentPassword: "", newPassword: "", confirmPassword: "" };

function PasswordCard() {
  const { clearSession } = useAuth();
  const navigate = useNavigate();
  const [form, setForm] = useState(emptyPasswords);
  const [saving, setSaving] = useState(false);
  const [errors, setErrors] = useState({});
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const request = useRef(null);
  useEffect(() => () => request.current?.abort(), []);

  async function submit(event) {
    event.preventDefault();
    if (request.current) return;
    setMessage(""); setError("");
    const invalid = {};
    if (!form.currentPassword) invalid.currentPassword = "Vui lòng nhập mật khẩu hiện tại.";
    if (form.newPassword.length < 6 || form.newPassword.length > 100) invalid.newPassword = "Mật khẩu mới cần từ 6 đến 100 ký tự.";
    else if (form.newPassword === form.currentPassword) invalid.newPassword = "Mật khẩu mới phải khác mật khẩu hiện tại.";
    if (form.confirmPassword !== form.newPassword) invalid.confirmPassword = "Mật khẩu nhập lại chưa khớp.";
    setErrors(invalid);
    if (Object.keys(invalid).length) return;
    const controller = new AbortController(); request.current = controller; setSaving(true);
    try {
      await api.post("/auth/change-password", { currentPassword: form.currentPassword, newPassword: form.newPassword }, { signal: controller.signal });
      if (controller.signal.aborted) return;
      setForm(emptyPasswords); setMessage("Đã đổi mật khẩu. Các thiết bị khác đã được đăng xuất.");
    } catch (err) {
      if (controller.signal.aborted) return;
      if (err.response?.status === 401 || err.response?.status === 403) {
        clearSession(); navigate("/login", { replace: true, state: { from: "/profile" } }); return;
      }
      const fieldErrors = err.response?.data?.fieldErrors;
      setErrors(fieldErrors || {});
      if (!fieldErrors) setError(err.response?.data?.detail || "Chưa thể đổi mật khẩu. Vui lòng thử lại.");
    } finally {
      if (request.current === controller) { request.current = null; if (!controller.signal.aborted) setSaving(false); }
    }
  }

  return <section className="profile-card" aria-labelledby="password-card-title">
    <div className="profile-card-heading"><div><h2 id="password-card-title">Đổi mật khẩu</h2><p>Sau khi đổi, các thiết bị khác sẽ phải đăng nhập lại.</p></div></div>
    <form className="profile-form" onSubmit={submit} noValidate aria-busy={saving}>
      {message && <p className="success-message" role="status"><Icon name="check" size={18} />{message}</p>}
      {error && <div className="profile-error-summary" role="alert"><p>{error}</p></div>}
      <fieldset disabled={saving}>
        <div className="profile-fields">
          {passwordFields.map(([name, label, autoComplete]) => <div className="form-group" key={name}>
            <label htmlFor={`password-${name}`}>{label} <span aria-hidden="true">*</span></label>
            <input id={`password-${name}`} name={name} type="password" autoComplete={autoComplete} maxLength={100} required value={form[name]}
              onChange={event => setForm(current => ({ ...current, [name]: event.target.value }))}
              aria-invalid={Boolean(errors[name])} aria-describedby={errors[name] ? `password-${name}-error` : undefined} />
            {errors[name] && <p className="profile-field-error" id={`password-${name}-error`}>{errors[name]}</p>}
          </div>)}
        </div>
        <div className="profile-form-actions"><button type="submit" className="button button-primary">{saving ? "Đang đổi..." : "Đổi mật khẩu"}{!saving && <Icon name="check" size={17} />}</button></div>
      </fieldset>
    </form>
  </section>;
}

function ProfileEditor({ user }) {
  const { updateProfile, clearSession } = useAuth();
  const navigate = useNavigate();
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState(() => contactFields(user));
  const [saving, setSaving] = useState(false);
  const [errors, setErrors] = useState({});
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const request = useRef(null);
  const summary = useRef(null);
  const editButton = useRef(null);
  const nameInput = useRef(null);
  useEffect(() => () => request.current?.abort(), []);
  useEffect(() => { if (editing) nameInput.current?.focus(); }, [editing]);

  function startEditing() {
    setDraft(contactFields(user)); setErrors({}); setError(""); setMessage(""); setEditing(true);
  }
  function stopEditing() {
    if (request.current) return;
    setEditing(false); setErrors({}); setError("");
    requestAnimationFrame(() => editButton.current?.focus());
  }
  function focusSummary() { requestAnimationFrame(() => summary.current?.focus()); }
  function field(name) {
    return { id: `profile-${name}`, name, value: draft[name],
      onChange: event => setDraft(current => ({ ...current, [name]: event.target.value })),
      "aria-invalid": Boolean(errors[name]),
      "aria-describedby": errors[name] ? `profile-${name}-error` : undefined };
  }
  async function save(event) {
    event.preventDefault();
    if (request.current) return;
    setMessage(""); setError("");
    const fields = Object.fromEntries(Object.entries(draft).map(([key,value]) => [key,value.trim()]));
    const invalid = {};
    if (!fields.fullName) invalid.fullName = "Vui lòng nhập họ và tên.";
    else if (fields.fullName.length > 255) invalid.fullName = "Họ tên tối đa 255 ký tự.";
    if (fields.phone.length > 30 || !phonePattern.test(fields.phone)) invalid.phone = "Nhập số điện thoại hợp lệ, từ 6 đến 30 ký tự.";
    if (fields.address.length > 255) invalid.address = "Địa chỉ tối đa 255 ký tự.";
    setErrors(invalid);
    if (Object.keys(invalid).length) { setError("Vui lòng kiểm tra thông tin đã nhập."); focusSummary(); return; }
    const controller = new AbortController(); request.current = controller; setSaving(true);
    try {
      await updateProfile(fields, { signal: controller.signal });
      if (controller.signal.aborted) return;
      setEditing(false); setMessage("Đã cập nhật thông tin cá nhân.");
      requestAnimationFrame(() => editButton.current?.focus());
    } catch (err) {
      if (controller.signal.aborted) return;
      if (err.response?.status === 401 || err.response?.status === 403) {
        clearSession(); navigate("/login", { replace: true, state: { from: "/profile" } }); return;
      }
      setErrors(err.response?.data?.fieldErrors || {});
      setError(err.response?.data?.detail || "Chưa thể lưu thông tin. Thông tin đã nhập được giữ lại, bạn có thể thử lại.");
      focusSummary();
    } finally {
      if (request.current === controller) { request.current = null; if (!controller.signal.aborted) setSaving(false); }
    }
  }
  const initials = user.fullName?.trim().split(/\s+/).slice(-2).map(part => part[0]).join("").toUpperCase() || "KH";

  return <main className="container profile-page">
    <div className="profile-heading"><span className="eyebrow">TÀI KHOẢN CỦA BẠN</span><h1>Thông tin cá nhân</h1><p>Cập nhật thông tin liên hệ để mua sắm thuận tiện hơn.</p></div>
    <div className="profile-layout">
      <aside className="profile-sidebar">
        <div className="profile-identity"><span className="profile-avatar" aria-hidden="true">{initials}</span><h2>{user.fullName}</h2><p>{user.email}</p><span className="profile-member">{user.role === "ADMIN" ? "Quản trị viên" : "Khách hàng"}</span></div>
        <nav className="profile-nav" aria-label="Tài khoản cá nhân"><Link to="/profile" aria-current="page"><Icon name="user" size={19} />Thông tin cá nhân<Icon name="chevron" size={16} /></Link><Link to="/orders"><Icon name="box" size={19} />Đơn hàng của tôi<Icon name="chevron" size={16} /></Link></nav>
      </aside>
      <div className="profile-content">
        {message && <p className="success-message" role="status"><Icon name="check" size={18} />{message}</p>}
        <section className="profile-card" aria-labelledby="profile-card-title">
          <div className="profile-card-heading"><div><h2 id="profile-card-title">{editing ? "Chỉnh sửa thông tin" : "Hồ sơ của bạn"}</h2><p>Thông tin liên hệ và địa chỉ nhận hàng mặc định.</p></div>{!editing && <button ref={editButton} type="button" className="button button-secondary" onClick={startEditing}><Icon name="edit" size={17} />Chỉnh sửa thông tin</button>}</div>
          {editing ? <form className="profile-form" onSubmit={save} noValidate aria-busy={saving}>
            {error && <div className="profile-error-summary" ref={summary} tabIndex={-1} role="alert"><p>{error}</p>{Object.keys(errors).length > 0 && <ul>{Object.entries(errors).filter(([name]) => labels[name]).map(([name,text]) => <li key={name}><a href={`#profile-${name}`} onClick={event => { event.preventDefault(); document.getElementById(`profile-${name}`)?.focus(); }}>{labels[name]}: {text}</a></li>)}</ul>}</div>}
            <fieldset disabled={saving}>
              <div className="profile-fields">
                <div className="form-group"><label htmlFor="profile-fullName">Họ và tên <span aria-hidden="true">*</span></label><input {...field("fullName")} ref={nameInput} autoComplete="name" maxLength={255} required />{errors.fullName && <p className="profile-field-error" id="profile-fullName-error">{errors.fullName}</p>}</div>
                <div className="form-group"><label htmlFor="profile-email">Email đăng nhập</label><input id="profile-email" type="email" value={user.email} readOnly autoComplete="email" /></div>
                <div className="form-group"><label htmlFor="profile-phone">Số điện thoại</label><input {...field("phone")} type="tel" autoComplete="tel" maxLength={30} placeholder="Thêm số điện thoại liên hệ" />{errors.phone && <p className="profile-field-error" id="profile-phone-error">{errors.phone}</p>}</div>
                <div className="form-group profile-address"><label htmlFor="profile-address">Địa chỉ</label><textarea {...field("address")} autoComplete="street-address" maxLength={255} rows={3} placeholder="Số nhà, tên đường, phường/xã, tỉnh/thành phố" />{errors.address && <p className="profile-field-error" id="profile-address-error">{errors.address}</p>}</div>
              </div>
              <div className="profile-form-actions"><button type="button" className="button button-secondary" onClick={stopEditing}>Huỷ</button><button type="submit" className="button button-primary">{saving ? "Đang lưu..." : "Lưu thay đổi"}{!saving && <Icon name="check" size={17} />}</button></div>
            </fieldset>
          </form> : <dl className="profile-details"><div><dt>Họ và tên</dt><dd>{user.fullName}</dd></div><div><dt>Email đăng nhập</dt><dd>{user.email}</dd></div><div><dt>Số điện thoại</dt><dd className={!user.phone ? "profile-unset" : undefined}>{user.phone || "Chưa cập nhật"}</dd></div><div className="profile-address"><dt>Địa chỉ</dt><dd className={!user.address ? "profile-unset" : undefined}>{user.address || "Chưa cập nhật"}</dd></div></dl>}
        </section>
        <PasswordCard />
        <div className="profile-note"><span className="profile-note-icon"><Icon name="bag" size={22} /></span><div><h3>Sẵn sàng cho lần mua tiếp theo</h3><p>Họ tên, số điện thoại và địa chỉ được tự điền khi đặt hàng. Bạn vẫn có thể sửa người nhận cho từng đơn.</p></div></div>
      </div>
    </div>
  </main>;
}

export default function ProfilePage() {
  const { user } = useAuth();
  return <ProfileEditor key={user.userId} user={user} />;
}
