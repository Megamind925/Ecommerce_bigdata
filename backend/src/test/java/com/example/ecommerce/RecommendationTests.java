package com.example.ecommerce;

import com.example.ecommerce.controller.RecommendationAdminController;
import com.example.ecommerce.controller.RecommendationController;
import com.example.ecommerce.dto.RecommendationStatusResponse;
import com.example.ecommerce.dto.FeaturedProductResponse;
import com.example.ecommerce.dto.RecommendationResponse;
import com.example.ecommerce.dto.RecommendedProductResponse;
import com.example.ecommerce.dto.SimilarProductResponse;
import com.example.ecommerce.entity.*;
import com.example.ecommerce.repository.*;
import com.example.ecommerce.service.AuthService;
import com.example.ecommerce.service.ProductService;
import com.example.ecommerce.service.RecommendationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RecommendationTests {

    static final LocalDateTime GENERATED = LocalDateTime.of(2026, 11, 2, 10, 0);

    UserRecommendationRepository userRecs;
    ProductRecommendationRepository productRecs;
    BigDataSimilarProductRepository samples;
    RecommendationRunRepository runs;
    ProductRepository products;
    CustomerOrderRepository orders;
    ProductService productService;
    AuthService auth;
    RecommendationService service;
    Map<Long, Product> catalog = new HashMap<>();

    @BeforeEach void setup() {
        userRecs = mock(UserRecommendationRepository.class);
        productRecs = mock(ProductRecommendationRepository.class);
        samples = mock(BigDataSimilarProductRepository.class);
        runs = mock(RecommendationRunRepository.class);
        products = mock(ProductRepository.class);
        orders = mock(CustomerOrderRepository.class);
        productService = mock(ProductService.class);
        auth = mock(AuthService.class);
        service = new RecommendationService(userRecs, productRecs, samples, runs, products, orders, productService, 90);
        for (long id = 1; id <= 30; id++) catalog.put(id, product(id, true, 10));
        when(products.findAllById(any())).thenAnswer(call -> {
            List<Product> found = new ArrayList<>();
            for (Object id : (Iterable<?>) call.getArgument(0)) if (catalog.containsKey(id)) found.add(catalog.get(id));
            return found;
        });
        when(orders.findPurchasedProductIds(anyLong())).thenReturn(Set.of());
        when(productService.popularProducts()).thenReturn(List.of());
    }

    static Product product(long id, boolean active, int stock) {
        Product p = new Product();
        p.setProductId(id); p.setProductName("P" + id); p.setCategoryId(1L); p.setBrand("B");
        p.setPrice(BigDecimal.TEN); p.setStockQuantity(stock); p.setActive(active);
        return p;
    }

    static FeaturedProductResponse featured(long id, int stock) {
        return new FeaturedProductResponse(id, "P" + id, 1L, "B", BigDecimal.TEN, stock, null, null, 0L, 0L, 0L, 0L, 0L);
    }

    void alsFor(long userId, long... productIds) {
        List<UserRecommendation> rows = new ArrayList<>();
        for (int i = 0; i < productIds.length; i++) {
            UserRecommendation r = new UserRecommendation();
            r.setUserId(userId); r.setRankNo(i + 1); r.setProductId(productIds[i]);
            r.setScore(1.0 - i * 0.1); r.setGeneratedAt(GENERATED);
            rows.add(r);
        }
        when(userRecs.findTop20ByUserIdOrderByRankNoAsc(userId)).thenReturn(rows);
    }

    void popular(long... ids) {
        when(productService.popularProducts()).thenReturn(LongStream.of(ids).mapToObj(id -> featured(id, 10)).toList());
    }

    static List<Long> ids(RecommendationResponse response) {
        return response.items().stream().map(RecommendedProductResponse::productId).toList();
    }

    static List<String> sources(RecommendationResponse response) {
        return response.items().stream().map(RecommendedProductResponse::source).toList();
    }

    // ---------- /api/recommendations/me ----------

    MockMvc mvc(RecommendationService target) {
        return MockMvcBuilders.standaloneSetup(new RecommendationController(target, auth)).build();
    }

    @Test void meRequiresLogin() throws Exception {
        when(auth.authenticate(any())).thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token đăng nhập không hợp lệ"));
        mvc(service).perform(get("/api/recommendations/me")).andExpect(status().isUnauthorized());
        verifyNoInteractions(userRecs);
    }

    @Test void meEmptyTableReturnsPopular() {
        alsFor(7);
        popular(1, 2, 3, 4, 5, 6, 7, 8, 9);
        RecommendationResponse response = service.forUser(7L, 8, Set.of());
        assertNull(response.generatedAt());
        assertEquals(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L), ids(response));
        assertTrue(sources(response).stream().allMatch("POPULAR"::equals));
        assertNull(response.items().get(0).score());
    }

    @Test void meFiltersInactiveOutOfStockPurchasedAndExcluded() {
        catalog.put(1L, product(1, false, 10));
        catalog.put(2L, product(2, true, 0));
        alsFor(7, 1, 2, 3, 4, 5, 6);
        when(orders.findPurchasedProductIds(7L)).thenReturn(Set.of(3L));
        RecommendationResponse response = service.forUser(7L, 2, Set.of(4L));
        assertEquals(List.of(5L, 6L), ids(response));
        assertEquals(List.of("ALS", "ALS"), sources(response));
        assertEquals(GENERATED, response.generatedAt());
    }

    @Test void meKeepsProductsFromCancelledOrders() {
        // findPurchasedProductIds chỉ trả sản phẩm của đơn chưa hủy; sản phẩm 5 thuộc đơn đã hủy.
        alsFor(7, 5);
        assertEquals(List.of(5L), ids(service.forUser(7L, 1, Set.of())));
    }

    @Test void meFillsWithPopularWithoutDuplicates() {
        alsFor(7, 1, 2, 3);
        popular(2, 9, 10, 11, 12, 13);
        RecommendationResponse response = service.forUser(7L, 8, Set.of());
        assertEquals(List.of(1L, 2L, 3L, 9L, 10L, 11L, 12L, 13L), ids(response));
        assertEquals(List.of("ALS", "ALS", "ALS", "POPULAR", "POPULAR", "POPULAR", "POPULAR", "POPULAR"), sources(response));
    }

    @Test void meFillsEntirelyFromPopularWhenAllAlsFiltered() {
        alsFor(7, 1, 2, 3);
        when(orders.findPurchasedProductIds(7L)).thenReturn(Set.of(1L, 2L, 3L, 20L));
        when(productService.popularProducts()).thenReturn(List.of(
                featured(1, 10), featured(20, 10), featured(21, 0), featured(22, 10), featured(23, 10)));
        RecommendationResponse response = service.forUser(7L, 2, Set.of());
        assertEquals(List.of(22L, 23L), ids(response));
        assertTrue(sources(response).stream().allMatch("POPULAR"::equals));
    }

    @Test void meFallbackFillsLimitWithRealPopularityRanking() {
        // ProductService thật (chỉ mock repository): sản phẩm nổi bật bị giới hạn 5, phần dự phòng thì không.
        ProductRepository repo = mock(ProductRepository.class);
        ProductStatisticRepository stats = mock(ProductStatisticRepository.class);
        when(repo.findByActiveTrue()).thenReturn(LongStream.rangeClosed(1, 10).mapToObj(id -> product(id, true, 10)).toList());
        when(stats.findAll()).thenReturn(List.of());
        ProductService real = new ProductService(repo, auth, stats, mock(com.example.ecommerce.service.CatalogService.class));
        RecommendationService withReal = new RecommendationService(userRecs, productRecs, samples, runs, products, orders, real, 90);
        alsFor(7, 1, 2);
        when(orders.findPurchasedProductIds(7L)).thenReturn(Set.of(1L, 2L));
        RecommendationResponse response = withReal.forUser(7L, 8, Set.of());
        assertEquals(8, response.items().size());
        assertTrue(Collections.disjoint(ids(response), List.of(1L, 2L)));
    }

    @Test void meRejectsBadLimitAndExclude() throws Exception {
        when(auth.authenticate(any())).thenReturn(user(7L));
        MockMvc mvc = mvc(service);
        for (String query : List.of("limit=0", "limit=21", "exclude=abc", "exclude=-1", "exclude=1,,2")) {
            mvc.perform(get("/api/recommendations/me?" + query).header("Authorization", "Bearer t"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test void meCapsExcludeAtFifty() throws Exception {
        RecommendationService spy = mock(RecommendationService.class);
        when(spy.forUser(anyLong(), anyInt(), any())).thenReturn(new RecommendationResponse(null, List.of()));
        when(auth.authenticate(any())).thenReturn(user(7L));
        String sixty = String.join(",", LongStream.rangeClosed(1, 60).mapToObj(Long::toString).toList());
        mvc(spy).perform(get("/api/recommendations/me?limit=4&exclude=" + sixty).header("Authorization", "Bearer t"))
                .andExpect(status().isOk());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<Long>> captor = ArgumentCaptor.forClass(Set.class);
        verify(spy).forUser(eq(7L), eq(4), captor.capture());
        assertEquals(LongStream.rangeClosed(1, 50).boxed().collect(java.util.stream.Collectors.toSet()), captor.getValue());
    }

    // ---------- /api/products/{id}/similar ----------

    void alsSimilar(long productId, double[] scores, long... similarIds) {
        List<ProductRecommendation> rows = new ArrayList<>();
        for (int i = 0; i < similarIds.length; i++) {
            ProductRecommendation r = new ProductRecommendation();
            r.setProductId(productId); r.setRankNo(i + 1); r.setSimilarProductId(similarIds[i]); r.setScore(scores[i]);
            rows.add(r);
        }
        when(productRecs.findTop20ByProductIdOrderByRankNoAsc(productId)).thenReturn(rows);
    }

    static SimilarProductResponse rule(long id) {
        return new SimilarProductResponse(id, "P" + id, 1L, "B", BigDecimal.TEN, 10, null, null, 15, "RULE");
    }

    @Test void similarPrefersAlsThenRule() {
        alsSimilar(1, new double[]{0.9, 0.8}, 9, 10);
        when(productService.ruleBasedSimilar(1L)).thenReturn(List.of(rule(10), rule(11), rule(12)));
        List<SimilarProductResponse> result = service.similarTo(1L);
        assertEquals(List.of(9L, 10L, 11L, 12L), result.stream().map(SimilarProductResponse::productId).toList());
        assertEquals(List.of("ALS", "ALS", "RULE", "RULE"), result.stream().map(SimilarProductResponse::source).toList());
    }

    @Test void similarAlsScoreIsPercent() {
        alsSimilar(1, new double[]{0.876}, 9);
        when(productService.ruleBasedSimilar(1L)).thenReturn(List.of());
        assertEquals(88, service.similarTo(1L).get(0).similarityScore());
    }

    @Test void similarSkipsInactiveAlsCandidates() {
        catalog.put(9L, product(9, false, 10));
        catalog.put(10L, product(10, true, 0));
        alsSimilar(1, new double[]{0.9, 0.8}, 9, 10);
        when(productService.ruleBasedSimilar(1L)).thenReturn(List.of(rule(11)));
        assertEquals(List.of(11L), service.similarTo(1L).stream().map(SimilarProductResponse::productId).toList());
    }

    @Test void similarPropagatesMissingProduct() {
        when(productService.ruleBasedSimilar(404L)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertThrows(ResponseStatusException.class, () -> service.similarTo(404L));
    }

    // ---------- /api/bigdata/recommendations/* ----------

    static RecommendationRun runRow(long id, String pipeline, String status, LocalDateTime finished, Long users) {
        RecommendationRun r = new RecommendationRun();
        r.setRunId(id); r.setPipeline(pipeline); r.setStatus(status); r.setFinishedAt(finished); r.setUsers(users);
        return r;
    }

    static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 2, 12, 0);

    @Test void statusStaleWhenNoSuccess() {
        when(runs.findFirstByPipelineOrderByRunIdDesc("SHOP")).thenReturn(Optional.empty());
        when(runs.findFirstByPipelineAndStatusOrderByRunIdDesc("SHOP", "SUCCESS")).thenReturn(Optional.empty());
        RecommendationStatusResponse status = service.status(NOW);
        assertTrue(status.stale());
        assertNull(status.lastSuccessAt());
        assertNull(status.lastStatus());
    }

    @Test void statusStaleAfterThreshold() {
        RecommendationRun old = runRow(1, "SHOP", "SUCCESS", NOW.minusMinutes(91), 4L);
        when(runs.findFirstByPipelineOrderByRunIdDesc("SHOP")).thenReturn(Optional.of(old));
        when(runs.findFirstByPipelineAndStatusOrderByRunIdDesc("SHOP", "SUCCESS")).thenReturn(Optional.of(old));
        assertTrue(service.status(NOW).stale());
        old.setFinishedAt(NOW.minusMinutes(89));
        RecommendationStatusResponse fresh = service.status(NOW);
        assertFalse(fresh.stale());
        assertEquals("SUCCESS", fresh.lastStatus());
        assertEquals(NOW.minusMinutes(89), fresh.lastSuccessAt());
    }

    @Test void statusReportsLatestFailure() {
        RecommendationRun failed = runRow(2, "SHOP", "FAILED", NOW, null);
        failed.setErrorMessage("HDFS down");
        when(runs.findFirstByPipelineOrderByRunIdDesc("SHOP")).thenReturn(Optional.of(failed));
        when(runs.findFirstByPipelineAndStatusOrderByRunIdDesc("SHOP", "SUCCESS"))
                .thenReturn(Optional.of(runRow(1, "SHOP", "SUCCESS", NOW.minusMinutes(10), 4L)));
        RecommendationStatusResponse status = service.status(NOW);
        assertEquals("FAILED", status.lastStatus());
        assertEquals("HDFS down", status.lastError());
        assertFalse(status.stale());
    }

    @Test void scaleKeepsLatestPerUserCount() {
        when(runs.findByPipelineAndStatusOrderByRunIdDesc("SCALE", "SUCCESS")).thenReturn(List.of(
                runRow(9, "SCALE", "SUCCESS", NOW, 50000L),
                runRow(8, "SCALE", "SUCCESS", NOW, 10000L),
                runRow(5, "SCALE", "SUCCESS", NOW, 10000L)));
        List<RecommendationRun> scale = service.scale();
        assertEquals(List.of(8L, 9L), scale.stream().map(RecommendationRun::getRunId).toList());
    }

    MockMvc adminMvc() {
        return MockMvcBuilders.standaloneSetup(new RecommendationAdminController(service, auth)).build();
    }

    @Test void adminEndpointsRequireAdmin() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(auth).requireAdmin(any());
        MockMvc mvc = adminMvc();
        for (String path : List.of("status", "runs", "evaluation", "scale", "similar-samples")) {
            mvc.perform(get("/api/bigdata/recommendations/" + path).header("Authorization", "Bearer t"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(runs, samples);
    }

    @Test void runsRejectsUnknownPipelineAndBadLimit() throws Exception {
        MockMvc mvc = adminMvc();
        mvc.perform(get("/api/bigdata/recommendations/runs?pipeline=FOO")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/bigdata/recommendations/runs?limit=0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/bigdata/recommendations/runs?limit=101")).andExpect(status().isBadRequest());
    }

    @Test void evaluationNoContentWhenMissing() throws Exception {
        when(runs.findFirstByPipelineAndStatusOrderByRunIdDesc("DATASET", "SUCCESS")).thenReturn(Optional.empty());
        adminMvc().perform(get("/api/bigdata/recommendations/evaluation")).andExpect(status().isNoContent());
    }

    static User user(Long id) {
        User u = new User();
        ReflectionTestUtils.setField(u, "userId", id);
        return u;
    }
}
