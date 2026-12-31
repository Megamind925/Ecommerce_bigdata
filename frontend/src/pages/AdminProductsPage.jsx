import {
  useEffect,
  useRef,
  useState,
} from "react";

import {
  Link,
  useLocation,
  useSearchParams,
} from "react-router-dom";

import api from "../api/api";
import Icon from "../components/Icon";
import PageState from "../components/PageState";
import ProductImage from "../components/ProductImage";
import { formatNumber, normalizeText } from "../lib/commerce";
import { useCatalog } from "../context/CatalogContext";

function AdminProductsPage() {
  const { categories } = useCatalog();
  const location = useLocation();
  const [params, setParams] = useSearchParams();
  const query = params.get("q") || "";
  const category = params.get("category") || "";
  const brand = params.has("brand") ? params.get("brand") : null;
  const stock = params.get("stock") || "";
  const sort = params.get("sort") || "default";
  const returnTo = `${location.pathname}${location.search}`;
  const [products, setProducts] = useState([]);
  const [isLoading, setIsLoading] =
    useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState(location.state?.message || "");
  const [loadFailed, setLoadFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [deletingId, setDeletingId] = useState(null);
  const deleteRequest = useRef(null);

  const formatPrice = (price) => {
    return Number(price).toLocaleString("vi-VN");
  };

  function filter(key, value) {
    setParams(previous => {
      const next = new URLSearchParams(previous);
      if (value === null || (value === "" && key !== "brand")) next.delete(key);
      else next.set(key, value);
      return next;
    }, { replace: true });
  }

  function clearFilters() {
    setParams({}, { replace: true });
  }

  const brands = [...new Set(products.map(product => (product.brand || "").trim()).filter(Boolean))]
    .sort((a, b) => a.localeCompare(b, "vi"));
  const categoryOptions = categories.filter(item => item.id !== "all");
  const extraCategoryIds = [...new Set(products.filter(product => product.categoryId != null)
    .map(product => String(product.categoryId)))]
    .filter(id => !categoryOptions.some(item => item.id === id))
    .sort((a, b) => a.localeCompare(b, "vi", { numeric: true }));
  const searchWords = normalizeText(query).trim().split(/\s+/).filter(Boolean);
  const filteredProducts = products.filter(product => {
    const productCategory = product.categoryId == null ? "none" : String(product.categoryId);
    const productBrand = (product.brand || "").trim();
    const searchable = normalizeText(`${product.productId} ${product.productName} ${productBrand}`);
    const quantity = Number(product.stockQuantity ?? 0);
    return (!category || productCategory === category)
      && (brand === null || productBrand === brand)
      && (!stock || (stock === "in" ? quantity > 0 : stock === "out" ? quantity <= 0 : true))
      && searchWords.every(word => searchable.includes(word));
  }).sort((a, b) => {
    let comparison = 0;
    if (sort === "name") comparison = a.productName.localeCompare(b.productName, "vi");
    if (sort === "price-asc") comparison = Number(a.price) - Number(b.price);
    if (sort === "price-desc") comparison = Number(b.price) - Number(a.price);
    if (sort === "stock-asc") comparison = Number(a.stockQuantity ?? 0) - Number(b.stockQuantity ?? 0);
    if (sort === "stock-desc") comparison = Number(b.stockQuantity ?? 0) - Number(a.stockQuantity ?? 0);
    return comparison || Number(a.productId) - Number(b.productId);
  });
  const hasFilters = Boolean(query || category || brand !== null || stock || sort !== "default");

  useEffect(() => {
    const controller = new AbortController();
    setIsLoading(true);
    setLoadFailed(false);
    setError("");
    api.get("/products", { signal: controller.signal })
      .then(({ data }) => {
        if (!controller.signal.aborted) setProducts(Array.isArray(data) ? data : []);
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          setLoadFailed(true);
          setError("Không thể tải danh sách sản phẩm.");
        }
      })
      .finally(() => { if (!controller.signal.aborted) setIsLoading(false); });
    return () => controller.abort();
  }, [attempt]);

  useEffect(() => () => deleteRequest.current?.abort(), []);

  const handleDelete = async (product) => {
    if (deleteRequest.current) return;
    const isConfirmed = window.confirm(
      `Xóa sản phẩm "${product.productName}"? Sản phẩm sẽ ngừng bán; dữ liệu đơn hàng cũ vẫn được giữ.`
    );

    if (!isConfirmed) {
      return;
    }

    const controller = new AbortController();
    deleteRequest.current = controller;
    setDeletingId(product.productId);
    try {
      setError("");
      setMessage("");

      await api.delete(
        `/products/${product.productId}`,
        { signal: controller.signal }
      );
      if (controller.signal.aborted) return;

      setProducts((currentProducts) =>
        currentProducts.filter(
          (item) =>
            item.productId !== product.productId
        )
      );

      setMessage(
        `Đã xóa sản phẩm "${product.productName}".`
      );
    } catch (err) {
      if (controller.signal.aborted) return;

      const backendMessage =
        err.response?.data?.detail ||
        err.response?.data?.message;

      setError(
        backendMessage ||
          "Không thể xóa sản phẩm."
      );
    } finally {
      if (deleteRequest.current === controller) {
        deleteRequest.current = null;
        if (!controller.signal.aborted) setDeletingId(null);
      }
    }
  };

  if (isLoading) {
    return (
      <main className="container">
        <p role="status">Đang tải danh sách sản phẩm...</p>
      </main>
    );
  }

  return (
    <main className="container admin-page admin-products-page">
      <div className="admin-page-heading">
        <div>
          <span className="eyebrow">DANH MỤC HÀNG</span>
          <h1>Quản lý sản phẩm</h1>

          <p>
            Tổng số sản phẩm đang hoạt động:{" "}
            {products.length}
          </p>
        </div>

        <Link
          className="button button-primary admin-add-button"
          to="/admin/products/new"
          state={{ returnTo }}
        >
          Thêm sản phẩm <Icon name="arrow" size={18} />
        </Link>
      </div>

      {message && (
        <p className="success-message" role="status">
          {message}
        </p>
      )}

      {error && !loadFailed && (
        <p className="error-message" role="alert">
          {error}
        </p>
      )}

      {!loadFailed && (
        <section className="admin-product-filters" aria-label="Tìm kiếm và lọc sản phẩm">
          <div className="admin-filter-fields">
            <div className="admin-filter-field admin-filter-query-field">
              <label htmlFor="admin-product-search">Tìm sản phẩm</label>
              <div className="admin-filter-query">
                <Icon name="search" size={18} />
                <input id="admin-product-search" type="search" value={query} maxLength={150}
                  placeholder="Tên, mã sản phẩm hoặc hãng..."
                  onChange={event => filter("q", event.target.value)} />
              </div>
            </div>
            <div className="admin-filter-field">
              <label htmlFor="admin-category-filter">Danh mục</label>
              <select id="admin-category-filter" value={category} onChange={event => filter("category", event.target.value)}>
                <option value="">Tất cả danh mục</option>
                {categoryOptions.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
                {extraCategoryIds.map(id => <option key={id} value={id}>Danh mục #{id}</option>)}
                <option value="none">Chưa phân loại</option>
                {category && category !== "none" && !categoryOptions.some(item => item.id === category) && !extraCategoryIds.includes(category)
                  && <option value={category}>Danh mục #{category}</option>}
              </select>
            </div>
            <div className="admin-filter-field">
              <label htmlFor="admin-brand-filter">Hãng</label>
              <select id="admin-brand-filter" value={brand === null ? "all" : `brand:${brand}`}
                onChange={event => filter("brand", event.target.value === "all" ? null : event.target.value.slice(6))}>
                <option value="all">Tất cả hãng</option>
                {brands.map(item => <option key={item} value={`brand:${item}`}>{item}</option>)}
                <option value="brand:">Chưa cập nhật</option>
                {brand && !brands.includes(brand) && <option value={`brand:${brand}`}>{brand}</option>}
              </select>
            </div>
            <div className="admin-filter-field">
              <label htmlFor="admin-stock-filter">Tồn kho</label>
              <select id="admin-stock-filter" value={stock} onChange={event => filter("stock", event.target.value)}>
                <option value="">Tất cả</option>
                <option value="in">Còn hàng</option>
                <option value="out">Hết hàng</option>
              </select>
            </div>
            <div className="admin-filter-field">
              <label htmlFor="admin-product-sort">Sắp xếp</label>
              <select id="admin-product-sort" value={sort}
                onChange={event => filter("sort", event.target.value === "default" ? null : event.target.value)}>
                <option value="default">Mặc định</option>
                <option value="name">Tên A → Z</option>
                <option value="price-asc">Giá tăng dần</option>
                <option value="price-desc">Giá giảm dần</option>
                <option value="stock-asc">Tồn kho tăng</option>
                <option value="stock-desc">Tồn kho giảm</option>
              </select>
            </div>
          </div>
          <div className="admin-filter-footer">
            <p className="admin-filter-results" role="status" aria-live="polite" aria-atomic="true">
              Hiển thị <strong>{formatNumber(filteredProducts.length)}</strong> trên {formatNumber(products.length)} sản phẩm
            </p>
            <button type="button" className="text-button admin-clear-filters" disabled={!hasFilters} onClick={clearFilters}>
              Xóa bộ lọc <Icon name="close" size={15} />
            </button>
          </div>
        </section>
      )}

      {loadFailed ? (
        <PageState title="Chưa thể tải sản phẩm" description={error} icon="refresh" action={() => setAttempt(value => value + 1)} />
      ) : products.length === 0 ? (
        <div className="empty-cart">
          <p>Chưa có sản phẩm nào.</p>
        </div>
      ) : filteredProducts.length === 0 ? (
        <PageState icon="search" title="Không tìm thấy sản phẩm phù hợp"
          description="Thử từ khóa khác hoặc bỏ bớt bộ lọc để tìm sản phẩm bạn cần.">
          <button type="button" className="button button-primary" onClick={clearFilters}>Xem tất cả sản phẩm</button>
        </PageState>
      ) : (
        <div className="admin-table-wrapper" role="region" aria-label="Danh sách sản phẩm, có thể cuộn ngang" tabIndex={0}>
          <table className="admin-product-table">
            <thead>
              <tr>
                <th scope="col">ID</th>
                <th scope="col">Sản phẩm</th>
                <th scope="col">Thương hiệu</th>
                <th scope="col">Giá</th>
                <th scope="col">Tồn kho</th>
                <th scope="col">Trạng thái</th>
                <th scope="col">Thao tác</th>
              </tr>
            </thead>

            <tbody>
              {filteredProducts.map((product) => (
                <tr key={product.productId}>
                  <td>{product.productId}</td>

                  <td>
                    <div className="admin-product-info">
                      <div className="admin-product-image">
                        <ProductImage src={product.imageUrl} alt={product.productName} />
                      </div>

                      <div>
                        <strong>
                          {product.productName}
                        </strong>

                        <p>
                          Danh mục:{" "}
                          {categories.find(category => category.id === String(product.categoryId))?.name ?? product.categoryId ?? "Chưa phân loại"}
                        </p>
                      </div>
                    </div>
                  </td>

                  <td>
                    {product.brand ||
                      "Chưa cập nhật"}
                  </td>

                  <td>
                    {formatPrice(product.price)} VNĐ
                  </td>

                  <td>
                    {product.stockQuantity ?? 0}
                  </td>

                  <td>
                    <span className="status-active">
                      Đang hoạt động
                    </span>
                  </td>

                  <td>
                    <div className="admin-actions">
                      <Link
                        className="admin-edit-button"
                        to={`/admin/products/edit/${product.productId}`}
                        state={{ returnTo }}
                        aria-label={`Sửa ${product.productName}`}
                      >
                        Sửa
                      </Link>

                      <button
                        type="button"
                        className="admin-delete-button"
                        aria-label={`Xóa ${product.productName}`}
                        disabled={deletingId !== null}
                        aria-busy={deletingId === product.productId}
                        onClick={() =>
                          handleDelete(product)
                        }
                      >
                        {deletingId === product.productId ? "Đang xóa..." : "Xóa"}
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </main>
  );
}

export default AdminProductsPage;
