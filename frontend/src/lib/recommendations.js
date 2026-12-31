const MAX_EXCLUDE = 50;

// Tối đa 50 ID sản phẩm khác nhau trong giỏ, nối bằng dấu phẩy (tham số exclude của API gợi ý).
export function excludeParam(cartItems) {
  return [...new Set(cartItems.map((item) => item.productId))]
    .slice(0, MAX_EXCLUDE)
    .join(",");
}

// Gợi ý còn hiển thị được (đã bỏ sản phẩm trong giỏ). Chỉ có POPULAR nghĩa là người dùng chưa có hành vi: trả về rỗng.
export function personalRecommendations(items, cartItems) {
  const inCart = new Set(cartItems.map((item) => item.productId));
  const visible = items.filter((item) => !inCart.has(item.productId));
  return visible.some((item) => item.source !== "POPULAR") ? visible : [];
}
