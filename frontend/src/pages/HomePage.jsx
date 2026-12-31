import { useDeferredValue, useEffect, useRef, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import api from "../api/api";
import { useAuth } from "../auth/AuthContext.jsx";
import Icon from "../components/Icon";
import ProductCard from "../components/ProductCard";
import ProductImage from "../components/ProductImage";
import RecommendedSection from "../components/RecommendedSection";
import PageState from "../components/PageState";
import { useCart } from "../context/CartContext.jsx";
import { formatNumber, normalizeText } from "../lib/commerce";
import { excludeParam, personalRecommendations } from "../lib/recommendations";
import { useCatalog } from "../context/CatalogContext";

export default function HomePage({ catalogOnly = false }) {
  const catalog = useCatalog();
  const { isAuthenticated, isLoading: authLoading, user } = useAuth();
  const { cartItems } = useCart();
  const categories = [{ id: "all", name: "Tất cả", icon: "grid" }, ...catalog.categories];
  const [products, setProducts] = useState([]);
  const [featured, setFeatured] = useState([]);
  const [recommendations, setRecommendations] = useState([]);
  const [recommendationsUserId, setRecommendationsUserId] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [params, setParams] = useSearchParams();
  const featuredRef = useRef(null);
  const query = params.get("q") || "";
  const deferredQuery = useDeferredValue(query);
  const category = params.get("category") || "all";
  const brand = params.get("brand") || "all";
  const sort = params.get("sort") || "default";
  const inStockOnly = params.get("stock") === "1";
  const CatalogHeading = catalogOnly ? "h1" : "h2";
  const userId = user?.userId;

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError("");
    Promise.all([
      api.get("/products", { signal: controller.signal }),
      api
        .get("/products/featured", { signal: controller.signal })
        .catch(() => ({ data: [] })),
    ])
      .then(([all, popular]) => {
        if (controller.signal.aborted) return;
        setProducts(Array.isArray(all.data) ? all.data : []);
        setFeatured(
          Array.isArray(popular.data) ? popular.data.slice(0, 5) : [],
        );
      })
      .catch(() => {
        if (!controller.signal.aborted)
          setError(
            "Chưa thể tải sản phẩm. Vui lòng kiểm tra kết nối và thử lại.",
          );
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [attempt]);

  // Trang chủ của người đã có hành vi hiện gợi ý ALS; lỗi hay chưa có gợi ý thì hiện lưới sản phẩm như khách.
  useEffect(() => {
    if (catalogOnly || !isAuthenticated) {
      setRecommendations([]);
      setRecommendationsUserId(null);
      return undefined;
    }
    const controller = new AbortController();
    const exclude = excludeParam(cartItems);
    api
      .get("/recommendations/me", {
        params: { limit: 8, exclude: exclude || undefined },
        signal: controller.signal,
      })
      .then((response) => {
        if (!controller.signal.aborted)
          setRecommendations(
            Array.isArray(response.data?.items) ? response.data.items : [],
          );
      })
      .catch(() => {
        if (!controller.signal.aborted) setRecommendations([]);
      })
      .finally(() => {
        if (!controller.signal.aborted) setRecommendationsUserId(userId);
      });
    return () => controller.abort();
    // Chỉ gọi lại khi đổi người dùng; thay đổi giỏ hàng được lọc ngay trên client.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [catalogOnly, isAuthenticated, userId]);

  function filter(key, value) {
    setParams(
      (previous) => {
        const next = new URLSearchParams(previous);
        if (value && value !== "all" && value !== "default")
          next.set(key, value);
        else next.delete(key);
        return next;
      },
      { replace: true },
    );
  }

  const brands = [
    ...new Set(products.map((p) => p.brand).filter(Boolean)),
  ].sort();
  const filtered = products
    .filter(
      (p) =>
        (category === "all" || String(p.categoryId) === category) &&
        (brand === "all" || p.brand === brand) &&
        (!inStockOnly || Number(p.stockQuantity) > 0) &&
        normalizeText(`${p.productName} ${p.brand} ${p.description}`).includes(
          normalizeText(deferredQuery),
        ),
    )
    .sort((a, b) =>
      sort === "price-asc"
        ? Number(a.price) - Number(b.price)
        : sort === "price-desc"
          ? Number(b.price) - Number(a.price)
          : sort === "name"
            ? a.productName.localeCompare(b.productName, "vi")
            : Number(a.productId) - Number(b.productId),
    );
  const activeFilters =
    query || category !== "all" || brand !== "all" || inStockOnly;
  const personalItems = personalRecommendations(recommendations, cartItems);
  // Chưa biết có gợi ý hay không thì chưa hiện lưới, tránh lưới hiện lên rồi biến mất.
  const recommendationsPending =
    !catalogOnly &&
    (authLoading || (isAuthenticated && recommendationsUserId !== userId));
  const showCatalog =
    catalogOnly || (!recommendationsPending && personalItems.length === 0);

  function scrollFeatured(direction) {
    featuredRef.current?.scrollBy({
      left: direction * featuredRef.current.clientWidth * 0.8,
      behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches
        ? "instant"
        : "smooth",
    });
  }

  return (
    <main className="container home-page">
      {!catalogOnly && (
        <>
          <section className="home-hero" aria-labelledby="hero-title">
            <div className="hero-copy">
              <span className="hero-eyebrow">
                <span /> MỘT CHÚT CÔNG NGHỆ, NHIỀU HƠN CẢM HỨNG
              </span>
              <h1 id="hero-title">
                Nâng tầm trải nghiệm.
                <br />
                <span>Thêm chất mỗi ngày.</span>
              </h1>
              <p>
                Từ công việc đến giải trí, tìm thiết bị phù hợp để làm điều bạn
                yêu thích theo cách tuyệt vời hơn.
              </p>
              {showCatalog ? (
                <a href="#catalog" className="button button-lime">
                  Khám phá ngay <Icon name="arrow" size={19} />
                </a>
              ) : (
                <Link to="/products" className="button button-lime">
                  Khám phá ngay <Icon name="arrow" size={19} />
                </Link>
              )}
              <div className="hero-footnote">
                <Icon name="grid" size={17} />
                <span>Điện thoại, laptop & thiết bị gia đình</span>
              </div>
            </div>
            <div className="hero-visual">
              <div className="hero-visual-top">
                <span>WORK. PLAY. CREATE.</span>
                <span className="hero-edition">THE EVERYDAY EDIT</span>
              </div>
              <div className="hero-orbit" />
              <ProductImage
                src="/images/products/asus-vivobook-15.jpg"
                alt="Laptop ASUS Vivobook với màn hình đa sắc"
                eager
              />
              <div className="hero-product-label">
                <span>
                  <small>KHÔNG GIAN LÀM VIỆC MỚI</small>
                  <strong>Cảm hứng trong từng chi tiết.</strong>
                </span>
                <Link
                  to="/products?category=2"
                  className="hero-visual-link"
                  aria-label="Khám phá laptop"
                >
                  <Icon name="arrow" size={23} />
                </Link>
              </div>
            </div>
          </section>
          <div className="store-benefits">
            <span>
              <Icon name="search" />
              Tìm kiếm theo nhu cầu
            </span>
            <span>
              <Icon name="box" />
              Thông tin sản phẩm rõ ràng
            </span>
            <span>
              <Icon name="bag" />
              Đặt hàng trong vài bước
            </span>
          </div>
        </>
      )}

      {!catalogOnly && !loading && !error && featured.length > 0 && (
        <section className="featured-section" aria-labelledby="featured-title">
          <div className="section-heading">
            <div>
              <span className="eyebrow">CẢM HỨNG MUA SẮM</span>
              <h2 id="featured-title">Đang được quan tâm.</h2>
              <p>Những lựa chọn nổi bật từ hoạt động mua sắm tại cửa hàng.</p>
            </div>
            <div className="featured-controls">
              <button
                type="button"
                className="icon-button"
                onClick={() => scrollFeatured(-1)}
                aria-label="Xem sản phẩm nổi bật trước"
              >
                <Icon name="back" />
              </button>
              <button
                type="button"
                className="icon-button"
                onClick={() => scrollFeatured(1)}
                aria-label="Xem sản phẩm nổi bật tiếp theo"
              >
                <Icon name="arrow" />
              </button>
            </div>
          </div>
          <div className="featured-products" ref={featuredRef}>
            {featured.map((product, i) => (
              <ProductCard
                key={product.productId}
                product={product}
                rank={i + 1}
              />
            ))}
          </div>
        </section>
      )}

      {!catalogOnly &&
        isAuthenticated &&
        (recommendationsPending || personalItems.length > 0) && (
          <RecommendedSection
            items={personalItems}
            loading={recommendationsPending}
          />
        )}

      {showCatalog && (
        <section
          id="catalog"
          className="catalog-section"
          aria-labelledby="catalog-title"
        >
          <div className="section-heading">
            <div>
              <span className="eyebrow">LỰA CHỌN DÀNH CHO BẠN</span>
              <CatalogHeading id="catalog-title">
                {catalogOnly
                  ? "Tìm thứ bạn cần."
                  : "Khám phá thế giới công nghệ."}
              </CatalogHeading>
            </div>
            <span className="section-caption">
              Thiết bị nhỏ. Trải nghiệm lớn.
            </span>
          </div>
          <div
            className="category-list"
            role="group"
            aria-label="Danh mục sản phẩm"
          >
            {categories.map((item) => (
              <button
                key={item.id}
                type="button"
                className={`category-chip${category === item.id ? " selected" : ""}`}
                aria-pressed={category === item.id}
                onClick={() => filter("category", item.id)}
              >
                <Icon name={item.icon} size={21} />
                <span>{item.name}</span>
                <span className="category-count">
                  {item.id === "all"
                    ? products.length
                    : products.filter((p) => String(p.categoryId) === item.id)
                        .length}
                </span>
              </button>
            ))}
          </div>
          <div className="catalog-toolbar">
            <div className="catalog-query">
              <Icon name="search" size={18} />
              <label htmlFor="catalog-search" className="sr-only">
                Tìm trong danh sách sản phẩm
              </label>
              <input
                id="catalog-search"
                type="search"
                placeholder="Tên sản phẩm, thương hiệu..."
                value={query}
                onChange={(e) => filter("q", e.target.value)}
                maxLength={150}
              />
            </div>
            <label className="filter-select">
              <span className="sr-only">Thương hiệu</span>
              <select
                value={brand}
                onChange={(e) => filter("brand", e.target.value)}
              >
                <option value="all">Mọi thương hiệu</option>
                {brands.map((item) => (
                  <option key={item}>{item}</option>
                ))}
              </select>
            </label>
            <label className="filter-select">
              <Icon name="filter" size={18} />
              <span className="sr-only">Sắp xếp sản phẩm</span>
              <select
                value={sort}
                onChange={(e) => filter("sort", e.target.value)}
              >
                <option value="default">Sắp xếp: Mặc định</option>
                <option value="price-asc">Giá: Thấp đến cao</option>
                <option value="price-desc">Giá: Cao đến thấp</option>
                <option value="name">Tên: A đến Z</option>
              </select>
            </label>
          </div>
          <div className="catalog-results">
            <p role="status" aria-live="polite">
              {loading ? (
                "Đang tải sản phẩm..."
              ) : (
                <>
                  <strong>{formatNumber(filtered.length)}</strong> sản phẩm
                  {query ? ` cho “${query}”` : " đang chờ bạn khám phá"}
                </>
              )}
            </p>
            <div className="result-actions">
              {activeFilters && (
                <button
                  type="button"
                  className="text-button"
                  onClick={() => setParams({})}
                >
                  Xóa bộ lọc <Icon name="close" size={14} />
                </button>
              )}
              <label className="stock-filter">
                <input
                  type="checkbox"
                  checked={inStockOnly}
                  onChange={(e) => filter("stock", e.target.checked ? "1" : "")}
                />{" "}
                Chỉ còn hàng
              </label>
            </div>
          </div>
          {loading ? (
            <div
              className="product-grid"
              aria-label="Đang tải sản phẩm"
              aria-busy="true"
            >
              {Array.from({ length: 8 }, (_, i) => (
                <div className="product-skeleton" key={i}>
                  <div />
                  <span />
                  <span />
                  <span />
                </div>
              ))}
            </div>
          ) : error ? (
            <PageState
              icon="refresh"
              title="Kết nối đang gián đoạn"
              description={error}
              action={() => setAttempt((a) => a + 1)}
            />
          ) : filtered.length ? (
            <div
              className="product-grid"
              style={{ opacity: query !== deferredQuery ? 0.6 : 1 }}
            >
              {filtered.map((product) => (
                <ProductCard key={product.productId} product={product} />
              ))}
            </div>
          ) : (
            <PageState
              icon="search"
              title={
                products.length
                  ? "Chưa tìm thấy sản phẩm phù hợp"
                  : "Sản phẩm sẽ sớm có mặt"
              }
              description={
                products.length
                  ? "Thử từ khóa ngắn hơn hoặc bỏ bớt bộ lọc để khám phá thêm lựa chọn."
                  : "Hãy quay lại sau để khám phá những thiết bị mới."
              }
            >
              {products.length > 0 && (
                <button
                  type="button"
                  className="button button-primary"
                  onClick={() => setParams({})}
                >
                  Xem tất cả sản phẩm <Icon name="arrow" />
                </button>
              )}
            </PageState>
          )}
        </section>
      )}

      {!catalogOnly && (
        <section className="discovery-banner">
          <div>
            <span className="eyebrow">KHÔNG GIAN SỐNG, THÊM TIỆN NGHI</span>
            <h2>
              Chăm chút ngôi nhà.
              <br />
              Tận hưởng từng khoảnh khắc.
            </h2>
            <Link to="/products?category=5" className="button button-primary">
              Khám phá tủ lạnh <Icon name="arrow" />
            </Link>
          </div>
          <div className="discovery-art" aria-hidden="true">
            <Icon name="fridge" size={110} />
            <Icon name="washer" size={90} />
            <span>HOME, SWEET HOME.</span>
          </div>
        </section>
      )}
    </main>
  );
}
