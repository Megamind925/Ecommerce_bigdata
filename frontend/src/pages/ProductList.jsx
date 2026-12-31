import { useEffect, useState } from "react";
import api from "../api/api";
import ProductCard from "../components/ProductCard";

function ProductList() {
  const [products, setProducts] = useState([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    const loadProducts = async () => {
      try {
        setIsLoading(true);
        setError("");

        const response = await api.get("/products");

        setProducts(response.data);
      } catch (err) {
        console.error("Lỗi tải sản phẩm:", err);
        setError("Không thể tải danh sách sản phẩm từ backend.");
      } finally {
        setIsLoading(false);
      }
    };

    loadProducts();
  }, []);

  if (isLoading) {
    return (
      <main className="container">
        <p>Đang tải danh sách sản phẩm...</p>
      </main>
    );
  }

  if (error) {
    return (
      <main className="container">
        <p className="error-message">{error}</p>
      </main>
    );
  }

  return (
    <main className="container">
      <div className="page-heading">
        <div>
          <h1>Danh sách sản phẩm</h1>
          <p>Khám phá các sản phẩm điện máy nổi bật.</p>
        </div>

        <p className="product-count">
          {products.length} sản phẩm
        </p>
      </div>

      {products.length === 0 ? (
        <p>Database chưa có sản phẩm.</p>
      ) : (
        <div className="product-grid">
          {products.map((product) => (
            <ProductCard
              key={product.productId}
              product={product}
            />
          ))}
        </div>
      )}
    </main>
  );
}

export default ProductList;