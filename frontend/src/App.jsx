import { useEffect } from "react";
import {
  Link,
  NavLink,
  Route,
  Routes,
  useLocation,
  useNavigate,
} from "react-router-dom";
import { useAuth } from "./auth/AuthContext.jsx";
import { useCart } from "./context/CartContext.jsx";
import { useCatalog } from "./context/CatalogContext";
import Icon from "./components/Icon";
import HomePage from "./pages/HomePage.jsx";
import AdminRoute from "./components/AdminRoute.jsx";
import AdminDashboardPage from "./pages/AdminDashboardPage.jsx";
import ProductDetail from "./pages/ProductDetail.jsx";
import CartPage from "./pages/CartPage.jsx";
import CheckoutPage from "./pages/CheckoutPage.jsx";
import OrderSuccessPage from "./pages/OrderSuccessPage.jsx";
import LoginPage from "./pages/LoginPage.jsx";
import RegisterPage from "./pages/RegisterPage.jsx";
import AdminProductsPage from "./pages/AdminProductsPage.jsx";
import AdminProductFormPage from "./pages/AdminProductFormPage.jsx";
import AdminCatalogPage from "./pages/AdminCatalogPage.jsx";
import AdminUsersPage from "./pages/AdminUsersPage.jsx";
import OrdersPage from "./pages/OrdersPage.jsx";
import OrderDetailPage from "./pages/OrderDetailPage.jsx";
import AuthRoute from "./components/AuthRoute.jsx";
import ProfilePage from "./pages/ProfilePage.jsx";

