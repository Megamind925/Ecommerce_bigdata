import { useState } from "react";
import {
  Link,
  useLocation,
  useNavigate,
} from "react-router-dom";

import { useAuth } from "../auth/AuthContext.jsx";

function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();

  const { login } = useAuth();

  const [formData, setFormData] = useState({
    email: "",
    password: "",
  });

  const [isSubmitting, setIsSubmitting] =
    useState(false);

  const [error, setError] = useState("");

  const handleChange = (event) => {
    const { name, value } = event.target;

    setFormData((currentData) => ({
      ...currentData,
      [name]: value,
    }));
  };

  const handleSubmit = async (event) => {
    event.preventDefault();

    if (
      !formData.email.trim() ||
      !formData.password
    ) {
      setError("Vui lòng nhập email và mật khẩu.");
      return;
    }

    try {
      setIsSubmitting(true);
      setError("");

      await login(
        formData.email.trim(),
        formData.password
      );

      const redirectPath =
        location.state?.from || "/";

      navigate(redirectPath, {
        replace: true,
      });
    } catch (err) {
      console.error("Lỗi đăng nhập:", err);
      console.error(
        "Status:",
        err.response?.status
      );
      console.error(
        "Response:",
        err.response?.data
      );

      const status = err.response?.status;

      const backendMessage =
        err.response?.data?.detail ||
        err.response?.data?.message ||
        err.response?.data?.error;

      if (!err.response) {
        setError(
          "Request đăng nhập không nhận được phản hồi. Kiểm tra Network và API /api/auth/login."
        );
      } else if (status === 401) {
        setError(
          backendMessage ||
            "Email hoặc mật khẩu không chính xác."
        );
      } else if (status === 403) {
        setError(
          backendMessage ||
            "Tài khoản hiện đang bị khóa."
        );
      } else if (status === 404) {
        setError(
          "Không tìm thấy API /api/auth/login."
        );
      } else {
        setError(
          backendMessage ||
            `Backend gặp lỗi, mã lỗi ${status}.`
        );
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <main className="auth-page">
      <section className="auth-card">
        <h1>Đăng nhập</h1>

        <p className="auth-description">
          Đăng nhập để mua hàng và nhận sản phẩm
          gợi ý phù hợp.
        </p>

        <form onSubmit={handleSubmit}>
          <div className="form-group">
            <label htmlFor="loginEmail">
              Email
            </label>

            <input
              id="loginEmail"
              name="email"
              type="email"
              value={formData.email}
              onChange={handleChange}
              placeholder="Nhập email"
              autoComplete="email"
              required
            />
          </div>

          <div className="form-group">
            <label htmlFor="loginPassword">
              Mật khẩu
            </label>

            <input
              id="loginPassword"
              name="password"
              type="password"
              value={formData.password}
              onChange={handleChange}
              placeholder="Nhập mật khẩu"
              autoComplete="current-password"
              required
            />
          </div>

          {error && (
            <p className="error-message">
              {error}
            </p>
          )}

          <button
            type="submit"
            className="auth-submit-button"
            disabled={isSubmitting}
          >
            {isSubmitting
              ? "Đang đăng nhập..."
              : "Đăng nhập"}
          </button>
        </form>

        <p className="auth-switch-text">
          Chưa có tài khoản?{" "}
          <Link to="/register">
            Đăng ký ngay
          </Link>
        </p>
      </section>
    </main>
  );
}

export default LoginPage;