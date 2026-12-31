package com.example.ecommerce.service;

import com.example.ecommerce.dto.FeaturedProductResponse;
import com.example.ecommerce.dto.RecommendationResponse;
import com.example.ecommerce.dto.RecommendedProductResponse;
import com.example.ecommerce.dto.RecommendationStatusResponse;
import com.example.ecommerce.dto.SimilarProductResponse;
import com.example.ecommerce.entity.BigDataSimilarProduct;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.ProductRecommendation;
import com.example.ecommerce.entity.RecommendationRun;
import com.example.ecommerce.entity.UserRecommendation;
import com.example.ecommerce.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/*
 * Đọc gợi ý do Spark tính sẵn, lọc theo tình trạng hiện tại (ngừng bán, hết hàng,
 * đã mua, đang trong giỏ) rồi ghép thêm phần dự phòng cho đủ số lượng.
 */
@Service
public class RecommendationService {

    static final int SIMILAR_LIMIT = 4;

    private final UserRecommendationRepository userRecommendations;
    private final ProductRecommendationRepository productRecommendations;
    private final BigDataSimilarProductRepository similarSamples;
    private final RecommendationRunRepository runs;
    private final ProductRepository products;
    private final CustomerOrderRepository orders;
    private final ProductService productService;
    private final long staleMinutes;

    public RecommendationService(
            UserRecommendationRepository userRecommendations,
            ProductRecommendationRepository productRecommendations,
            BigDataSimilarProductRepository similarSamples,
            RecommendationRunRepository runs,
            ProductRepository products,
            CustomerOrderRepository orders,
            ProductService productService,
            @Value("${recommendation.stale-minutes:90}") long staleMinutes
    ) {
        this.userRecommendations = userRecommendations;
        this.productRecommendations = productRecommendations;
        this.similarSamples = similarSamples;
        this.runs = runs;
        this.products = products;
        this.orders = orders;
        this.productService = productService;
        this.staleMinutes = staleMinutes;
    }

    /*
     * "Gợi ý cho bạn": ALS trước, sản phẩm nổi bật sau, không trùng.
     */
    @Transactional(readOnly = true)
    public RecommendationResponse forUser(Long userId, int limit, Set<Long> exclude) {
        List<UserRecommendation> rows = userRecommendations.findTop20ByUserIdOrderByRankNoAsc(userId);
        LocalDateTime generatedAt = rows.isEmpty() ? null : rows.get(0).getGeneratedAt();

        Set<Long> blocked = new HashSet<>(exclude);
        blocked.addAll(orders.findPurchasedProductIds(userId));

        Map<Long, Product> byId = loadProducts(rows.stream().map(UserRecommendation::getProductId).toList());
        Map<Long, RecommendedProductResponse> picked = new LinkedHashMap<>();

        for (UserRecommendation row : rows) {
            if (picked.size() >= limit) break;
            Product product = byId.get(row.getProductId());
            if (isAvailable(product) && !blocked.contains(product.getProductId())) {
                picked.putIfAbsent(product.getProductId(), fromProduct(product, "ALS", row.getScore()));
            }
        }

        for (FeaturedProductResponse featured : productService.popularProducts()) {
            if (picked.size() >= limit) break;
            Long id = featured.productId();
            if (blocked.contains(id) || picked.containsKey(id)) continue;
            if (featured.stockQuantity() == null || featured.stockQuantity() <= 0) continue;
            picked.put(id, fromFeatured(featured));
        }

        return new RecommendationResponse(generatedAt, List.copyOf(picked.values()));
    }

