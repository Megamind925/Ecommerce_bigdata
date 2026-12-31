import {
  createContext,
  useContext,
  useEffect,
  useState,
} from "react";

import api from "../api/api";

const AuthContext = createContext(null);

function getSavedUser() {
  try {
    const savedUser =
      localStorage.getItem("authUser");

    return savedUser
      ? JSON.parse(savedUser)
      : null;
  } catch (error) {
    console.error(
      "Dữ liệu authUser trong localStorage bị lỗi:",
      error
    );

    localStorage.removeItem("authUser");
    localStorage.removeItem("authToken");

    return null;
  }
}

export function AuthProvider({ children }) {
  const [user, setUser] =
    useState(getSavedUser);

  const [isLoading, setIsLoading] =
    useState(true);

  const clearLoginData = () => {
    localStorage.removeItem("authToken");
    localStorage.removeItem("authUser");

    setUser(null);
    setIsLoading(false);
  };

  const saveLoginData = (authData) => {
    if (
      !authData ||
      !authData.token ||
      !authData.userId ||
      !authData.email ||
      !authData.role
    ) {
      throw new Error(
        "Backend trả về dữ liệu đăng nhập không đầy đủ."
      );
    }

    const loggedInUser = {
      userId: authData.userId,
      fullName: authData.fullName,
      email: authData.email,
      phone: authData.phone ?? "",
      address: authData.address ?? "",
      role: authData.role,
    };

    localStorage.setItem(
      "authToken",
      authData.token
    );

    localStorage.setItem(
      "authUser",
      JSON.stringify(loggedInUser)
    );

    setUser(loggedInUser);
    setIsLoading(false);

    return loggedInUser;
  };

  const register = async (formData) => {
    const response = await api.post(
      "/auth/register",
      formData
    );

    console.log(
      "Phản hồi đăng ký:",
      response.data
    );

    return saveLoginData(response.data);
  };

  const login = async (email, password) => {
    const response = await api.post(
      "/auth/login",
      {
        email: email.trim(),
        password,
      }
    );

    console.log(
      "Phản hồi đăng nhập:",
      response.data
    );

    return saveLoginData(response.data);
  };

  const logout = async () => {
    try {
      await api.post("/auth/logout");
    } catch (error) {
      console.error(
        "Backend không xử lý được đăng xuất:",
        error
      );
    } finally {
      clearLoginData();
    }
  };

  const updateProfile = async (fields, options = {}) => {
    const token = localStorage.getItem("authToken");
    const { data } = await api.put("/auth/me", fields, options);
    if (!options.signal?.aborted && token && localStorage.getItem("authToken") === token) {
      setUser(data);
      try { localStorage.setItem("authUser", JSON.stringify(data)); }
      catch { /* The saved server profile remains available even if browser storage is full. */ }
    }
    return data;
  };

  useEffect(() => {
    const controller = new AbortController();
    const checkCurrentUser = async () => {
      const token =
        localStorage.getItem("authToken");

      if (!token) {
        setIsLoading(false);
        return;
      }

      try {
        const response = await api.get(
          "/auth/me", { signal: controller.signal }
        );

        if (controller.signal.aborted || localStorage.getItem("authToken") !== token) return;

        const currentUser = response.data;

        localStorage.setItem(
          "authUser",
          JSON.stringify(currentUser)
        );

        setUser(currentUser);
      } catch (error) {
        if (controller.signal.aborted || localStorage.getItem("authToken") !== token) return;
        console.error(
          "Phiên đăng nhập không hợp lệ:",
          error
        );

        clearLoginData();
      } finally {
        if (!controller.signal.aborted && localStorage.getItem("authToken") === token) setIsLoading(false);
      }
    };

    checkCurrentUser();
    return () => controller.abort();
  }, []);

  return (
    <AuthContext.Provider
      value={{
        user,
        isLoading,
        isAuthenticated: Boolean(user),
        register,
        login,
        logout,
        updateProfile,
        clearSession: clearLoginData,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const context = useContext(AuthContext);

  if (!context) {
    throw new Error(
      "useAuth phải được sử dụng bên trong AuthProvider"
    );
  }

  return context;
}
