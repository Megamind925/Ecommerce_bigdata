import { Link } from "react-router-dom";
import Icon from "./Icon";
import ProductImage from "./ProductImage";
import { formatPrice } from "../lib/commerce";

export default function ProductCard({ product, rank }) {
  const inStock = Number(product.stockQuantity) > 0;
  return (
    <article className="product-card">
      <Link
        className="product-image"
        to={`/products/${product.productId}`}
        tabIndex={-1}
        aria-hidden="true"
      >
        {rank && <span className="product-rank">Được quan tâm #{rank}</span>}
        <ProductImage src={product.imageUrl} alt="" />
      </Link>
      <div className="product-content">
        <p className="product-brand">{product.brand || "ElectroStore"}</p>
        <h3>
          <Link to={`/products/${product.productId}`}>
            {product.productName}
          </Link>
        </h3>
        <p className="product-description">
          {product.description || "Khám phá thông tin chi tiết sản phẩm."}
        </p>
        <p className="product-price">{formatPrice(product.price)}</p>
        <div className="product-card-bottom">
          <span className={`stock-label ${inStock ? "" : "sold-out"}`}>
            <span className="status-dot" />
            {inStock ? "Còn hàng" : "Hết hàng"}
          </span>
          <Link
            className="product-open"
            to={`/products/${product.productId}`}
            aria-label={`Xem ${product.productName}`}
          >
            <Icon name="arrow" size={19} />
          </Link>
        </div>
      </div>
    </article>
  );
}
