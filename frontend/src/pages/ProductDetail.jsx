import {
  useEffect,
  useRef,
  useState,
} from "react";

import {
  Link,
  useParams,
} from "react-router-dom";

import ProductCard from "../components/ProductCard";
import api from "../api/api";
import { useAuth } from "../auth/AuthContext.jsx";
import { useCart } from "../context/CartContext.jsx";
import { sendBehaviorEvent } from "../lib/events";
import { markViewed, viewedRecently } from "../lib/recentViews";

function ProductDetail() {
  const { id } = useParams();

  const { addToCart } = useCart();
  const { user } = useAuth();

  const [product, setProduct] = useState(null);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState("");
  const [quantity, setQuantity] = useState(1);
  const [message, setMessage] = useState(null);
  const [isAdding, setIsAdding] = useState(false);
  const [similarProducts, setSimilarProducts] =
    useState([]);

  const viewedProductRef = useRef(null);
  const addRequestRef = useRef(null);

  useEffect(() => {
    const loadProduct = async () => {
      try {
        setIsLoading(true);
        setError("");
        setMessage(null);
        setIsAdding(false);
        setQuantity(1);

        const response = await api.get(
          `/products/${id}`
        );

        const loadedProduct = response.data;

        setProduct(loadedProduct);

        // Load sản phẩm tương tự
        try {
          const similarResponse =
            await api.get(
              `/products/${loadedProduct.productId}/similar`
            );

          setSimilarProducts(
            Array.isArray(similarResponse.data)
              ? similarResponse.data
              : []
          );
        } catch (similarError) {
          console.error(
            "Không tải được sản phẩm tương tự:",
            similarError
          );

          setSimilarProducts([]);
        }

        // Mỗi người chỉ tính một VIEW cho một sản phẩm trong 30 phút
        if (
          viewedProductRef.current !==
            loadedProduct.productId &&
          !viewedRecently(
            loadedProduct.productId,
            user?.userId
          )
        ) {
          viewedProductRef.current =
            loadedProduct.productId;

          const recorded = await sendBehaviorEvent(
            loadedProduct.productId,
            "VIEW"
          );

          if (recorded) {
            markViewed(
              loadedProduct.productId,
              user?.userId
            );
          }
        }
      } catch (err) {
        console.error(
          "Lỗi tải sản phẩm:",
          err
        );

        setProduct(null);
        setSimilarProducts([]);

        if (err.response?.status === 404) {
          setError(
            "Không tìm thấy sản phẩm."
          );
        } else {
          setError(
            "Không thể tải thông tin sản phẩm."
          );
        }
      } finally {
        setIsLoading(false);
      }
    };

    loadProduct();
    return () => {
      addRequestRef.current?.abort();
      addRequestRef.current = null;
    };
    // Chỉ tải lại khi đổi sản phẩm, không phải khi đổi người dùng.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id]);

  const formatPrice = (price) => {
    return Number(price).toLocaleString(
      "vi-VN"
    );
  };

  const handleAddToCart = async () => {
    if (!product || addRequestRef.current) {
      return;
    }

    const controller = new AbortController();
    addRequestRef.current = controller;
    const requestedQuantity = Number(quantity);
    setIsAdding(true);
    setMessage(null);
    try {
      const result = await addToCart(product, requestedQuantity, { signal: controller.signal });
      if (controller.signal.aborted) return;
      setProduct(result.product);
      setMessage({ text: result.message, isError: !result.added });
      if (result.added) {
        void sendBehaviorEvent(result.product.productId, "ADD_TO_CART", requestedQuantity);
      }
    } catch (err) {
      if (controller.signal.aborted) return;
      const discontinued = err.response?.status === 404;
      if (discontinued) setProduct((current) => ({ ...current, active: false }));
      setMessage({
        text: discontinued
          ? "Sản phẩm không còn được bán."
          : "Không thể kiểm tra tồn kho. Vui lòng thử lại.",
        isError: true,
      });
    } finally {
      if (addRequestRef.current === controller) {
        addRequestRef.current = null;
        setIsAdding(false);
      }
    }
  };

  if (isLoading) {
    return (
      <main className="container">
        <p>
          Đang tải thông tin sản phẩm...
        </p>
      </main>
    );
  }

  if (error) {
    return (
      <main className="container">
        <p className="error-message">
          {error}
        </p>

        <Link to="/">
          ← Quay lại trang chủ
        </Link>
      </main>
    );
  }

  if (!product) {
    return null;
  }

  return (
    <main className="container">

      <Link
        className="back-link"
        to="/"
      >
        ← Quay lại trang chủ
      </Link>

      <section className="product-detail">

        <div className="detail-image">

          {product.imageUrl ? (
            <img
              src={product.imageUrl}
              alt={product.productName}
            />
          ) : (
            <span>
              Chưa có ảnh sản phẩm
            </span>
          )}

        </div>

        <div className="detail-content">

          <p className="detail-brand">
            {product.brand ||
              "Chưa cập nhật thương hiệu"}
          </p>

          <h1>
            {product.productName}
          </h1>

          <p className="detail-price">
            {formatPrice(
              product.price
            )} VNĐ
          </p>

          <div className="detail-information">

            <p>
              <strong>
                Mã sản phẩm:
              </strong>{" "}
              {product.productId}
            </p>

            <p>
              <strong>
                Mã danh mục:
              </strong>{" "}
              {product.categoryId ||
                "Chưa cập nhật"}
            </p>

            <p>
              <strong>
                Số lượng tồn kho:
              </strong>{" "}
              {product.stockQuantity ?? 0}
            </p>

            <p>
              <strong>
                Trạng thái:
              </strong>{" "}
              {product.active === false ? "Ngừng bán" : product.stockQuantity > 0 ? "Còn hàng" : "Hết hàng"}
            </p>

          </div>

          <div className="add-to-cart-section">

            <label htmlFor="quantity">
              Số lượng:
            </label>

            <div className="quantity-control">

              <button
                type="button"
                aria-label="Giảm số lượng"
                onClick={() =>
                  setQuantity(
                    (current) =>
                      Math.max(
                        1,
                        current - 1
                      )
                  )
                }
                disabled={
                  isAdding || quantity <= 1 || product.stockQuantity <= 0
                }
              >
                −
              </button>

              <input
                id="quantity"
                type="number"
                min="1"
                step="1"
                disabled={isAdding || product.stockQuantity <= 0}
                max={
                  product.stockQuantity
                }
                value={quantity}
                onChange={(event) => setQuantity(event.target.value)}
              />

              <button
                type="button"
                aria-label="Tăng số lượng"
                onClick={() =>
                  setQuantity(
                    (current) =>
                      Math.min(
                        product.stockQuantity,
                        Number(current) + 1
                      )
                  )
                }
                disabled={
                  isAdding || quantity >=
                  product.stockQuantity
                }
              >
                +
              </button>

            </div>

            <button
              type="button"
              className="add-to-cart-button"
              onClick={
                handleAddToCart
              }
              disabled={
                isAdding || product.stockQuantity <= 0 || product.active === false
              }
              aria-busy={isAdding}
            >
              {isAdding ? "Đang kiểm tra tồn kho…"
                : product.active === false ? "Sản phẩm đã ngừng bán"
                  : product.stockQuantity > 0 ? "Thêm vào giỏ hàng" : "Sản phẩm đã hết hàng"}
            </button>

            {message && (
              <p className={message.isError ? "error-message" : "cart-message"}
                role={message.isError ? "alert" : "status"}>
                {message.text}
              </p>
            )}

          </div>

          <div className="detail-description">

            <h3>
              Mô tả sản phẩm
            </h3>

            <p>
              {product.description ||
                "Sản phẩm chưa có mô tả."}
            </p>

          </div>

        </div>

      </section>

      {similarProducts.length > 0 && (

        <section
          className="similar-products-section"
        >

          <div className="page-heading">

            <div>

              <h2>
                {similarProducts.some(
                  (item) => item.source === "ALS"
                )
                  ? "Khách xem sản phẩm này cũng quan tâm"
                  : "Có thể bạn cũng quan tâm"}
              </h2>

              

            </div>

          </div>

          <div className="product-grid">

            {similarProducts.map(
              (similarProduct) => (

                <ProductCard
                  key={
                    similarProduct.productId
                  }
                  product={
                    similarProduct
                  }
                />

              )
            )}

          </div>

        </section>

      )}

    </main>
  );
}

export default ProductDetail;
