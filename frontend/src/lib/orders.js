export const orderStatuses = {
  PENDING: "Chờ xác nhận", CONFIRMED: "Đã xác nhận", SHIPPING: "Đang giao",
  DELIVERED: "Đã giao", CANCELLED: "Đã hủy",
};
export const orderDate = value => value ? new Date(value).toLocaleString("vi-VN", {
  dateStyle: "short", timeStyle: "short",
}) : "Chưa cập nhật";
