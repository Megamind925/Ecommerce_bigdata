import { useCallback, useEffect, useRef, useState } from "react";
import api from "../api/api";
import { CatalogContext } from "./CatalogContext";

export function CatalogProvider({ children }) {
  const [data, setData] = useState({ categories: [], brands: [] });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const request = useRef(null);
  const refresh = useCallback(async () => {
    request.current?.abort();
    const controller = new AbortController();
    request.current = controller;
    setLoading(true);
    setError("");
    try {
      const [categories, brands] = await Promise.all([
        api.get("/categories", { signal: controller.signal }),
        api.get("/brands", { signal: controller.signal }),
      ]);
      if (controller.signal.aborted) return false;
      setData({
        categories: categories.data.map(item => ({ ...item, id: String(item.id), icon: item.icon || "grid" })),
        brands: brands.data,
      });
      return true;
    } catch {
      if (!controller.signal.aborted) setError("Chưa thể tải danh mục và hãng. Vui lòng thử lại.");
      return false;
    } finally {
      if (!controller.signal.aborted) setLoading(false);
    }
  }, []);
  useEffect(() => { void refresh(); return () => request.current?.abort(); }, [refresh]);
  return <CatalogContext.Provider value={{ ...data, loading, error, refresh }}>{children}</CatalogContext.Provider>;
}
