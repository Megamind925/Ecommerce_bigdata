import {
  createContext,
  useContext,
  useEffect,
  useRef,
  useState,
} from "react";

import api from "../api/api";

const CartContext = createContext(null);

export function CartProvider({ children }) {
  const [cartItems, setCartItems] = useState(() => {
    const savedCart = localStorage.getItem("cartItems");

    return savedCart ? JSON.parse(savedCart) : [];
  });
  const cartItemsRef = useRef(cartItems);

  const commitCart = (items) => {
    cartItemsRef.current = items;
    setCartItems(items);
  };

  useEffect(() => {
    localStorage.setItem(
      "cartItems",
      JSON.stringify(cartItems)
    );
  }, [cartItems]);

  const addToCart = async (product, quantity = 1, { signal } = {}) => {
    if (!Number.isSafeInteger(quantity) || quantity < 1) {
      return {
        added: false,
        product,
        message: "Vui lòng nhập số lượng là số nguyên lớn hơn 0.",
      };
    }

    const response = await api.get(`/products/${product.productId}`, {
      signal,
      headers: { "Cache-Control": "no-cache" },
    });
    if (signal?.aborted) {
      throw new DOMException("Request aborted", "AbortError");
    }
    const latestProduct = response.data;
    const stock = Number(latestProduct.stockQuantity ?? 0);
    if (latestProduct.productId !== product.productId || !Number.isSafeInteger(stock)) {
      throw new Error("Invalid stock response");
    }
    if (latestProduct.active === false || stock <= 0) {
      return {
        added: false,
        product: latestProduct,
        message: latestProduct.active === false
          ? "Sản phẩm đã ngừng bán."
          : "Sản phẩm hiện đã hết hàng.",
      };
    }

    const currentItems = cartItemsRef.current;
    const existingItem = currentItems.find((item) => item.productId === latestProduct.productId);
    const existingQuantity = Number(existingItem?.quantity ?? 0);
    const totalQuantity = existingQuantity + quantity;
    if (!Number.isSafeInteger(totalQuantity) || totalQuantity > stock) {
      return {
        added: false,
        product: latestProduct,
        message: "Số lượng vượt quá tồn kho",
      };
    }

    const updatedItem = { ...latestProduct, quantity: totalQuantity };
    commitCart(existingItem
      ? currentItems.map((item) => item.productId === latestProduct.productId ? updatedItem : item)
      : [...currentItems, updatedItem]);
    return {
      added: true,
      product: latestProduct,
      message: `Đã thêm ${quantity} sản phẩm vào giỏ hàng.`,
    };
  };

  const updateQuantity = (productId, quantity) => {
    if (!Number.isSafeInteger(quantity) || quantity < 1) {
      return;
    }

    commitCart(
      cartItemsRef.current.map((item) =>
        item.productId === productId && (quantity <= item.stockQuantity || quantity < item.quantity)
          ? { ...item, quantity }
          : item
      )
    );
  };

  const removeFromCart = (productId) => {
    commitCart(
      cartItemsRef.current.filter(
        (item) => item.productId !== productId
      )
    );
  };

  const clearCart = () => {
    commitCart([]);
  };

  const completeCheckout = (purchased) => {
    const quantities = new Map(purchased.map(item => [item.productId, item.quantity]));
    commitCart(cartItemsRef.current.map(item => ({ ...item, quantity: Math.max(0, item.quantity - (quantities.get(item.productId) || 0)) }))
      .filter(item => item.quantity > 0));
  };

  const refreshCartProducts = async ({ signal } = {}) => {
    const snapshot = cartItemsRef.current;
    const products = await Promise.all(snapshot.map(async item => {
      try { return (await api.get(`/products/${item.productId}`, { signal, headers: { "Cache-Control": "no-cache" } })).data; }
      catch (error) {
        if (error.response?.status === 404) return { ...item, active: false, stockQuantity: 0 };
        throw error;
      }
    }));
    if (signal?.aborted) return;
    const byId = new Map(products.map(item => [item.productId, item]));
    commitCart(cartItemsRef.current.map(item => byId.has(item.productId) ? { ...item, ...byId.get(item.productId), quantity: item.quantity } : item));
  };

  const totalQuantity = cartItems.reduce(
    (total, item) => total + item.quantity,
    0
  );

  const totalAmount = cartItems.reduce(
    (total, item) =>
      total + Number(item.price) * item.quantity,
    0
  );

  return (
    <CartContext.Provider
      value={{
        cartItems,
        addToCart,
        updateQuantity,
        removeFromCart,
        clearCart,
        completeCheckout,
        refreshCartProducts,
        totalQuantity,
        totalAmount,
      }}
    >
      {children}
    </CartContext.Provider>
  );
}

export function useCart() {
  const context = useContext(CartContext);

  if (!context) {
    throw new Error(
      "useCart phải được sử dụng bên trong CartProvider"
    );
  }

  return context;
}
