package com.example.ecommerce;

import com.example.ecommerce.controller.OrderController;
import com.example.ecommerce.controller.OrderExceptionHandler;
import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderItemRequest;
import com.example.ecommerce.dto.UserBehaviorEvent;
import com.example.ecommerce.entity.CustomerOrder;
import com.example.ecommerce.entity.OrderDetail;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.repository.CustomerOrderRepository;
import com.example.ecommerce.repository.OrderDetailRepository;
import com.example.ecommerce.repository.ProductRepository;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.EventOutboxService;
import com.example.ecommerce.service.CheckoutRequestService;
import com.example.ecommerce.service.OrderManagementService;
import com.example.ecommerce.entity.CheckoutRequest;
import com.example.ecommerce.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class OrderValidationTests {
    private MockMvc mvc;
    private Product product;
    private ProductRepository products;
    private CustomerOrderRepository orders;
    private OrderDetailRepository details;
    private EventOutboxService producer;
    private AuthService auth;

    @BeforeEach
    void setUp() {
        products = mock(ProductRepository.class);
        orders = mock(CustomerOrderRepository.class);
        details = mock(OrderDetailRepository.class);
        producer = mock(EventOutboxService.class);
        auth = mock(AuthService.class);
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", 42L);
        when(auth.authenticate("Bearer test-session")).thenReturn(user);
        product = product(1001L);
        when(products.findByIdForUpdate(1001L)).thenReturn(Optional.of(product));
        when(orders.save(any(CustomerOrder.class))).thenAnswer(invocation -> {
            CustomerOrder order = invocation.getArgument(0);
            ReflectionTestUtils.setField(order, "orderId", 123L);
            order.beforeInsert();
            return order;
        });
        mvc = MockMvcBuilders.standaloneSetup(new OrderController(service(1000), mock(OrderManagementService.class)))
                .setMessageConverters(new JacksonJsonHttpMessageConverter(JsonMapper.builder()
                        .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT).build()))
                .setControllerAdvice(new OrderExceptionHandler()).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[]", "[null]", "[{\"productId\":null,\"quantity\":1}]",
            "[{\"productId\":0,\"quantity\":1}]", "[{\"productId\":-1,\"quantity\":1}]",
            "[{\"productId\":1001,\"quantity\":null}]", "[{\"productId\":1001,\"quantity\":0}]",
            "[{\"productId\":1001,\"quantity\":-1}]", "[{\"productId\":1001,\"quantity\":1001}]",
            "[{\"productId\":1001,\"quantity\":600},{\"productId\":1001,\"quantity\":500}]",
            "[{\"productId\":1001,\"quantity\":2147483647}]"
            , "[{\"productId\":1001,\"quantity\":1.9}]", "[{\"productId\":1001.9,\"quantity\":1}]"
    })
    void rejectsInvalidQuantitiesBeforeReadingStock(String items) throws Exception {
        mvc.perform(post("/api/orders").header("Authorization", "Bearer test-session").header("Idempotency-Key", "test-idempotency-key")
                        .contentType(MediaType.APPLICATION_JSON).content(body(items)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").isNotEmpty());
        verifyNoInteractions(products, orders, details, producer);
    }

    @Test
    void newOrdersArePaidByCashOnDelivery() {
        CustomerOrder order = new CustomerOrder();
        order.beforeInsert();
        assertEquals("COD", order.getPaymentMethod());
    }

    @Test
    void rejectsIntegerOverflowEvenWhenTheConfiguredLimitIsIncreased() {
        CreateOrderRequest request = new CreateOrderRequest("Test Customer", "0900000000", "Test address",
                List.of(new OrderItemRequest(1001L, Integer.MAX_VALUE, new BigDecimal("10000")), new OrderItemRequest(1001L, 1, new BigDecimal("10000"))));
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service(Integer.MAX_VALUE).createOrder(request, "Bearer test-session", "test-idempotency-key"));
        assertEquals(400, exception.getStatusCode().value());
        assertEquals("Tổng số lượng sản phẩm quá lớn", exception.getReason());
        verifyNoInteractions(products, orders, details, producer);
    }

    @Test
    void rejectsInactiveProducts() throws Exception {
        product.setActive(false);
        mvc.perform(post("/api/orders").header("Authorization", "Bearer test-session").header("Idempotency-Key", "test-idempotency-key")
                        .contentType(MediaType.APPLICATION_JSON).content(body("[{\"productId\":1001,\"quantity\":1}]")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("ngừng bán")));
        assertEquals(5, product.getStockQuantity());
        verifyNoInteractions(orders, details, producer);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void rejectsUnavailableStock(int stock) throws Exception {
        product.setStockQuantity(stock);
        mvc.perform(post("/api/orders").header("Authorization", "Bearer test-session").header("Idempotency-Key", "test-idempotency-key")
                        .contentType(MediaType.APPLICATION_JSON).content(body("[{\"productId\":1001,\"quantity\":1}]")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("tồn kho")));
        verifyNoInteractions(orders, details, producer);
    }

    @Test
    void combinesDuplicateLinesAndDeductsTheirTotalOnce() throws Exception {
        mvc.perform(post("/api/orders").header("Authorization", "Bearer test-session").header("Idempotency-Key", "test-idempotency-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("[{\"productId\":1001,\"quantity\":2},{\"productId\":1001,\"quantity\":3}]")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.totalAmount").value(50000));
        assertEquals(0, product.getStockQuantity());
        verify(products).findByIdForUpdate(1001L);
        ArgumentCaptor<UserBehaviorEvent> event = ArgumentCaptor.forClass(UserBehaviorEvent.class);
        verify(producer).enqueue(event.capture());
        assertEquals(5, event.getValue().quantity());
        verify(details).saveAll(argThat(rows -> {
            List<OrderDetail> saved = (List<OrderDetail>) rows;
            return saved.size() == 1 && saved.get(0).getQuantity() == 5;
        }));
    }

    @Test
    void acceptsTheConfiguredQuantityLimit() throws Exception {
        product.setStockQuantity(1000);
        mvc.perform(post("/api/orders").header("Authorization", "Bearer test-session").header("Idempotency-Key", "test-idempotency-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("[{\"productId\":1001,\"quantity\":600},{\"productId\":1001,\"quantity\":400}]")))
                .andExpect(status().isCreated());
        assertEquals(0, product.getStockQuantity());
    }

    @Test
    void locksProductsInTheSameOrderForReversedCartItems() throws Exception {
        when(products.findByIdForUpdate(1002L)).thenReturn(Optional.of(product(1002L)));
        mvc.perform(post("/api/orders").header("Authorization", "Bearer test-session").header("Idempotency-Key", "test-idempotency-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("[{\"productId\":1002,\"quantity\":1},{\"productId\":1001,\"quantity\":1}]")))
                .andExpect(status().isCreated());
        var lockOrder = inOrder(products);
        lockOrder.verify(products).findByIdForUpdate(1001L);
        lockOrder.verify(products).findByIdForUpdate(1002L);
    }

    @Test
    void returnsAnActionableMessageWhenTheDatabaseCannotAcquireTheLock() throws Exception {
        when(products.findByIdForUpdate(1001L)).thenThrow(new CannotAcquireLockException("Test contention"));
        mvc.perform(post("/api/orders").header("Authorization", "Bearer test-session").header("Idempotency-Key", "test-idempotency-key")
                        .contentType(MediaType.APPLICATION_JSON).content(body("[{\"productId\":1001,\"quantity\":1}]")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("Vui lòng thử đặt hàng lại")));
        verifyNoInteractions(orders, details, producer);
    }

    private OrderService service(int limit) {
        CheckoutRequestService checkout = mock(CheckoutRequestService.class);
        when(checkout.reserve(any(), any(), any())).thenReturn(new CheckoutRequest());
        return new OrderService(orders, details, products, auth, producer, checkout, limit);
    }

    private static Product product(long id) {
        Product product = new Product();
        product.setProductId(id);
        product.setProductName("Test product");
        product.setPrice(new BigDecimal("10000.00"));
        product.setStockQuantity(5);
        product.setActive(true);
        return product;
    }

    private static String body(String items) {
        return """
                {"customerName":"Test Customer","phone":"0900000000","shippingAddress":"Test address","items":%s}
                """.formatted(items.replace("\"productId\":", "\"expectedUnitPrice\":10000,\"productId\":"));
    }
}
