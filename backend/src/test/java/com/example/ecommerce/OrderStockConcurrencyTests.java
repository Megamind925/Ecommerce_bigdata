package com.example.ecommerce;

import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderItemRequest;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.entity.UserRole;
import com.example.ecommerce.repository.CustomerOrderRepository;
import com.example.ecommerce.repository.OrderDetailRepository;
import com.example.ecommerce.repository.ProductRepository;
import com.example.ecommerce.repository.UserRepository;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.EventOutboxService;
import com.example.ecommerce.service.CheckoutRequestService;
import com.example.ecommerce.service.OrderManagementService;
import com.example.ecommerce.entity.CheckoutRequest;
import com.example.ecommerce.service.CatalogService;
import com.example.ecommerce.service.OutboxDispatchService;
import com.example.ecommerce.service.KafkaEventProducer;
import com.example.ecommerce.config.CatalogInitializer;
import com.example.ecommerce.dto.*;
import com.example.ecommerce.repository.*;
import com.example.ecommerce.entity.CatalogEntry;
import com.example.ecommerce.entity.EventOutbox;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import com.example.ecommerce.service.OrderService;
import com.example.ecommerce.service.ProductService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "STOCK_TEST_JDBC_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.admin.fail-fast=false",
        "spring.main.banner-mode=off",
        "app.events.publisher-enabled=false",
        "logging.level.root=WARN"
})
class OrderStockConcurrencyTests {
    @Autowired private OrderService service;
    @Autowired private ProductService productService;
    @Autowired private ProductRepository products;
    @Autowired private CustomerOrderRepository orders;
    @Autowired private OrderDetailRepository details;
    @Autowired private UserRepository users;
    @Autowired private AuthTokenRepository profileTokens;
    @Autowired private PlatformTransactionManager transactions;
    @MockitoBean private AuthService auth;
    @Autowired private EventOutboxRepository eventRows;
    @Autowired private CheckoutRequestRepository requests;
    @Autowired private OrderManagementService management;
    @Autowired private CatalogService catalog;
    @Autowired private CatalogEntryRepository catalogRows;
    @Autowired private CatalogInitializer initializer;
    @Autowired private EventOutboxService outbox;
    @Autowired private OutboxDispatchService dispatcher;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private tools.jackson.databind.json.JsonMapper mapper;
    @MockitoBean private KafkaEventProducer producer;

