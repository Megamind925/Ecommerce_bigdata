package com.example.ecommerce;

import com.example.ecommerce.controller.ProductController;
import com.example.ecommerce.controller.ProductExceptionHandler;
import com.example.ecommerce.entity.AuthToken;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.entity.UserRole;
import com.example.ecommerce.repository.AuthTokenRepository;
import com.example.ecommerce.repository.ProductRepository;
import com.example.ecommerce.repository.ProductStatisticRepository;
import com.example.ecommerce.repository.UserRepository;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.ProductService;
import com.example.ecommerce.service.CatalogService;
import com.example.ecommerce.dto.ProductCatalogSelection;
import com.example.ecommerce.dto.ProductRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProductManagementTests {
    private static final String BODY = """
            {
              "productName": " New product ",
              "categoryId": 2,
              "brand": " Test brand ",
              "price": "10000.50",
              "stockQuantity": 8,
              "description": " Product description ",
              "imageUrl": "/images/products/asus-vivobook-15.jpg",
              "expectedStockQuantity": 5
            }
            """;
    private MockMvc mvc;
    private ProductRepository products;
    private Product product;

    @BeforeEach
    void setUp() {
        Map<String, AuthToken> sessions = Map.of(
                "admin", session(UserRole.ADMIN, true, false),
                "customer", session(UserRole.CUSTOMER, true, false),
                "inactive", session(UserRole.ADMIN, false, false),
                "expired", session(UserRole.ADMIN, true, true));
        AuthTokenRepository tokens = mock(AuthTokenRepository.class);
        when(tokens.findByToken(anyString())).thenAnswer(invocation ->
                Optional.ofNullable(sessions.get(invocation.getArgument(0, String.class))));
        AuthService auth = new AuthService(mock(UserRepository.class), tokens, mock(PasswordEncoder.class));
        products = mock(ProductRepository.class);
        product = new Product();
        product.setProductId(1001L);
        product.setProductName("Original name");
        product.setPrice(new BigDecimal("9000.00"));
        product.setStockQuantity(5);
        product.setActive(true);
        when(products.findByIdForUpdate(1001L)).thenReturn(Optional.of(product));
        when(products.findByProductIdAndActiveTrue(1001L)).thenAnswer(invocation ->
                product.isActive() ? Optional.of(product) : Optional.empty());
        when(products.findByActiveTrue()).thenAnswer(invocation -> product.isActive() ? List.of(product) : List.of());
        when(products.save(any(Product.class))).thenAnswer(invocation -> {
            Product saved = invocation.getArgument(0);
            if (saved.getProductId() == null) saved.setProductId(1002L);
            return saved;
        });
        CatalogService catalog = mock(CatalogService.class);
        when(catalog.resolveSelection(any())).thenAnswer(invocation -> {
            ProductRequest request = invocation.getArgument(0);
            return new ProductCatalogSelection(request.categoryId(), null, request.brand() == null ? null : request.brand().trim());
        });
        mvc = MockMvcBuilders.standaloneSetup(new ProductController(new ProductService(
                products, auth, mock(ProductStatisticRepository.class), catalog),
                mock(com.example.ecommerce.service.RecommendationService.class)))
                .setControllerAdvice(new ProductExceptionHandler()).build();
    }

    @ParameterizedTest
    @MethodSource("deniedMutations")
    void mutationsRequireAnActiveAdmin(String operation, String header, int expectedStatus) throws Exception {
        MockHttpServletRequestBuilder request = mutation(operation);
        if (header != null) request.header(HttpHeaders.AUTHORIZATION, header);
        mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().is(expectedStatus));
        verifyNoInteractions(products);
    }

    @Test
    void createNormalizesFieldsAndReturnsTheNewActiveProduct() throws Exception {
        mvc.perform(post("/api/products").header(HttpHeaders.AUTHORIZATION, "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId").value(1002))
                .andExpect(jsonPath("$.productName").value("New product"))
                .andExpect(jsonPath("$.brand").value("Test brand"))
                .andExpect(jsonPath("$.description").value("Product description"))
                .andExpect(jsonPath("$.stockQuantity").value(8))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void creatingDoesNotRequireOptionalFieldsOrAStockSnapshot() throws Exception {
        mvc.perform(post("/api/products").header(HttpHeaders.AUTHORIZATION, "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"productName":"Minimal product","price":25,"stockQuantity":0}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.stockQuantity").value(0))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void editUpdatesTheLockedProductWithMatchingStock() throws Exception {
        mvc.perform(adminEdit(BODY)).andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(1001))
                .andExpect(jsonPath("$.stockQuantity").value(8))
                .andExpect(jsonPath("$.productName").value("New product"));
        verify(products).findByIdForUpdate(1001L);
        verify(products).save(product);
    }

    @Test
    void staleEditCannotRestoreInventoryConsumedByAnOrder() throws Exception {
        product.setStockQuantity(3);
        mvc.perform(adminEdit(BODY)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Tồn kho đã thay đổi. Vui lòng tải lại sản phẩm trước khi lưu."));
        assertEquals(3, product.getStockQuantity());
        assertEquals("Original name", product.getProductName());
        verify(products, never()).save(any());
    }

    @Test
    void editingRequiresTheStockSnapshotEvenForLegacyClients() throws Exception {
        mvc.perform(adminEdit(BODY.replace("\"expectedStockQuantity\": 5", "\"expectedStockQuantity\": null")))
                .andExpect(status().isBadRequest());
        verify(products, never()).save(any());
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void invalidProductFieldsAreReportedWithoutSaving(String operation, String field, String body) throws Exception {
        mvc.perform(mutation(operation).header(HttpHeaders.AUTHORIZATION, "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors." + field).exists());
        verifyNoInteractions(products);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.5", "2147483648"})
    void fractionalAndOverflowingStockAreRejected(String value) throws Exception {
        mvc.perform(adminEdit(BODY.replace("\"stockQuantity\": 8", "\"stockQuantity\": " + value)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(products);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.5", "-1", "2147483648"})
    void theStockSnapshotMustAlsoBeAnIntegerWithinRange(String value) throws Exception {
        mvc.perform(adminEdit(BODY.replace("\"expectedStockQuantity\": 5", "\"expectedStockQuantity\": " + value)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.expectedStockQuantity").exists());
        verifyNoInteractions(products);
    }

    @Test
    void deleteHidesTheProductWithoutPhysicallyDeletingIt() throws Exception {
        mvc.perform(delete("/api/products/1001").header(HttpHeaders.AUTHORIZATION, "Bearer admin"))
                .andExpect(status().isNoContent());
        assertFalse(product.isActive());
        assertEquals(5, product.getStockQuantity());
        verify(products).save(product);
        verify(products, never()).delete(any(Product.class));
        verify(products, never()).deleteById(anyLong());
        mvc.perform(get("/api/products")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/products/1001")).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "DELETE"})
    void alreadyDeletedProductsCannotBeMutated(String operation) throws Exception {
        product.setActive(false);
        mvc.perform(mutation(operation).header(HttpHeaders.AUTHORIZATION, "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest());
        verify(products, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "DELETE"})
    void missingProductsReturn404(String operation) throws Exception {
        when(products.findByIdForUpdate(1001L)).thenReturn(Optional.empty());
        mvc.perform(mutation(operation).header(HttpHeaders.AUTHORIZATION, "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void busyInventoryReturnsARetryableConflict() throws Exception {
        when(products.findByIdForUpdate(1001L)).thenThrow(new CannotAcquireLockException("Test lock contention"));
        mvc.perform(adminEdit(BODY)).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").exists());
        verify(products, never()).save(any());
    }

    private static Stream<Arguments> deniedMutations() {
        return Stream.of("POST", "PUT", "DELETE").flatMap(operation -> Stream.of(
                Arguments.of(operation, null, 401), Arguments.of(operation, "", 401),
                Arguments.of(operation, "Basic invalid", 401), Arguments.of(operation, "Bearer unknown", 401),
                Arguments.of(operation, "Bearer expired", 401), Arguments.of(operation, "Bearer inactive", 403),
                Arguments.of(operation, "Bearer customer", 403)));
    }

    private static Stream<Arguments> invalidBodies() {
        Map<String, String[]> invalid = Map.ofEntries(
                Map.entry("productName", new String[]{"\" New product \"", "\" \""}),
                Map.entry("brand", new String[]{"\" Test brand \"", "\"" + "x".repeat(256) + "\""}),
                Map.entry("price", new String[]{"\"10000.50\"", "0"}),
                Map.entry("stockQuantity", new String[]{"8", "-1"}),
                Map.entry("categoryId", new String[]{"2", "-1"}),
                Map.entry("imageUrl", new String[]{"\"/images/products/asus-vivobook-15.jpg\"", "\"javascript:alert(1)\""}),
                Map.entry("description", new String[]{"\" Product description \"", "\"" + "x".repeat(16001) + "\""}));
        return Stream.of("POST", "PUT").flatMap(operation -> Stream.concat(
                invalid.entrySet().stream().map(entry -> Arguments.of(operation, entry.getKey(),
                        BODY.replace("\"" + entry.getKey() + "\": " + entry.getValue()[0],
                                "\"" + entry.getKey() + "\": " + entry.getValue()[1]))),
                Stream.of(Arguments.of(operation, "price", BODY.replace("\"10000.50\"", "\"10000.555\"")),
                        Arguments.of(operation, "imageUrl", BODY.replace("/images/products/asus-vivobook-15.jpg", "//example.test/image.jpg")))));
    }

    private static MockHttpServletRequestBuilder mutation(String operation) {
        return switch (operation) {
            case "POST" -> post("/api/products");
            case "PUT" -> put("/api/products/1001");
            default -> delete("/api/products/1001");
        };
    }

    private static MockHttpServletRequestBuilder adminEdit(String body) {
        return put("/api/products/1001").header(HttpHeaders.AUTHORIZATION, "Bearer admin")
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static AuthToken session(UserRole role, boolean active, boolean expired) {
        User user = new User();
        user.setRole(role);
        user.setActive(active);
        AuthToken token = new AuthToken();
        token.setUser(user);
        token.setExpiresAt(expired ? LocalDateTime.now().minusHours(1) : LocalDateTime.now().plusHours(1));
        return token;
    }
}
