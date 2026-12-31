import { Link } from "react-router-dom";
import Icon from "./Icon";
import ProductCard from "./ProductCard";

// "Gợi ý cho bạn" từ ALS, thay lưới tất cả sản phẩm ở trang chủ của người dùng đã có hành vi.
export default function RecommendedSection({ items, loading }) {
  return (
    <section className="recommended-section" aria-labelledby="recommended-title" aria-busy={loading}>
      <div className="section-heading">
        <div>
          <span className="eyebrow">DÀNH RIÊNG CHO BẠN</span>
          <h2 id="recommended-title">Gợi ý cho bạn.</h2>
          <p>Dựa trên những sản phẩm bạn đã xem và mua.</p>
        </div>
        <Link to="/products" className="button button-secondary">
          Xem tất cả sản phẩm <Icon name="arrow" size={18} />
        </Link>
      </div>
      <div className="product-grid">
        {loading
          ? Array.from({ length: 4 }, (_, i) => (
              <div key={i} className="product-card recommended-skeleton" aria-hidden="true" />
            ))
          : items.map((product) => (
              <ProductCard key={product.productId} product={product} />
            ))}
      </div>
    </section>
  );
}
