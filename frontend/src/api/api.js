import axios from "axios";

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || "/api",
  timeout: 10000,
  headers: {
    "Content-Type": "application/json",
  },
});

api.interceptors.request.use(
  (config) => {
    const token =
      localStorage.getItem("authToken");

    if (token) {
      config.headers.Authorization =
        `Bearer ${token}`;
    }

    return config;
  },
  (error) => Promise.reject(error)
);

export function apiErrorMessage(err, fallback) {
  const response = err.response;
  if (response?.data?.detail) return response.data.detail;
  if (response?.status === 403 && typeof response.data === "string" && response.data.includes("CORS")) {
    return "Yêu cầu bị chặn bởi cấu hình CORS/proxy. Hãy kiểm tra APP_CORS_ALLOWED_ORIGINS hoặc proxy (ngrok, Caddy).";
  }
  return fallback;
}

export default api;