    /*
     * "Sản phẩm tương tự": ALS trước, luật cũ (cùng danh mục/hãng/giá) sau, tối đa 4.
     * ruleBasedSimilar cũng kiểm tra sản phẩm đang xem còn bán (404 nếu không).
     */
    @Transactional(readOnly = true)
    public List<SimilarProductResponse> similarTo(Long productId) {
        List<SimilarProductResponse> rules = productService.ruleBasedSimilar(productId);
        List<ProductRecommendation> rows = productRecommendations.findTop20ByProductIdOrderByRankNoAsc(productId);
        Map<Long, Product> byId = loadProducts(rows.stream().map(ProductRecommendation::getSimilarProductId).toList());
        Map<Long, SimilarProductResponse> picked = new LinkedHashMap<>();

        for (ProductRecommendation row : rows) {
            if (picked.size() >= SIMILAR_LIMIT) break;
            Product p = byId.get(row.getSimilarProductId());
            if (!isAvailable(p) || p.getProductId().equals(productId)) continue;
            int percent = (int) Math.round((row.getScore() == null ? 0.0 : row.getScore()) * 100);
            picked.putIfAbsent(p.getProductId(), new SimilarProductResponse(
                    p.getProductId(), p.getProductName(), p.getCategoryId(), p.getBrand(), p.getPrice(),
                    p.getStockQuantity(), p.getDescription(), p.getImageUrl(), percent, "ALS"));
        }
        for (SimilarProductResponse rule : rules) {
            if (picked.size() >= SIMILAR_LIMIT) break;
            picked.putIfAbsent(rule.productId(), rule);
        }
        return List.copyOf(picked.values());
    }

    // ---------- Dashboard admin ----------

    @Transactional(readOnly = true)
    public RecommendationStatusResponse status(LocalDateTime now) {
        Optional<RecommendationRun> last = runs.findFirstByPipelineOrderByRunIdDesc("SHOP");
        LocalDateTime lastSuccessAt = runs.findFirstByPipelineAndStatusOrderByRunIdDesc("SHOP", "SUCCESS")
                .map(RecommendationRun::getFinishedAt)
                .orElse(null);
        boolean stale = lastSuccessAt == null || lastSuccessAt.isBefore(now.minusMinutes(staleMinutes));
        String lastStatus = last.map(RecommendationRun::getStatus).orElse(null);
        String lastError = "FAILED".equals(lastStatus) ? last.get().getErrorMessage() : null;
        return new RecommendationStatusResponse(lastSuccessAt, lastStatus, lastError, stale);
    }

    @Transactional(readOnly = true)
    public List<RecommendationRun> runs(String pipeline, int limit) {
        return runs.findByPipelineOrderByRunIdDesc(pipeline, PageRequest.of(0, limit));
    }

    @Transactional(readOnly = true)
    public Optional<RecommendationRun> evaluation() {
        return runs.findFirstByPipelineAndStatusOrderByRunIdDesc("DATASET", "SUCCESS");
    }

    /*
     * Mỗi mức số user giữ lần chạy SCALE thành công mới nhất, sắp theo số user tăng dần.
     */
    @Transactional(readOnly = true)
    public List<RecommendationRun> scale() {
        Map<Long, RecommendationRun> latestByUsers = new LinkedHashMap<>();
        for (RecommendationRun run : runs.findByPipelineAndStatusOrderByRunIdDesc("SCALE", "SUCCESS")) {
            if (run.getUsers() != null) latestByUsers.putIfAbsent(run.getUsers(), run);
        }
        return latestByUsers.values().stream()
                .sorted(Comparator.comparing(RecommendationRun::getUsers))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<BigDataSimilarProduct> similarSamples() {
        return similarSamples.findAllByOrderByProductIdAscRankNoAsc();
    }

    private Map<Long, Product> loadProducts(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return products.findAllById(ids).stream()
                .collect(Collectors.toMap(Product::getProductId, Function.identity(), (a, b) -> a));
    }

    static boolean isAvailable(Product product) {
        return product != null
                && product.isActive()
                && product.getStockQuantity() != null
                && product.getStockQuantity() > 0;
    }

    private static RecommendedProductResponse fromProduct(Product p, String source, Double score) {
        return new RecommendedProductResponse(
                p.getProductId(), p.getProductName(), p.getCategoryId(), p.getBrand(), p.getPrice(),
                p.getStockQuantity(), p.getDescription(), p.getImageUrl(), source, score);
    }

    private static RecommendedProductResponse fromFeatured(FeaturedProductResponse f) {
        return new RecommendedProductResponse(
                f.productId(), f.productName(), f.categoryId(), f.brand(), f.price(),
                f.stockQuantity(), f.description(), f.imageUrl(), "POPULAR", null);
    }
}
