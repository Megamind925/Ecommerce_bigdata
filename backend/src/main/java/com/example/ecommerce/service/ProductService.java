package com.example.ecommerce.service;

import com.example.ecommerce.dto.FeaturedProductResponse;
import com.example.ecommerce.dto.ProductRequest;
import com.example.ecommerce.dto.ProductCatalogSelection;
import com.example.ecommerce.dto.SimilarProductResponse;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.ProductStatistic;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.entity.UserRole;
import com.example.ecommerce.repository.ProductRepository;
import com.example.ecommerce.repository.ProductStatisticRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final AuthService authService;
    private final ProductStatisticRepository productStatisticRepository;
    private final CatalogService catalogService;

    public ProductService(
            ProductRepository productRepository,
            AuthService authService,
            ProductStatisticRepository productStatisticRepository,
            CatalogService catalogService
    ) {
        this.productRepository = productRepository;
        this.authService = authService;
        this.productStatisticRepository =
                productStatisticRepository;
        this.catalogService = catalogService;
    }

    /*
     * API dành cho khách hàng:
     * chỉ trả về sản phẩm active = true.
     */
    @Transactional(readOnly = true)
    public List<Product> getAllProducts() {
        return productRepository.findByActiveTrue();
    }

    /*
     * Sản phẩm nổi bật.
     *
     * Điểm:
     * VIEW = 1
     * CART = 3
     * PURCHASE = 5
     *
     * score =
     * viewCount
     * + cartCount * 3
     * + purchaseCount * 5
     */
    @Transactional(readOnly = true)
    public List<FeaturedProductResponse>
    getFeaturedProducts() {

        return popularProducts()
                .stream()
                .limit(5)
                .toList();
    }

    /*
     * Toàn bộ sản phẩm đang bán, xếp theo cùng điểm với sản phẩm nổi bật.
     * Dùng làm phần dự phòng của "Gợi ý cho bạn" (cần nhiều hơn 5 sản phẩm).
     */
    @Transactional(readOnly = true)
    public List<FeaturedProductResponse>
    popularProducts() {

        List<Product> products =
                productRepository.findByActiveTrue();

        Map<Long, ProductStatistic> statisticMap =
                productStatisticRepository
                        .findAll()
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        ProductStatistic::getProductId,
                                        Function.identity()
                                )
                        );

        return products
                .stream()
                .map(product -> {

                    ProductStatistic statistic =
                            statisticMap.get(
                                    product.getProductId()
                            );

                    long views = 0;
                    long carts = 0;
                    long purchases = 0;
                    long purchaseQuantity = 0;

                    if (statistic != null) {

                        views = safeLong(
                                statistic.getViewCount()
                        );

                        carts = safeLong(
                                statistic.getCartCount()
                        );

                        purchases = safeLong(
                                statistic.getPurchaseCount()
                        );

                        purchaseQuantity = safeLong(
                                statistic.getPurchaseQuantity()
                        );
                    }

                    long score =
                            views
                                    + carts * 3
                                    + purchases * 5;

                    return new FeaturedProductResponse(
                            product.getProductId(),
                            product.getProductName(),
                            product.getCategoryId(),
                            product.getBrand(),
                            product.getPrice(),
                            product.getStockQuantity(),
                            product.getDescription(),
                            product.getImageUrl(),

                            views,
                            carts,
                            purchases,
                            purchaseQuantity,

                            score
                    );
                })

                .sorted(
                        (a, b) ->
                                Long.compare(
                                        b.score(),
                                        a.score()
                                )
                )

                .toList();
    }

    /*
     * Sản phẩm tương tự.
     *
     * Luật:
     * - Cùng category: bắt buộc
     * - Cùng brand: +5
     * - Giá chênh <= 20%: +3
     * - Giá chênh <= 40%: +1
     *
     * Chỉ lấy tối đa 4 sản phẩm.
     * Đây là phần dự phòng; RecommendationService.similarTo ưu tiên kết quả ALS.
     */
    @Transactional(readOnly = true)
    public List<SimilarProductResponse>
    ruleBasedSimilar(
            Long productId
    ) {

        Product currentProduct =
                getProductById(productId);

        return productRepository
                .findByActiveTrue()
                .stream()

                // Không gợi ý chính sản phẩm đang xem
                .filter(product ->
                        !product.getProductId()
                                .equals(productId)
                )

                // Chỉ lấy sản phẩm cùng danh mục
                .filter(product ->
                        Objects.equals(
                                product.getCategoryId(),
                                currentProduct.getCategoryId()
                        )
                )

                .map(product -> {

                    int similarityScore =
                            calculateSimilarityScore(
                                    currentProduct,
                                    product
                            );

                    return new SimilarProductResponse(
                            product.getProductId(),
                            product.getProductName(),
                            product.getCategoryId(),
                            product.getBrand(),
                            product.getPrice(),
                            product.getStockQuantity(),
                            product.getDescription(),
                            product.getImageUrl(),
                            similarityScore,
                            "RULE"
                    );
                })

                .sorted(
                        Comparator
                                .comparingInt(
                                        SimilarProductResponse::
                                                similarityScore
                                )
                                .reversed()
                )

                .limit(4)

                .toList();
    }

    /*
     * Xem chi tiết một sản phẩm đang hoạt động.
     */
    @Transactional(readOnly = true)
    public Product getProductById(
            Long productId
    ) {

        return productRepository
                .findByProductIdAndActiveTrue(
                        productId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Không tìm thấy sản phẩm"
                        )
                );
    }

    /*
     * ADMIN thêm sản phẩm.
     */
    @Transactional
    public Product createProduct(
            ProductRequest request,
            String authorizationHeader
    ) {

        requireAdmin(
                authorizationHeader
        );

        Product product =
                new Product();

        ProductCatalogSelection selection = catalogService.resolveSelection(request);

        copyRequestToProduct(
                request,
                product, selection
        );

        product.setActive(true);

        return productRepository.save(
                product
        );
    }

    /*
     * ADMIN sửa sản phẩm.
     */
    @Transactional
    public Product updateProduct(
            Long productId,
            ProductRequest request,
            String authorizationHeader
    ) {

        requireAdmin(
                authorizationHeader
        );

        ProductCatalogSelection selection = catalogService.resolveSelection(request);

        Product product =
                productRepository
                        .findByIdForUpdate(
                                productId
                        )
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Không tìm thấy sản phẩm"
                                )
                        );

        if (!product.isActive()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Sản phẩm đã bị xóa"
            );
        }

        if (request.expectedStockQuantity() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Thiếu tồn kho ban đầu. Vui lòng tải lại sản phẩm trước khi lưu.");
        }
        if (!Objects.equals(request.expectedStockQuantity().intValueExact(),
                product.getStockQuantity() == null ? 0 : product.getStockQuantity())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Tồn kho đã thay đổi. Vui lòng tải lại sản phẩm trước khi lưu.");
        }

        copyRequestToProduct(
                request,
                product, selection
        );

        return productRepository.save(
                product
        );
    }

    /*
     * ADMIN xóa mềm sản phẩm.
     */
    @Transactional
    public void deleteProduct(
            Long productId,
            String authorizationHeader
    ) {

        requireAdmin(
                authorizationHeader
        );

        Product product =
                productRepository
                        .findByIdForUpdate(
                                productId
                        )
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Không tìm thấy sản phẩm"
                                )
                        );

        if (!product.isActive()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Sản phẩm đã bị xóa trước đó"
            );
        }

        product.setActive(false);

        productRepository.save(
                product
        );
    }

    /*
     * Copy dữ liệu ProductRequest
     * sang Product.
     */
    private void copyRequestToProduct(
            ProductRequest request,
            Product product, ProductCatalogSelection selection
    ) {

        product.setProductName(
                request.productName()
                        .trim()
        );

        product.setCategoryId(
                selection.categoryId()
        );

        product.setBrand(
                selection.brandName()
        );
        product.setBrandId(selection.brandId());

        product.setPrice(
                request.price()
        );

        product.setStockQuantity(
                request.stockQuantity().intValueExact()
        );

        product.setDescription(
                cleanNullable(
                        request.description()
                )
        );

        product.setImageUrl(
                cleanNullable(
                        request.imageUrl()
                )
        );
    }

    /*
     * Tính điểm tương tự giữa 2 sản phẩm.
     */
    private int calculateSimilarityScore(
            Product currentProduct,
            Product candidate
    ) {

        // Vì đã lọc cùng category ở trên
        int score = 10;

        /*
         * Cùng thương hiệu
         */
        if (
                currentProduct.getBrand() != null
                        && candidate.getBrand() != null
                        && currentProduct
                        .getBrand()
                        .equalsIgnoreCase(
                                candidate.getBrand()
                        )
        ) {

            score += 5;
        }

        /*
         * Giá gần nhau
         */
        BigDecimal currentPrice =
                currentProduct.getPrice();

        BigDecimal candidatePrice =
                candidate.getPrice();

        if (
                currentPrice != null
                        && candidatePrice != null
                        && currentPrice.compareTo(
                        BigDecimal.ZERO
                ) > 0
        ) {

            BigDecimal difference =
                    currentPrice
                            .subtract(
                                    candidatePrice
                            )
                            .abs();

            BigDecimal differenceRate =
                    difference.divide(
                            currentPrice,
                            4,
                            RoundingMode.HALF_UP
                    );

            /*
             * Giá chênh <= 20%
             */
            if (
                    differenceRate.compareTo(
                            new BigDecimal(
                                    "0.20"
                            )
                    ) <= 0
            ) {

                score += 3;
            }

            /*
             * Giá chênh <= 40%
             */
            else if (
                    differenceRate.compareTo(
                            new BigDecimal(
                                    "0.40"
                            )
                    ) <= 0
            ) {

                score += 1;
            }
        }

        return score;
    }

    /*
     * Kiểm tra quyền ADMIN.
     */
    private void requireAdmin(
            String authorizationHeader
    ) {

        User user =
                authService.authenticate(
                        authorizationHeader
                );

        if (
                user.getRole()
                        != UserRole.ADMIN
        ) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Bạn không có quyền quản lý sản phẩm"
            );
        }
    }

    /*
     * Chuẩn hóa String nullable.
     */
    private String cleanNullable(
            String value
    ) {

        if (
                value == null
                        || value.isBlank()
        ) {

            return null;
        }

        return value.trim();
    }

    /*
     * Tránh NullPointerException khi
     * statistics = null.
     */
    private long safeLong(
            Long value
    ) {

        return value == null
                ? 0
                : value;
    }
}
