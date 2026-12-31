package com.example.ecommerce.service;

import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderItemRequest;
import com.example.ecommerce.dto.OrderResponse;
import com.example.ecommerce.entity.CustomerOrder;
import com.example.ecommerce.entity.OrderDetail;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.entity.CheckoutRequest;
import com.example.ecommerce.repository.CustomerOrderRepository;
import com.example.ecommerce.repository.OrderDetailRepository;
import com.example.ecommerce.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.example.ecommerce.dto.UserBehaviorEvent;
import java.time.LocalDateTime;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class OrderService {

    private final CustomerOrderRepository orderRepository;
    private final OrderDetailRepository orderDetailRepository;
    private final ProductRepository productRepository;
    private final AuthService authService;
    private final EventOutboxService eventOutbox;
    private final CheckoutRequestService checkoutRequests;
    private final int maxQuantityPerProduct;

    public OrderService(
            CustomerOrderRepository orderRepository,
            OrderDetailRepository orderDetailRepository,
            ProductRepository productRepository,
            AuthService authService,
            EventOutboxService eventOutbox,
            CheckoutRequestService checkoutRequests,
            @Value("${app.orders.max-quantity-per-product:1000}") int maxQuantityPerProduct
    ) {
        if (maxQuantityPerProduct < 1) {
            throw new IllegalArgumentException("Giới hạn số lượng sản phẩm phải lớn hơn 0");
        }
        this.orderRepository = orderRepository;
        this.orderDetailRepository = orderDetailRepository;
        this.productRepository = productRepository;
        this.authService = authService;
        this.eventOutbox = eventOutbox;
        this.checkoutRequests = checkoutRequests;
        this.maxQuantityPerProduct = maxQuantityPerProduct;
    }

    @Transactional
    public OrderResponse createOrder(
            CreateOrderRequest request,
            String authorizationHeader,
            String idempotencyKey
    ) {
        User user = authService.authenticate(authorizationHeader);

        /*
         * Gộp số lượng và khóa sản phẩm theo cùng thứ tự ID giữa các đơn hàng.
         */
        Map<Long, Integer> productQuantities =
                new TreeMap<>();
        Map<Long, BigDecimal> expectedPrices = new TreeMap<>();

        if (request.items() == null || request.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đơn hàng phải có ít nhất một sản phẩm");
        }

        for (OrderItemRequest item : request.items()) {
            if (item == null || item.productId() == null || item.productId() < 1
                    || item.quantity() == null || item.quantity() < 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã sản phẩm và số lượng phải lớn hơn 0");
            }
            if (item.expectedUnitPrice() == null || item.expectedUnitPrice().signum() <= 0)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng cập nhật giá sản phẩm trong giỏ");
            BigDecimal previousPrice = expectedPrices.putIfAbsent(item.productId(), item.expectedUnitPrice());
            if (previousPrice != null && previousPrice.compareTo(item.expectedUnitPrice()) != 0)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá xác nhận của cùng sản phẩm không nhất quán");

            int quantity;
            try {
                quantity = Math.addExact(productQuantities.getOrDefault(item.productId(), 0), item.quantity());
            } catch (ArithmeticException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tổng số lượng sản phẩm quá lớn");
            }
            if (quantity > maxQuantityPerProduct) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Mỗi sản phẩm chỉ được đặt tối đa " + maxQuantityPerProduct + " đơn vị trong một đơn hàng");
            }
            productQuantities.put(item.productId(), quantity);
        }

        CheckoutRequest checkoutRequest = checkoutRequests.reserve(user.getUserId(), idempotencyKey, request);
        if (checkoutRequest.getOrderId() != null) {
            CustomerOrder existing = orderRepository.findForUpdate(checkoutRequest.getOrderId()).orElseThrow();
            return response(existing);
        }

        List<PreparedOrderItem> preparedItems =
                new ArrayList<>();

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (Map.Entry<Long, Integer> entry
                : productQuantities.entrySet()) {

            Long productId = entry.getKey();
            Integer quantity = entry.getValue();

            Product product = productRepository
                    .findByIdForUpdate(productId)
                    .orElseThrow(() ->
                            new ResponseStatusException(
                                    HttpStatus.BAD_REQUEST,
                                    "Không tìm thấy sản phẩm ID: "
                                            + productId
                            )
                    );

            if (!product.isActive()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Sản phẩm " + product.getProductName() + " đã ngừng bán");
            }

            if (product.getPrice().compareTo(expectedPrices.get(productId)) != 0)
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Giá sản phẩm " + product.getProductName() + " đã thay đổi. Vui lòng cập nhật giỏ và xác nhận lại.");

            if (product.getStockQuantity() == null
                    || product.getStockQuantity() < quantity) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Sản phẩm "
                                + product.getProductName()
                                + " không đủ số lượng tồn kho"
                );
            }

            BigDecimal subtotal = product
                    .getPrice()
                    .multiply(BigDecimal.valueOf(quantity));

            preparedItems.add(
                    new PreparedOrderItem(
                            product,
                            quantity,
                            subtotal
                    )
            );

            totalAmount = totalAmount.add(subtotal);
        }

        CustomerOrder order = new CustomerOrder();

        order.setUserId(user.getUserId());
        order.setCustomerName(request.customerName());
        order.setPhone(request.phone());
        order.setShippingAddress(
                request.shippingAddress()
        );
        order.setTotalAmount(totalAmount);
        order.setOrderStatus("PENDING");

        CustomerOrder savedOrder =
                orderRepository.save(order);

        List<OrderDetail> orderDetails =
                new ArrayList<>();

        List<Product> updatedProducts =
                new ArrayList<>();

        for (PreparedOrderItem item : preparedItems) {

            Product product = item.product();

            OrderDetail detail = new OrderDetail();

            detail.setOrderId(savedOrder.getOrderId());
            detail.setProductId(product.getProductId());
            detail.setProductName(product.getProductName());
            detail.setImageUrl(product.getImageUrl());
            detail.setQuantity(item.quantity());
            detail.setUnitPrice(product.getPrice());
            detail.setSubtotal(item.subtotal());

            orderDetails.add(detail);

            product.setStockQuantity(
                    product.getStockQuantity()
                            - item.quantity()
            );

            updatedProducts.add(product);
        }

        orderDetailRepository.saveAll(orderDetails);
        productRepository.saveAll(updatedProducts);
        checkoutRequest.setOrderId(savedOrder.getOrderId());

        // Commit each PURCHASE outbox entry with the order; the publisher sends it after commit.
        for (PreparedOrderItem item : preparedItems) {

            UserBehaviorEvent event =
                    new UserBehaviorEvent(
                            savedOrder.getUserId(),
                            item.product().getProductId(),
                            "PURCHASE",
                            item.quantity(),
                            LocalDateTime.now().toString(), UUID.randomUUID().toString(), savedOrder.getOrderId()
                    );

            eventOutbox.enqueue(event);
        }

        return response(savedOrder);
    }

    private static OrderResponse response(CustomerOrder order) {
        return new OrderResponse(order.getOrderId(), order.getUserId(), order.getTotalAmount(), order.getOrderStatus(), order.getCreatedAt());
    }

    private record PreparedOrderItem(
            Product product,
            Integer quantity,
            BigDecimal subtotal
    ) {
    }
}
