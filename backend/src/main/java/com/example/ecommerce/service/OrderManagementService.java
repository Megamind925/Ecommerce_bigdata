package com.example.ecommerce.service;

import com.example.ecommerce.dto.*;
import com.example.ecommerce.entity.*;
import com.example.ecommerce.repository.*;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderManagementService {
    private static final Set<String> STATUSES = Set.of("PENDING", "CONFIRMED", "SHIPPING", "DELIVERED", "CANCELLED");
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "PENDING", Set.of("CONFIRMED", "CANCELLED"), "CONFIRMED", Set.of("SHIPPING", "CANCELLED"),
            "SHIPPING", Set.of("DELIVERED"), "DELIVERED", Set.of(), "CANCELLED", Set.of());
    private final CustomerOrderRepository orders;
    private final OrderDetailRepository details;
    private final ProductRepository products;
    private final AuthService auth;
    private final EventOutboxService outbox;
    public OrderManagementService(CustomerOrderRepository orders, OrderDetailRepository details,
            ProductRepository products, AuthService auth, EventOutboxService outbox) {
        this.orders = orders; this.details = details; this.products = products; this.auth = auth; this.outbox = outbox;
    }
    @Transactional(readOnly = true)
    public OrderPageResponse list(String header, boolean admin, String status, String query, int page, int size) {
        User user = auth.authenticate(header);
        if (admin) requireAdmin(user);
        if (status != null && !status.isBlank() && !STATUSES.contains(status))
            throw bad("Trạng thái không hợp lệ");
        if (page < 0 || size < 1 || size > 100 || query.length() > 100) throw bad("Bộ lọc không hợp lệ");
        Specification<CustomerOrder> filters = (root, criteria, builder) -> {
            List<Predicate> conditions = new ArrayList<>();
            if (!admin) conditions.add(builder.equal(root.get("userId"), user.getUserId()));
            if (status != null && !status.isBlank()) conditions.add(builder.equal(root.get("orderStatus"), status));
            if (!query.isBlank()) {
                String term = "%" + query.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                List<Predicate> matches = new ArrayList<>();
                matches.add(builder.like(builder.lower(root.get("customerName")), term, '\\'));
                matches.add(builder.like(root.get("phone"), term, '\\'));
                try { matches.add(builder.equal(root.get("orderId"), Long.parseLong(query.trim().replaceFirst("^#", "")))); }
                catch (NumberFormatException ignored) { /* Text search still applies. */ }
                conditions.add(builder.or(matches.toArray(Predicate[]::new)));
            }
            return builder.and(conditions.toArray(Predicate[]::new));
        };
        Page<CustomerOrder> result = orders.findAll(filters, PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "createdAt", "orderId")));
        return new OrderPageResponse(result.stream().map(order -> new OrderPageResponse.Summary(order.getOrderId(),
                order.getCustomerName(), order.getPhone(), order.getTotalAmount(), order.getOrderStatus(), order.getCreatedAt())).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }
    @Transactional(readOnly = true)
    public OrderDetailResponse get(Long id, String header) {
        User user = auth.authenticate(header);
        CustomerOrder order = orders.findById(id).orElseThrow(OrderManagementService::missing);
        ensureVisible(order, user);
        return detail(order);
    }
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public OrderDetailResponse change(Long id, ChangeOrderStatusRequest request, String header) {
        User user = auth.authenticate(header);
        CustomerOrder order = orders.findForUpdate(id).orElseThrow(OrderManagementService::missing);
        ensureVisible(order, user);
        boolean admin = user.getRole() == UserRole.ADMIN;
        if (!admin && !"CANCELLED".equals(request.status()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn chỉ có thể hủy đơn đang chờ xác nhận");
        if (Objects.equals(order.getOrderStatus(), request.status())) return detail(order);
        if (!Objects.equals(order.getOrderStatus(), request.expectedStatus()))
            throw conflict("Trạng thái đơn đã thay đổi. Vui lòng tải lại.");
        if ((!admin && !"PENDING".equals(order.getOrderStatus()))
                || !TRANSITIONS.getOrDefault(order.getOrderStatus(), Set.of()).contains(request.status()))
            throw conflict("Không thể chuyển trạng thái đơn hàng theo yêu cầu");
        if ("CANCELLED".equals(request.status())) {
            Map<Long, Integer> quantities = new TreeMap<>();
            for (OrderDetail item : details.findByOrderId(id)) quantities.merge(item.getProductId(), item.getQuantity(), Math::addExact);
            for (var item : quantities.entrySet()) {
                Product product = products.findByIdForUpdate(item.getKey())
                        .orElseThrow(() -> conflict("Không tìm thấy sản phẩm để hoàn kho"));
                try { product.setStockQuantity(Math.addExact(product.getStockQuantity() == null ? 0 : product.getStockQuantity(), item.getValue())); }
                catch (ArithmeticException exception) { throw conflict("Tồn kho vượt giới hạn, chưa thể hủy đơn"); }
                products.save(product);
                outbox.enqueue(new UserBehaviorEvent(order.getUserId(), item.getKey(), "ORDER_CANCELLED", item.getValue(),
                        LocalDateTime.now().toString(), UUID.randomUUID().toString(), id));
            }
        }
        order.setOrderStatus(request.status());
        orders.save(order);
        return detail(order);
    }
    private OrderDetailResponse detail(CustomerOrder order) {
        List<OrderDetail> items = details.findByOrderId(order.getOrderId());
        Map<Long, Product> current = products.findAllById(items.stream().map(OrderDetail::getProductId).distinct().toList())
                .stream().collect(Collectors.toMap(Product::getProductId, Function.identity()));
        return new OrderDetailResponse(order.getOrderId(), order.getUserId(), order.getCustomerName(), order.getPhone(),
                order.getShippingAddress(), order.getTotalAmount(), order.getOrderStatus(), order.getPaymentMethod(), order.getCreatedAt(),
                items.stream().map(item -> {
                    Product product = current.get(item.getProductId());
                    return new OrderDetailResponse.Item(item.getProductId(), item.getProductName() != null ? item.getProductName()
                            : product == null ? "Sản phẩm #" + item.getProductId() : product.getProductName(),
                            item.getImageUrl() != null ? item.getImageUrl() : product == null ? null : product.getImageUrl(),
                            item.getQuantity(), item.getUnitPrice(), item.getSubtotal());
                }).toList());
    }
    private static void ensureVisible(CustomerOrder order, User user) {
        if (user.getRole() != UserRole.ADMIN && !Objects.equals(order.getUserId(), user.getUserId())) throw missing();
    }
    private static void requireAdmin(User user) {
        if (user.getRole() != UserRole.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý đơn hàng");
    }
    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng"); }
    private static ResponseStatusException conflict(String detail) { return new ResponseStatusException(HttpStatus.CONFLICT, detail); }
    private static ResponseStatusException bad(String detail) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, detail); }
}