    private Product product;
    private User user;

    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry registry) {
        String url = System.getenv("STOCK_TEST_JDBC_URL");
        if (url == null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/ecommerce_stock_test(?:\\?.*)?")) {
            throw new IllegalStateException("Stock tests require the dedicated ecommerce_stock_test database on loopback");
        }
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "stock_test");
        registry.add("spring.datasource.password", () -> "stock-test-only");
    }

    @BeforeEach
    void setUp() {
        eventRows.deleteAll();
        requests.deleteAll();
        details.deleteAll();
        orders.deleteAll();
        products.deleteAll();
        profileTokens.deleteAll();
        users.deleteAll();
        user = new User();
        user.setFullName("Stock test customer");
        user.setEmail("stock@example.test");
        user.setRole(UserRole.CUSTOMER);
        user.setActive(true);
        user = users.saveAndFlush(user);
        when(auth.authenticate(anyString())).thenReturn(user);
        product = saveProduct(1);
    }

    @RepeatedTest(5)
    void onlyOneBuyerCanPurchaseTheLastItem() throws Exception {
        assertCompetingOrders(request(product.getProductId()), request(product.getProductId()));
        assertEquals(0, products.findById(product.getProductId()).orElseThrow().getStockQuantity());
        assertEquals(1, orders.count());
        assertEquals(1, details.count());
        assertEquals(1, eventRows.count());
        verifyNoInteractions(producer);
    }

    @Test
    void reversedMultiProductOrdersDoNotOversellOrPartiallyDeductStock() throws Exception {
        Product other = saveProduct(1);
        assertCompetingOrders(request(product.getProductId(), other.getProductId()),
                request(other.getProductId(), product.getProductId()));
        assertEquals(0, products.findById(product.getProductId()).orElseThrow().getStockQuantity());
        assertEquals(0, products.findById(other.getProductId()).orElseThrow().getStockQuantity());
        assertEquals(1, orders.count());
        assertEquals(2, details.count());
        assertEquals(2, eventRows.count());
        verifyNoInteractions(producer);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void orderAndSoftDeleteReadCommittedStockAfterWaitingForAnExistingLock(boolean softDelete) throws Exception {
        if (softDelete) user.setRole(UserRole.ADMIN);
        var executor = Executors.newFixedThreadPool(2);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            var holder = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                Product lockedProduct = products.findByIdForUpdate(product.getProductId()).orElseThrow();
                locked.countDown();
                await(release);
                lockedProduct.setStockQuantity(0);
                products.saveAndFlush(lockedProduct);
            }));
            assertTrue(locked.await(5, TimeUnit.SECONDS));
            CountDownLatch buyerStarted = new CountDownLatch(1);
            when(auth.authenticate(anyString())).thenAnswer(invocation -> {
                buyerStarted.countDown();
                return user;
            });
            var buyer = executor.submit(() -> {
                if (softDelete) {
                    productService.deleteProduct(product.getProductId(), "Bearer isolated-stock-test");
                    return 204;
                }
                return attempt(request(product.getProductId()));
            });
            assertTrue(buyerStarted.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> buyer.get(250, TimeUnit.MILLISECONDS));
            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
            assertEquals(softDelete ? 204 : 409, buyer.get(10, TimeUnit.SECONDS));
            assertEquals(0, orders.count());
            assertEquals(0, details.count());
            assertEquals(0, products.findById(product.getProductId()).orElseThrow().getStockQuantity());
            assertEquals(!softDelete, products.findById(product.getProductId()).orElseThrow().isActive());
            verifyNoInteractions(producer);
        } finally {
            release.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    @Test
    void unavailableItemRejectsTheWholeOrderWithoutChangingOtherStock() {
        Product unavailable = saveProduct(0);
        assertEquals(409, attempt(request(product.getProductId(), unavailable.getProductId())));
        assertEquals(1, products.findById(product.getProductId()).orElseThrow().getStockQuantity());
        assertEquals(0, orders.count());
        assertEquals(0, details.count());
        verifyNoInteractions(producer);
    }


    @Test
    void parallelRetriesCreateExactlyOneOrderAndOneOutboxEvent() throws Exception {
        String key = java.util.UUID.randomUUID().toString();
        var executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var left = executor.submit(() -> { await(start); return service.createOrder(request(product.getProductId()), "test", key); });
            var right = executor.submit(() -> { await(start); return service.createOrder(request(product.getProductId()), "test", key); });
            start.countDown();
            assertEquals(left.get(15,TimeUnit.SECONDS).orderId(), right.get(15,TimeUnit.SECONDS).orderId());
            assertEquals(1, orders.count()); assertEquals(1, eventRows.count()); assertEquals(1, requests.count());
            assertEquals(0, products.findById(product.getProductId()).orElseThrow().getStockQuantity());
            verifyNoInteractions(producer);
        } finally { start.countDown(); executor.shutdownNow(); assertTrue(executor.awaitTermination(10,TimeUnit.SECONDS)); }
    }

    @Test
    void idempotencyKeyCannotBeReusedWithChangedPayload() {
        String key = java.util.UUID.randomUUID().toString();
        service.createOrder(request(product.getProductId()), "test", key);
        var changed = new CreateOrderRequest("Other recipient", "0900000000", "Test address", request(product.getProductId()).items());
        assertStatus(409, () -> service.createOrder(changed, "test", key));
        assertEquals(1, orders.count()); assertEquals(1, eventRows.count());
    }

    @Test
    void changedPriceAndUnavailableStockRollBackReservationAndAllWrites() {
        var wrongPrice = new CreateOrderRequest("Customer", "0900000000", "Address",
                List.of(new OrderItemRequest(product.getProductId(), 1, new BigDecimal("9999"))));
        assertStatus(409, () -> service.createOrder(wrongPrice, "test", java.util.UUID.randomUUID().toString()));
        assertEquals(0, orders.count()); assertEquals(0, eventRows.count()); assertEquals(0, requests.count());
        assertEquals(1, products.findById(product.getProductId()).orElseThrow().getStockQuantity());
        Product unavailable = saveProduct(0);
        assertEquals(409, attempt(request(product.getProductId(), unavailable.getProductId())));
        assertEquals(0, requests.count()); assertEquals(0, eventRows.count());
    }

    @Test
    void cancellationFromTwoRequestsRestocksExactlyOnce() throws Exception {
        Long id = service.createOrder(request(product.getProductId()), "test", java.util.UUID.randomUUID().toString()).orderId();
        var executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var change = new ChangeOrderStatusRequest("CANCELLED","PENDING");
            var left = executor.submit(() -> { await(start); return management.change(id, change, "test"); });
            var right = executor.submit(() -> { await(start); return management.change(id, change, "test"); });
            start.countDown();
            assertEquals("CANCELLED", left.get(15,TimeUnit.SECONDS).orderStatus());
            assertEquals("CANCELLED", right.get(15,TimeUnit.SECONDS).orderStatus());
            assertEquals(1, products.findById(product.getProductId()).orElseThrow().getStockQuantity());
            assertEquals(2, eventRows.count());
            assertEquals(1, eventRows.findAll().stream().filter(e -> e.getEventType().equals("ORDER_CANCELLED")).count());
        } finally { start.countDown(); executor.shutdownNow(); assertTrue(executor.awaitTermination(10,TimeUnit.SECONDS)); }
    }

    @Test
    void failedCancellationRollsBackRestockStatusAndCancellationEvents() {
        Product other = saveProduct(1);
        Long id = service.createOrder(request(product.getProductId(), other.getProductId()), "test", java.util.UUID.randomUUID().toString()).orderId();
        other = products.findById(other.getProductId()).orElseThrow();
        other.setStockQuantity(Integer.MAX_VALUE); products.saveAndFlush(other);
        assertStatus(409, () -> management.change(id,new ChangeOrderStatusRequest("CANCELLED","PENDING"),"test"));
        assertEquals(0, products.findById(product.getProductId()).orElseThrow().getStockQuantity());
        assertEquals("PENDING", orders.findById(id).orElseThrow().getOrderStatus());
        assertEquals(2, eventRows.count());
    }

    @ParameterizedTest @ValueSource(strings={"", "short", "invalid key contains spaces"})
    void invalidCheckoutKeysAreRejectedBeforeMutation(String key) {
        assertStatus(400, () -> service.createOrder(request(product.getProductId()),"test",key));
        assertEquals(0,orders.count()); assertEquals(0,requests.count()); assertEquals(0,eventRows.count());
        assertEquals(1,products.findById(product.getProductId()).orElseThrow().getStockQuantity());
    }

    @Test
    void orderVisibilityTransitionsAndProductSnapshotsAreEnforced() {
        Long id = service.createOrder(request(product.getProductId()), "test", java.util.UUID.randomUUID().toString()).orderId();
        var other = new User(); org.springframework.test.util.ReflectionTestUtils.setField(other, "userId", user.getUserId()+100);
        other.setRole(UserRole.CUSTOMER); other.setActive(true);
        when(auth.authenticate("other")).thenReturn(other);
        assertStatus(404, () -> management.get(id,"other"));
        assertStatus(404, () -> management.change(id,new ChangeOrderStatusRequest("CANCELLED","PENDING"),"other"));
        assertEquals(0, management.list("other",false,"","",0,10).totalElements());
        assertStatus(403, () -> management.list("test",true,"","",0,10));
        assertStatus(403, () -> management.change(id,new ChangeOrderStatusRequest("CONFIRMED","PENDING"),"test"));
        user.setRole(UserRole.ADMIN);
        assertStatus(409, () -> management.change(id,new ChangeOrderStatusRequest("DELIVERED","PENDING"),"test"));
        management.change(id,new ChangeOrderStatusRequest("CONFIRMED","PENDING"),"test");
        assertStatus(409, () -> management.change(id,new ChangeOrderStatusRequest("SHIPPING","PENDING"),"test"));
        management.change(id,new ChangeOrderStatusRequest("SHIPPING","CONFIRMED"),"test");
        assertStatus(409, () -> management.change(id,new ChangeOrderStatusRequest("CANCELLED","SHIPPING"),"test"));
        management.change(id,new ChangeOrderStatusRequest("DELIVERED","SHIPPING"),"test");
        Product renamed = products.findById(product.getProductId()).orElseThrow();
        renamed.setProductName("Renamed after checkout"); products.saveAndFlush(renamed);
        assertEquals("Stock test product", management.get(id,"test").items().get(0).productName());
        assertEquals(1, management.list("test",true,"DELIVERED","#"+id,0,10).totalElements());
        assertEquals(0, products.findById(product.getProductId()).orElseThrow().getStockQuantity());
    }

    @Test
    void outboxWaitsForCommitThenRetriesKafkaFailuresAndAcknowledgesOnce() {
        String[] id = new String[1];
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            id[0] = outbox.enqueue(event(java.util.UUID.randomUUID().toString(), "VIEW"));
            assertEquals(1, eventRows.count()); verifyNoInteractions(producer);
            status.setRollbackOnly();
        });
        assertEquals(0, eventRows.count());
        String committed = outbox.enqueue(event(java.util.UUID.randomUUID().toString(), "VIEW"));
        when(producer.sendEvent(any())).thenReturn(java.util.concurrent.CompletableFuture.failedFuture(new RuntimeException("fixture broker unavailable")));
        assertFalse(dispatcher.dispatch(committed));
        EventOutbox failed = eventRows.findById(committed).orElseThrow();
        assertNull(failed.getPublishedAt()); assertEquals(1, failed.getAttempts());
        assertTrue(dispatcher.dispatch(committed)); verify(producer).sendEvent(any());
        jdbc.update("UPDATE event_outbox SET next_attempt_at=DATE_SUB(NOW(),INTERVAL 1 SECOND) WHERE event_id=?",committed);
        when(producer.sendEvent(any())).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(null));
        assertTrue(dispatcher.dispatch(committed)); assertNotNull(eventRows.findById(committed).orElseThrow().getPublishedAt());
        dispatcher.dispatch(committed); verify(producer,times(2)).sendEvent(any());
        outbox.enqueue(event(committed,"VIEW")); assertEquals(1,eventRows.count());
        assertStatus(409, () -> outbox.enqueue(event(committed,"ADD_TO_CART")));
    }

    @Test
    void catalogEnforcesPermissionsVersionsReferencesAndPreservesLegacyData() {
        String name = "Fixture " + java.util.UUID.randomUUID();
        assertStatus(403, () -> catalog.save("BRAND",null,new CatalogRequest(name,"box",true,null),"test"));
        user.setRole(UserRole.ADMIN);
        CatalogEntry brand = catalog.save("BRAND",null,new CatalogRequest(name,"box",true,null),"test");
        assertStatus(409, () -> catalog.save("BRAND",null,new CatalogRequest(name.toUpperCase(),"box",true,null),"test"));
        CatalogEntry updated = catalog.save("BRAND",brand.getId(),new CatalogRequest(name+" New","box",true,brand.getVersion()),"test");
        assertStatus(409, () -> catalog.save("BRAND",brand.getId(),new CatalogRequest(name+" stale","box",true,brand.getVersion()),"test"));
        product.setBrandId(brand.getId()); product.setBrand(updated.getName()); product.setCategoryId(1L); products.saveAndFlush(product);
        assertStatus(409, () -> catalog.archive("BRAND",brand.getId(),"test"));
        assertStatus(409, () -> catalog.archive("CATEGORY",1L,"test"));
        updated = catalog.save("BRAND",brand.getId(),new CatalogRequest(name+" final","box",true,updated.getVersion()),"test");
        assertEquals(updated.getName(),products.findById(product.getProductId()).orElseThrow().getBrand());
        assertEquals(1,products.findById(product.getProductId()).orElseThrow().getStockQuantity());
        CatalogEntry category = catalogRows.findById(1L).orElseThrow();
        CatalogEntry renamed = catalog.save("CATEGORY",1L,new CatalogRequest("Renamed fixture category","phone",true,category.getVersion()),"test");
        initializer.run(new DefaultApplicationArguments()); initializer.run(new DefaultApplicationArguments());
        assertEquals(renamed.getName(),catalogRows.findById(1L).orElseThrow().getName());
        product.setActive(false); products.saveAndFlush(product);
        CatalogEntry archived = catalog.archive("BRAND",brand.getId(),"test");
        assertFalse(archived.isActive());
        assertTrue(catalog.list("BRAND",false,null).stream().noneMatch(e -> e.getId().equals(brand.getId())));
    }

    @Test
    void configuredJacksonRejectsFractionalIntegers() {
        assertThrows(Exception.class, () -> mapper.readValue("{\"productId\":1,\"quantity\":1.9,\"expectedUnitPrice\":10000}", OrderItemRequest.class));
        assertThrows(Exception.class, () -> mapper.readValue("{\"productId\":1.9,\"quantity\":1,\"eventType\":\"VIEW\"}", EventRequest.class));
    }

    @ParameterizedTest @ValueSource(strings={"CUSTOMER","ADMIN"})
    void profileChangesPersistForTheSessionOwnerAndPreserveCredentialsAndOrders(String role) {
        user.setRole(UserRole.valueOf(role)); user.setPasswordHash("unchanged-profile-hash");
        user = users.saveAndFlush(user);
        Long orderId = service.createOrder(request(product.getProductId()),"test",java.util.UUID.randomUUID().toString()).orderId();
        User other = new User(); other.setFullName("Other customer"); other.setEmail("other-profile@example.test");
        other.setRole(UserRole.CUSTOMER); other.setActive(true); other = users.saveAndFlush(other);
        com.example.ecommerce.entity.AuthToken token = new com.example.ecommerce.entity.AuthToken();
        token.setToken("profile-fixture-token"); token.setUser(user); token.setExpiresAt(java.time.LocalDateTime.now().plusHours(1));
        profileTokens.saveAndFlush(token);
        AuthService profiles = new AuthService(users,profileTokens,mock(org.springframework.security.crypto.password.PasswordEncoder.class));
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        var update = new UpdateProfileRequest(" Updated profile customer ","0901234567"," New profile address ");
        var saved = transaction.execute(status -> profiles.updateCurrentUser(update,"Bearer profile-fixture-token"));
        assertNotNull(saved); assertEquals(user.getUserId(),saved.userId()); assertEquals("Updated profile customer",saved.fullName());
        assertEquals(saved,transaction.execute(status -> profiles.getCurrentUser("Bearer profile-fixture-token")));
        assertEquals(saved,transaction.execute(status -> profiles.updateCurrentUser(update,"Bearer profile-fixture-token")));
        User stored = users.findById(user.getUserId()).orElseThrow();
        assertEquals("0901234567",stored.getPhone()); assertEquals("New profile address",stored.getAddress());
        assertEquals("unchanged-profile-hash",stored.getPasswordHash()); assertEquals(role,stored.getRole().name());
        assertEquals("stock@example.test",stored.getEmail()); assertTrue(stored.isActive());
        assertEquals("Other customer",users.findById(other.getUserId()).orElseThrow().getFullName());
        assertEquals("Stock test customer",orders.findById(orderId).orElseThrow().getCustomerName());
    }

    @Test
    void initializerMigratesLegacyProductsWithADifferentCollation() {
        jdbc.execute("ALTER TABLE products CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
        try {
            product.setBrand("Legacy fixture brand"); product.setBrandId(null); product.setCategoryId(1L);
            products.saveAndFlush(product);
            initializer.run(new DefaultApplicationArguments());
            initializer.run(new DefaultApplicationArguments());
            Product migrated = products.findById(product.getProductId()).orElseThrow();
            assertNotNull(migrated.getBrandId());
            assertEquals("Legacy fixture brand",migrated.getBrand());
            assertEquals(1,migrated.getStockQuantity());
            assertEquals(1L,migrated.getCategoryId());
        } finally {
            jdbc.execute("ALTER TABLE products CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        }
    }

    private UserBehaviorEvent event(String id, String type) {
        return new UserBehaviorEvent(user.getUserId(),product.getProductId(),type,1,java.time.LocalDateTime.now().toString(),id,null);
    }
    private static void assertStatus(int expected, org.junit.jupiter.api.function.Executable action) {
        assertEquals(expected, assertThrows(ResponseStatusException.class, action).getStatusCode().value());
    }

    private void assertCompetingOrders(CreateOrderRequest first, CreateOrderRequest second) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var left = executor.submit(() -> { ready.countDown(); await(start); return attempt(first); });
            var right = executor.submit(() -> { ready.countDown(); await(start); return attempt(second); });
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            var results = List.of(left.get(10, TimeUnit.SECONDS), right.get(10, TimeUnit.SECONDS));
            assertEquals(1, results.stream().filter(status -> status == 201).count());
            assertEquals(1, results.stream().filter(status -> status == 409).count());
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private int attempt(CreateOrderRequest request) {
        try {
            service.createOrder(request, "Bearer isolated-stock-test", java.util.UUID.randomUUID().toString());
            return 201;
        } catch (ResponseStatusException exception) {
            return exception.getStatusCode().value();
        }
    }

    private Product saveProduct(int stock) {
        Product product = new Product();
        product.setProductName("Stock test product");
        product.setPrice(new BigDecimal("10000.00"));
        product.setStockQuantity(stock);
        product.setActive(true);
        return products.saveAndFlush(product);
    }

    private static CreateOrderRequest request(Long... productIds) {
        return new CreateOrderRequest("Stock test customer", "0900000000", "Test address",
                java.util.Arrays.stream(productIds).map(id -> new OrderItemRequest(id, 1, new BigDecimal("10000"))).toList());
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for stock test");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }
}
