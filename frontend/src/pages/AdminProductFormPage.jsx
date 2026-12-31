import { useEffect, useRef, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import api, { apiErrorMessage } from "../api/api";
import Icon from "../components/Icon";
import PageState from "../components/PageState";
import ProductImage from "../components/ProductImage";
import PriceInput from "../components/PriceInput";
import { formatPrice } from "../lib/commerce";
import { useCatalog } from "../context/CatalogContext";

const emptyForm = {
  productName: "", categoryId: "", brand: "", price: "",
  stockQuantity: "0", description: "", imageUrl: "", brandId: "",
};
const labels = {
  productName: "Tên sản phẩm", categoryId: "Danh mục", brand: "Thương hiệu",
  price: "Giá bán", stockQuantity: "Tồn kho", description: "Mô tả", imageUrl: "Đường dẫn ảnh",
  brandId: "Hãng",
};
const IMAGE_TYPES = ["image/jpeg", "image/png", "image/webp"];
const MAX_IMAGE_BYTES = 2 * 1024 * 1024;
const validImageUrl = (value) => /^(https?:\/\/[^\s]+|\/(?!\/)[^\s]*)$/i.test(value);

function validate(form) {
  const errors = {};
  if (!form.productName.trim()) errors.productName = "Vui lòng nhập tên sản phẩm.";
  if (form.productName.length > 255) errors.productName = "Tên sản phẩm tối đa 255 ký tự.";
  if (form.brand.length > 255) errors.brand = "Thương hiệu tối đa 255 ký tự.";
  if (!/^\d{1,36}(\.\d{1,2})?$/.test(form.price) || Number(form.price) <= 0)
    errors.price = "Giá phải lớn hơn 0 và có tối đa 2 chữ số thập phân.";
  const stock = Number(form.stockQuantity);
  if (!/^\d+$/.test(form.stockQuantity) || !Number.isSafeInteger(stock) || stock > 2147483647)
    errors.stockQuantity = "Tồn kho phải là số nguyên từ 0 đến 2147483647.";
  if (form.description.length > 16000) errors.description = "Mô tả tối đa 16000 ký tự.";
  if (form.imageUrl.trim() && !validImageUrl(form.imageUrl.trim()))
    errors.imageUrl = "Nhập URL http, https hoặc đường dẫn bắt đầu bằng /.";
  if (form.imageUrl.length > 255) errors.imageUrl = "Đường dẫn ảnh tối đa 255 ký tự.";
  return errors;
}

function Field({ name, error, hint, required, children }) {
  return (
    <div className="form-group">
      <label htmlFor={`product-${name}`}>
        {labels[name]}{required && <span aria-hidden="true"> *</span>}
      </label>
      {children}
      {hint && <p className="product-field-hint" id={`product-${name}-hint`}>{hint}</p>}
      {error && <p className="product-field-error" id={`product-${name}-error`}>{error}</p>}
    </div>
  );
}

function ProductForm({ id, returnTo }) {
  const catalog = useCatalog();
  const { categories, brands } = catalog;
  const editing = Boolean(id);
  const navigate = useNavigate();
  const [form, setForm] = useState(emptyForm);
  const [originalStock, setOriginalStock] = useState(null);
  const [loading, setLoading] = useState(editing);
  const [loadError, setLoadError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [errors, setErrors] = useState({});
  const [error, setError] = useState("");
  const [conflict, setConflict] = useState(false);
  const [saving, setSaving] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState("");
  const saveRequest = useRef(null);
  const uploadRequest = useRef(null);
  const errorSummary = useRef(null);

  useEffect(() => {
    if (!editing) return;
    const controller = new AbortController();
    setLoading(true);
    setLoadError("");
    api.get(`/products/${id}`, { signal: controller.signal, headers: { "Cache-Control": "no-cache" } })
      .then(({ data }) => {
        if (controller.signal.aborted) return;
        setForm({
          ...Object.fromEntries(Object.keys(emptyForm).map(name => [name, String(data[name] ?? "")])),
          stockQuantity: String(data.stockQuantity ?? 0),
        });
        setOriginalStock(data.stockQuantity ?? 0);
        setErrors({});
        setError("");
        setConflict(false);
      })
      .catch(err => {
        if (!controller.signal.aborted)
          setLoadError(err.response?.status === 404
            ? "Sản phẩm không tồn tại hoặc đã ngừng bán."
            : "Không thể tải thông tin sản phẩm. Vui lòng thử lại.");
      })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [id, editing, attempt]);

  useEffect(() => () => { saveRequest.current?.abort(); uploadRequest.current?.abort(); }, []);

  async function uploadImage(event) {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file || uploadRequest.current) return;
    if (!IMAGE_TYPES.includes(file.type)) { setUploadError("Chỉ nhận ảnh JPG, PNG hoặc WEBP."); return; }
    if (file.size > MAX_IMAGE_BYTES) { setUploadError("Ảnh tối đa 2 MB."); return; }
    const controller = new AbortController();
    uploadRequest.current = controller;
    setUploading(true);
    setUploadError("");
    const body = new FormData();
    body.append("file", file);
    try {
      const { data } = await api.post("/admin/uploads/product-image", body, {
        signal: controller.signal, timeout: 30000, headers: { "Content-Type": "multipart/form-data" },
      });
      if (controller.signal.aborted) return;
      setForm(current => ({ ...current, imageUrl: data.url }));
      setErrors(current => { const { imageUrl: _removed, ...rest } = current; return rest; });
    } catch (err) {
      if (!controller.signal.aborted)
        setUploadError(apiErrorMessage(err, err.response?.status === 401
          ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
          : "Không thể tải ảnh lên. Vui lòng thử lại."));
    } finally {
      if (uploadRequest.current === controller) {
        uploadRequest.current = null;
        if (!controller.signal.aborted) setUploading(false);
      }
    }
  }

  function inputProps(name, hint = false) {
    return {
      id: `product-${name}`, name, value: form[name],
      onChange: event => setForm(current => ({ ...current, [name]: event.target.value })),
      "aria-invalid": Boolean(errors[name]),
      "aria-describedby": [hint && `product-${name}-hint`, errors[name] && `product-${name}-error`].filter(Boolean).join(" ") || undefined,
    };
  }

  function focusErrors() {
    requestAnimationFrame(() => errorSummary.current?.focus());
  }

  async function submit(event) {
    event.preventDefault();
    if (saveRequest.current || uploadRequest.current || catalog.loading || catalog.error) return;
    const fieldErrors = validate(form);
    setErrors(fieldErrors);
    setError("");
    if (Object.keys(fieldErrors).length) {
      setError("Vui lòng kiểm tra các trường được đánh dấu.");
      focusErrors();
      return;
    }
    const controller = new AbortController();
    saveRequest.current = controller;
    setSaving(true);
    const body = {
      ...form, productName: form.productName.trim(),
      categoryId: form.categoryId ? Number(form.categoryId) : null,
      brandId: form.brandId ? Number(form.brandId) : null,
      brand: form.brandId ? brands.find(item => String(item.id) === form.brandId)?.name || form.brand : "",
      stockQuantity: Number(form.stockQuantity), imageUrl: form.imageUrl.trim(),
      ...(editing ? { expectedStockQuantity: originalStock } : {}),
    };
    try {
      if (editing) await api.put(`/products/${id}`, body, { signal: controller.signal });
      else await api.post("/products", body, { signal: controller.signal });
      if (!controller.signal.aborted) navigate(returnTo, {
        replace: true, state: { message: editing ? "Đã cập nhật sản phẩm." : "Đã thêm sản phẩm mới." },
      });
    } catch (err) {
      if (controller.signal.aborted) return;
      setErrors(err.response?.data?.fieldErrors || {});
      setConflict(err.response?.status === 409 && editing);
      setError(err.response?.data?.detail || err.response?.data?.message ||
        (err.response?.status === 401 ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại." :
          err.response?.status === 403 ? "Bạn không có quyền quản lý sản phẩm." :
            "Không thể lưu sản phẩm. Dữ liệu đã nhập được giữ lại để bạn thử lại."));
      focusErrors();
    } finally {
      if (saveRequest.current === controller) {
        saveRequest.current = null;
        if (!controller.signal.aborted) setSaving(false);
      }
    }
  }

  const image = form.imageUrl.trim();
  const knownCategory = categories.some(category => category.id === form.categoryId);
  const selectedBrand = brands.find(item => String(item.id) === form.brandId);
  return (
    <main className="container admin-page product-editor-page">
      <div className="admin-page-heading">
        <div>
          <span className="eyebrow">QUẢN LÝ DANH MỤC HÀNG</span>
          <h1>{editing ? "Chỉnh sửa sản phẩm" : "Thêm sản phẩm mới"}</h1>
          <p>{editing ? "Cập nhật thông tin và số lượng đang có tại cửa hàng." : "Điền thông tin để đưa sản phẩm lên cửa hàng."}</p>
        </div>
        <button type="button" className="button button-secondary" disabled={saving} onClick={() => navigate(returnTo)}>
          <Icon name="back" size={18} /> Danh sách sản phẩm
        </button>
      </div>
      {loading ? <p className="product-editor-state" role="status">Đang tải thông tin sản phẩm...</p> : loadError ? (
        <PageState title="Chưa thể mở sản phẩm" description={loadError} icon="refresh" action={() => setAttempt(value => value + 1)}>
          <Link className="text-button" to={returnTo}>Về danh sách sản phẩm</Link>
        </PageState>
      ) : (
        <form className="product-editor" onSubmit={submit} noValidate aria-busy={saving}>
          <div className="product-editor-main">
            {catalog.error && <div className="error-message" role="alert">{catalog.error} <button type="button" className="text-button" onClick={catalog.refresh}>Thử lại</button></div>}
            {error && (
              <div className="error-message product-error-summary" role="alert" tabIndex={-1} ref={errorSummary}>
                <p>{error}</p>
                {Object.keys(errors).length > 0 && <ul>{Object.entries(errors).map(([name, text]) => (
                  <li key={name}><a href={`#product-${name}`}>{text}</a></li>
                ))}</ul>}
                {conflict && <button type="button" className="text-button" disabled={saving} onClick={() => {
                  if (window.confirm("Tải lại sẽ thay thế thông tin bạn đang nhập bằng dữ liệu mới nhất. Tiếp tục?"))
                    setAttempt(value => value + 1);
                }}>Tải lại sản phẩm</button>}
              </div>
            )}
            <section className="product-editor-card" aria-labelledby="product-info-title">
              <h2 id="product-info-title">Thông tin sản phẩm</h2>
              <p className="product-field-hint">Các trường có dấu * là bắt buộc.</p>
              <fieldset disabled={saving}>
                <Field name="productName" error={errors.productName} required>
                  <input {...inputProps("productName")} maxLength={255} required autoComplete="off" />
                </Field>
                <div className="product-form-grid">
                  <Field name="categoryId" error={errors.categoryId}>
                    <select {...inputProps("categoryId")}>
                      <option value="">Chưa phân loại</option>
                      {categories.filter(category => category.id !== "all").map(category => (
                        <option key={category.id} value={category.id}>{category.name}</option>
                      ))}
                      {form.categoryId && !knownCategory && <option value={form.categoryId}>Danh mục #{form.categoryId}</option>}
                    </select>
                  </Field>
                  <Field name="brandId" error={errors.brandId}>
                    <select {...inputProps("brandId")}>
                      <option value="">Chưa cập nhật</option>
                      {brands.map(item => <option key={item.id} value={String(item.id)}>{item.name}</option>)}
                      {form.brandId && !selectedBrand && <option value={form.brandId}>{form.brand || `Hãng #${form.brandId}`}</option>}
                    </select>
                  </Field>
                  <Field name="price" error={errors.price} required>
                    <PriceInput {...inputProps("price")} onValueChange={price => setForm(current => ({ ...current, price }))} required />
                  </Field>
                  <Field name="stockQuantity" error={errors.stockQuantity} required>
                    <input {...inputProps("stockQuantity")} type="number" inputMode="numeric" min="0" max="2147483647" step="1" required />
                  </Field>
                </div>
                <Field name="description" error={errors.description}>
                  <textarea {...inputProps("description")} rows={5} maxLength={16000} />
                </Field>
                <Field name="imageUrl" error={errors.imageUrl} hint="Chọn ảnh từ máy (JPG, PNG, WEBP, tối đa 2 MB) hoặc dán URL http, https, đường dẫn như /images/products/iphone-15.jpg.">
                  <input {...inputProps("imageUrl", true)} type="text" inputMode="url" maxLength={255} placeholder="https://... hoặc /images/products/..." />
                  <div className="product-image-upload">
                    <label className={`button button-white${uploading ? " is-disabled" : ""}`} aria-disabled={uploading}>
                      {uploading ? "Đang tải ảnh..." : "Chọn ảnh từ máy"}
                      <input type="file" accept={IMAGE_TYPES.join(",")} onChange={uploadImage} disabled={uploading} className="sr-only" />
                    </label>
                    <span role="status" className={uploadError ? "product-field-error" : "product-field-hint"}>{uploadError}</span>
                  </div>
                </Field>
              </fieldset>
            </section>
            <div className="product-editor-actions">
              <button type="button" className="button button-secondary" disabled={saving} onClick={() => navigate(returnTo)}>Hủy</button>
              <button type="submit" className="button button-primary" disabled={saving || uploading || catalog.loading || Boolean(catalog.error)}>
                {saving ? "Đang lưu..." : editing ? "Lưu thay đổi" : "Thêm sản phẩm"}<Icon name="arrow" size={18} />
              </button>
            </div>
          </div>
          <aside className="product-editor-card product-preview" aria-labelledby="product-preview-title">
            <span className="eyebrow">XEM TRƯỚC</span>
            <h2 id="product-preview-title">Trên cửa hàng</h2>
            <div className="product-preview-image"><ProductImage src={validImageUrl(image) ? image : ""} alt={form.productName || "Ảnh sản phẩm"} eager /></div>
            <p className="product-brand">{selectedBrand?.name || (form.brandId ? form.brand : "") || "ElectroStore"}</p>
            <h3>{form.productName.trim() || "Tên sản phẩm của bạn"}</h3>
            <p className="product-preview-description">{form.description.trim() || "Mô tả sẽ xuất hiện tại đây."}</p>
            <p className="product-price">{formatPrice(form.price)}</p>
            <span className="stock-label">{Number(form.stockQuantity) > 0 ? `Còn ${form.stockQuantity} sản phẩm` : "Hết hàng"}</span>
          </aside>
        </form>
      )}
    </main>
  );
}

export default function AdminProductFormPage() {
  const { id } = useParams();
  const location = useLocation();
  const candidate = location.state?.returnTo;
  const returnTo = typeof candidate === "string" && /^\/admin\/products(?:\?[^#]*)?$/.test(candidate)
    ? candidate : "/admin/products";
  return <ProductForm key={id || "new"} id={id} returnTo={returnTo} />;
}