function App() {
  const { categories } = useCatalog();
  const navigate = useNavigate();
  const location = useLocation();
  const { user, isAuthenticated, isLoading, logout } = useAuth();
  const { totalQuantity } = useCart();
  const params = new URLSearchParams(location.search);
  const isAdmin = location.pathname.startsWith("/admin");

  useEffect(() => {
    window.scrollTo({ top: 0, behavior: "instant" });
  }, [location.pathname]);

  function search(event) {
    event.preventDefault();
    const query = new FormData(event.currentTarget).get("q").trim();
    navigate(`/products${query ? `?q=${encodeURIComponent(query)}` : ""}`);
  }

  return (
    <>
      <a href="#main-content" className="skip-link">
        Chuyển đến nội dung chính
      </a>
      <div className="announcement">
        <div className="container announcement-inner">
          <span>Công nghệ cho cuộc sống, lựa chọn theo cách của bạn.</span>
          <span className="announcement-note">
            <Icon name="shield" size={14} /> Mua sắm tại ElectroStore
          </span>
        </div>
      </div>
      <header className="header">
        <div className="container header-content">
          <Link className="logo" to="/" aria-label="ElectroStore — Trang chủ">
            <span className="logo-mark">
              <Icon name="bolt" size={23} />
            </span>
            <span>
              electro<span className="logo-light">store</span>
              <span className="logo-period">.</span>
            </span>
          </Link>
          <form
            className="header-search"
            role="search"
            onSubmit={search}
            key={location.search}
          >
            <label htmlFor="site-search" className="sr-only">
              Tìm kiếm sản phẩm
            </label>
            <Icon name="search" size={19} />
            <input
              id="site-search"
              name="q"
              type="search"
              defaultValue={params.get("q") || ""}
              placeholder="Bạn đang tìm sản phẩm nào?"
              maxLength={150}
            />
            <button type="submit" aria-label="Tìm kiếm">
              <Icon name="arrow" size={18} />
            </button>
          </form>
          <div className="header-actions">
            <Link
              to="/cart"
              className="cart-link"
              aria-label={`Giỏ hàng, ${totalQuantity} sản phẩm`}
            >
              <Icon name="bag" size={22} />
              <span className="cart-link-text">Giỏ hàng</span>
              <span className="cart-badge">
                {totalQuantity > 99 ? "99+" : totalQuantity}
              </span>
            </Link>
            {!isLoading && isAuthenticated && (
              <Link to="/orders" className="account-orders-link" aria-label="Đơn hàng của tôi"><Icon name="box" size={19} /><span>Đơn hàng</span></Link>
            )}
            {!isLoading &&
              (isAuthenticated ? (
                <>
                  <Link to="/profile" className="account-summary" aria-label="Thông tin cá nhân" title="Thông tin cá nhân">
                    <Icon name="user" />
                    <span>
                      <small>Xin chào,</small>
                      <strong>{user?.fullName?.split(" ").pop()}</strong>
                    </span>
                  </Link>
                  <button
                    type="button"
                    className="icon-button logout-button"
                    title="Đăng xuất"
                    aria-label="Đăng xuất"
                    onClick={async () => {
                      await logout();
                      navigate("/login", { replace: true });
                    }}
                  >
                    <Icon name="logout" size={19} />
                  </button>
                </>
              ) : (
                <Link to="/login" className="account-link">
                  <Icon name="user" />
                  <span>Đăng nhập</span>
                </Link>
              ))}
          </div>
        </div>
        <div className="nav-border">
          <nav className="container shop-nav" aria-label="Điều hướng chính">
            <NavLink to="/" end>
              Trang chủ
            </NavLink>
            <NavLink to="/products" end>
              <Icon name="grid" size={16} /> Sản phẩm
            </NavLink>
            {categories.map((category) => (
              <Link
                key={category.id}
                to={`/products?category=${category.id}`}
                className="category-nav-link"
              >
                {category.name}
              </Link>
            ))}
            {user?.role === "ADMIN" && (
              <div className="admin-nav">
                <NavLink to="/admin/dashboard">
                  <Icon name="chart" size={16} /> Dashboard
                </NavLink>
                <NavLink to="/admin/products">Quản lý sản phẩm</NavLink>
                <NavLink to="/admin/orders">Đơn hàng</NavLink>
                <NavLink to="/admin/catalog">Danh mục & hãng</NavLink>
                <NavLink to="/admin/users">Người dùng</NavLink>
              </div>
            )}
          </nav>
        </div>
      </header>
      <div
        id="main-content"
        tabIndex={-1}
        className={`main-content${isAdmin ? " admin-surface" : ""}`}
      >
        <Routes>
          <Route path="/" element={<HomePage />} />
          <Route path="/products" element={<HomePage catalogOnly />} />
          <Route
            path="/admin/dashboard"
            element={
              <AdminRoute>
                <AdminDashboardPage />
              </AdminRoute>
            }
          />
          <Route path="/products/:id" element={<ProductDetail />} />
          <Route path="/cart" element={<CartPage />} />
          <Route path="/checkout" element={<CheckoutPage />} />
          <Route path="/profile" element={<AuthRoute><ProfilePage /></AuthRoute>} />
          <Route path="/orders" element={<AuthRoute><OrdersPage /></AuthRoute>} />
          <Route path="/orders/:id" element={<AuthRoute><OrderDetailPage /></AuthRoute>} />
          <Route path="/admin/orders" element={<AdminRoute><OrdersPage admin /></AdminRoute>} />
          <Route path="/admin/orders/:id" element={<AdminRoute><OrderDetailPage admin /></AdminRoute>} />
          <Route path="/admin/catalog" element={<AdminRoute><AdminCatalogPage /></AdminRoute>} />
          <Route path="/admin/users" element={<AdminRoute><AdminUsersPage /></AdminRoute>} />
          <Route
            path="/orders/success/:orderId"
            element={<OrderSuccessPage />}
          />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route
            path="/admin/products/new"
            element={<AdminRoute><AdminProductFormPage /></AdminRoute>}
          />
          <Route
            path="/admin/products/edit/:id"
            element={<AdminRoute><AdminProductFormPage /></AdminRoute>}
          />
          <Route
            path="/admin/products"
            element={
              <AdminRoute>
                <AdminProductsPage />
              </AdminRoute>
            }
          />
          <Route
            path="*"
            element={
              <main className="container page-state">
                <span className="eyebrow">404 / KHÔNG TÌM THẤY</span>
                <h1>Có vẻ bạn đã đi lạc.</h1>
                <p>
                  Trang này không tồn tại. Hãy quay lại khám phá những sản phẩm
                  khác.
                </p>
                <Link className="button button-primary" to="/">
                  Về trang chủ <Icon name="arrow" />
                </Link>
              </main>
            }
          />
        </Routes>
      </div>
      <footer className="site-footer">
        <div className="container footer-main">
          <div>
            <Link className="logo" to="/">
              electro<span className="logo-light">store</span>
              <span className="logo-period">.</span>
            </Link>
            <p>Công nghệ phù hợp. Cuộc sống tiện nghi.</p>
          </div>
          <div className="footer-links">
            <Link to="/products">Khám phá sản phẩm</Link>
            <Link to="/cart">Giỏ hàng của bạn</Link>
            <Link to={isAuthenticated ? "/" : "/login"}>
              {isAuthenticated ? "Tiếp tục mua sắm" : "Tài khoản"}
            </Link>
          </div>
        </div>
        <div className="container footer-bottom">
          <span>© {new Date().getFullYear()} ElectroStore.</span>
          <span>Được thiết kế để bạn dễ dàng lựa chọn.</span>
        </div>
      </footer>
    </>
  );
}

export default App;
