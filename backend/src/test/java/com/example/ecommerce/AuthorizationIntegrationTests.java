package com.example.ecommerce;

import com.example.ecommerce.controller.AuthController;
import com.example.ecommerce.controller.BigDataController;
import com.example.ecommerce.controller.OrderController;
import com.example.ecommerce.controller.OrderExceptionHandler;
import com.example.ecommerce.controller.StatisticController;
import com.example.ecommerce.dto.UserBehaviorEvent;
import com.example.ecommerce.entity.AuthToken;
import com.example.ecommerce.entity.CustomerOrder;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.entity.UserRole;
import com.example.ecommerce.repository.AuthTokenRepository;
import com.example.ecommerce.repository.CustomerOrderRepository;
import com.example.ecommerce.repository.OrderDetailRepository;
import com.example.ecommerce.repository.ProductRepository;
import com.example.ecommerce.repository.UserRepository;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.BigDataAnalyticsService;
import com.example.ecommerce.service.EventOutboxService;
import com.example.ecommerce.service.CheckoutRequestService;
import com.example.ecommerce.service.OrderManagementService;
import com.example.ecommerce.entity.CheckoutRequest;
import com.example.ecommerce.service.OrderService;
import com.example.ecommerce.service.ProductStatisticService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthorizationIntegrationTests {

    private static final List<String> STATISTICS_PATHS = List.of(
            "/api/statistics/products",
            "/api/bigdata/overview",
            "/api/bigdata/events",
            "/api/bigdata/funnel",
            "/api/bigdata/top-brands",
            "/api/bigdata/top-categories",
            "/api/bigdata/top-products"
    );

    private static final String ORDER_BODY = """
            {
              "customerName": "Test Customer",
              "phone": "0900000000",
              "shippingAddress": "Test address",
              "items": [{"productId": 1001, "quantity": 1, "expectedUnitPrice":10000}]
            }
            """;

    private MockMvc mvc;
    private CustomerOrderRepository orderRepository;
    private OrderDetailRepository orderDetailRepository;
    private ProductRepository productRepository;
    private EventOutboxService kafkaEventProducer;
    private ProductStatisticService statisticService;
    private BigDataAnalyticsService bigDataService;
    private Map<String, AuthToken> sessions;

    @BeforeEach
    void setUp() {
        User customer = user(42L, UserRole.CUSTOMER, true);
        customer.setFullName("Test Customer");
        customer.setEmail("checkout@example.test");
        customer.setPhone("0900000000");
        customer.setAddress("Test address");
        customer.setPasswordHash("test-password-hash");
        sessions = Map.of(
                "customer-session", session(customer, LocalDateTime.now().plusHours(1)),
                "admin-session", session(user(7L, UserRole.ADMIN, true), LocalDateTime.now().plusHours(1)),
                "expired-session", session(customer, LocalDateTime.now().minusHours(1)),
                "inactive-session", session(user(43L, UserRole.ADMIN, false), LocalDateTime.now().plusHours(1))
        );
        AuthTokenRepository tokenRepository = mock(AuthTokenRepository.class);
        when(tokenRepository.findByToken(anyString())).thenAnswer(invocation ->
                Optional.ofNullable(sessions.get(invocation.getArgument(0, String.class))));
        when(tokenRepository.saveAndFlush(any(AuthToken.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UserRepository userRepository = mock(UserRepository.class);
        when(userRepository.findByEmailIgnoreCase(customer.getEmail())).thenReturn(Optional.of(customer));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "userId", 42L);
            return user;
        });
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(passwordEncoder.matches("test-password", "test-password-hash")).thenReturn(true);
        when(passwordEncoder.encode(anyString())).thenReturn("test-password-hash");
        AuthService authService = new AuthService(
                userRepository, tokenRepository, passwordEncoder);

        orderRepository = mock(CustomerOrderRepository.class);
        orderDetailRepository = mock(OrderDetailRepository.class);
        productRepository = mock(ProductRepository.class);
        kafkaEventProducer = mock(EventOutboxService.class);
        statisticService = mock(ProductStatisticService.class);
        bigDataService = mock(BigDataAnalyticsService.class);

        Product product = new Product();
        product.setProductId(1001L);
        product.setProductName("Test product");
        product.setPrice(new BigDecimal("10000.00"));
        product.setStockQuantity(5);
        product.setActive(true);
        when(productRepository.findByIdForUpdate(1001L)).thenReturn(Optional.of(product));
        when(orderRepository.save(any(CustomerOrder.class))).thenAnswer(invocation -> {
            CustomerOrder order = invocation.getArgument(0);
            ReflectionTestUtils.setField(order, "orderId", 123L);
            order.beforeInsert();
            return order;
        });

        CheckoutRequestService checkout = mock(CheckoutRequestService.class);
        when(checkout.reserve(any(), any(), any())).thenReturn(new CheckoutRequest());
        OrderService orderService = new OrderService(
                orderRepository, orderDetailRepository, productRepository, authService, kafkaEventProducer, checkout, 1000);
        mvc = MockMvcBuilders.standaloneSetup(
                new AuthController(authService),
                new OrderController(orderService, mock(OrderManagementService.class)),
                new StatisticController(statisticService, authService),
                new BigDataController(bigDataService, authService)
        ).setControllerAdvice(new OrderExceptionHandler()).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/auth/login", "/api/auth/register"})
    void authenticationReturnsSavedContactInformationForCheckout(String path) throws Exception {
        String body = path.endsWith("register") ? """
                {
                  "email": "checkout@example.test",
                  "password": "test-password",
                  "fullName": " Test Customer ",
                  "phone": " 0900000000 ",
                  "address": " Test address "
                }
                """ : """
                {"email": "checkout@example.test", "password": "test-password"}
                """;
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(path.endsWith("register") ? 201 : 200))
                .andExpect(jsonPath("$.fullName").value("Test Customer"))
                .andExpect(jsonPath("$.phone").value("0900000000"))
                .andExpect(jsonPath("$.address").value("Test address"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @ParameterizedTest
    @MethodSource("deniedOrderRequests")
    void rejectsUnauthorizedOrdersBeforeChangingData(String header, int expectedStatus) throws Exception {
        mvc.perform(withAuthorization(post("/api/orders"), header)
                        .contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().is(expectedStatus));

        verifyNoInteractions(orderRepository, orderDetailRepository, productRepository, kafkaEventProducer);
    }

    @ParameterizedTest
    @ValueSource(strings = {"customer-session", "admin-session"})
    void createsOrdersForTheAuthenticatedUserWithoutClientUserId(String token) throws Exception {
        long expectedUserId = sessions.get(token).getUser().getUserId();
        mvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(expectedUserId))
                .andExpect(jsonPath("$.orderId").value(123));

        assertOrderAndEventOwner(expectedUserId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"9999", "\"not-a-user-id\""})
    void ignoresForgedLegacyUserIdInOrderBody(String suppliedUserId) throws Exception {
        String forgedBody = ORDER_BODY.replace("\"customerName\"",
                "\"userId\":" + suppliedUserId + ",\"customerName\"");
        mvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer customer-session")
                        .contentType(MediaType.APPLICATION_JSON).content(forgedBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(42));

        assertOrderAndEventOwner(42L);
    }

    @ParameterizedTest
    @MethodSource("deniedStatisticsRequests")
    void rejectsUnauthorizedStatisticsBeforeReadingData(
            String path, String header, int expectedStatus
    ) throws Exception {
        mvc.perform(withAuthorization(get(path), header))
                .andExpect(status().is(expectedStatus));

        verifyNoInteractions(statisticService, bigDataService);
    }

    @ParameterizedTest
    @MethodSource("statisticsPaths")
    void allowsAdministratorsToReadEveryStatisticsEndpoint(String path) throws Exception {
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer admin-session"))
                .andExpect(status().isOk());
    }

    private void assertOrderAndEventOwner(long expectedUserId) {
        ArgumentCaptor<CustomerOrder> order = ArgumentCaptor.forClass(CustomerOrder.class);
        verify(orderRepository).save(order.capture());
        assertEquals(expectedUserId, order.getValue().getUserId());

        ArgumentCaptor<UserBehaviorEvent> event = ArgumentCaptor.forClass(UserBehaviorEvent.class);
        verify(kafkaEventProducer).enqueue(event.capture());
        assertEquals(expectedUserId, event.getValue().userId());
        assertEquals("PURCHASE", event.getValue().eventType());
    }

    private static Stream<Arguments> deniedOrderRequests() {
        return authenticationFailures().map(failure -> Arguments.of(failure.header(), failure.status()));
    }

    private static Stream<Arguments> deniedStatisticsRequests() {
        return STATISTICS_PATHS.stream().flatMap(path -> Stream.concat(
                        authenticationFailures(), Stream.of(new Denial("Bearer customer-session", 403)))
                .map(failure -> Arguments.of(path, failure.header(), failure.status())));
    }

    private static Stream<String> statisticsPaths() {
        return STATISTICS_PATHS.stream();
    }

    private static Stream<Denial> authenticationFailures() {
        return Stream.of(
                new Denial(null, 401),
                new Denial("", 401),
                new Denial("Bearer ", 401),
                new Denial("Basic invalid", 401),
                new Denial("Bearer unknown-session", 401),
                new Denial("Bearer expired-session", 401),
                new Denial("Bearer inactive-session", 403)
        );
    }

    private static MockHttpServletRequestBuilder withAuthorization(
            MockHttpServletRequestBuilder request, String header
    ) {
        return header == null ? request : request.header(HttpHeaders.AUTHORIZATION, header);
    }

    private static User user(long id, UserRole role, boolean active) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", id);
        user.setRole(role);
        user.setActive(active);
        return user;
    }

    private static AuthToken session(User user, LocalDateTime expiresAt) {
        AuthToken token = new AuthToken();
        token.setUser(user);
        token.setExpiresAt(expiresAt);
        return token;
    }

    private record Denial(String header, int status) {
    }
}
