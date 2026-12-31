import api from "../api/api";

// Gửi hành vi lên backend. Lỗi không làm gián đoạn việc mua sắm; trả về true nếu đã ghi nhận.
export async function sendBehaviorEvent(productId, eventType, quantity = 1) {
  try {
    await api.post("/events", {
      eventId: crypto.randomUUID(),
      productId: Number(productId),
      eventType,
      quantity,
    });
    return true;
  } catch (error) {
    console.error(`Không gửi được ${eventType} event:`, error);
    return false;
  }
}
