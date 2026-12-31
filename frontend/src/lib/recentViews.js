const STORAGE_KEY = "recentViews";
const WINDOW_MS = 30 * 60 * 1000;

const keyOf = (productId, userId) => `${userId ?? "guest"}:${productId}`;

function read(now, storage) {
  try {
    const saved = JSON.parse(storage.getItem(STORAGE_KEY)) ?? {};
    return Object.fromEntries(
      Object.entries(saved).filter(([, time]) => time <= now && now - time < WINDOW_MS),
    );
  } catch {
    return {};
  }
}

// Sản phẩm đã được người này xem trong 30 phút qua: F5 hay quay lại không tính thêm lượt.
export function viewedRecently(productId, userId, now = Date.now(), storage = localStorage) {
  return keyOf(productId, userId) in read(now, storage);
}

export function markViewed(productId, userId, now = Date.now(), storage = localStorage) {
  try {
    storage.setItem(
      STORAGE_KEY,
      JSON.stringify({ ...read(now, storage), [keyOf(productId, userId)]: now }),
    );
  } catch { /* Không lưu được thì lượt xem sau vẫn được tính như bình thường. */ }
}
