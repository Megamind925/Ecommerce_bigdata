package com.example.ecommerce.controller;

import com.example.ecommerce.dto.SimilarProductResponse;
import com.example.ecommerce.dto.FeaturedProductResponse;
import com.example.ecommerce.dto.ProductRequest;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.service.ProductService;
import com.example.ecommerce.service.RecommendationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;
    private final RecommendationService recommendationService;

    public ProductController(
            ProductService productService,
            RecommendationService recommendationService
    ) {
        this.productService = productService;
        this.recommendationService = recommendationService;
    }

    /*
     * Khách hàng xem danh sách sản phẩm.
     */
    @GetMapping
    public List<Product> getAllProducts() {
        return productService.getAllProducts();
    }

    @GetMapping("/featured")
    public List<FeaturedProductResponse>
    getFeaturedProducts() {

        return productService
                .getFeaturedProducts();
    }

    @GetMapping("/{productId}/similar")
    public List<SimilarProductResponse>
    getSimilarProducts(
            @PathVariable Long productId
    ) {

        return recommendationService
                .similarTo(productId);
    }

    /*
     * Khách hàng xem chi tiết sản phẩm.
     */
    @GetMapping("/{productId}")
    public Product getProductById(
            @PathVariable Long productId
    ) {
        return productService.getProductById(
                productId
        );
    }

    /*
     * ADMIN thêm sản phẩm.
     */
    @PostMapping
    public ResponseEntity<Product> createProduct(
            @Valid @RequestBody ProductRequest request,

            @RequestHeader(
                    name = "Authorization",
                    required = false
            )
            String authorizationHeader
    ) {
        Product product =
                productService.createProduct(
                        request,
                        authorizationHeader
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(product);
    }

    /*
     * ADMIN sửa sản phẩm.
     */
    @PutMapping("/{productId}")
    public Product updateProduct(
            @PathVariable Long productId,

            @Valid
            @RequestBody
            ProductRequest request,

            @RequestHeader(
                    name = "Authorization",
                    required = false
            )
            String authorizationHeader
    ) {
        return productService.updateProduct(
                productId,
                request,
                authorizationHeader
        );
    }

    /*
     * ADMIN xóa mềm sản phẩm.
     */
    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> deleteProduct(
            @PathVariable Long productId,

            @RequestHeader(
                    name = "Authorization",
                    required = false
            )
            String authorizationHeader
    ) {
        productService.deleteProduct(
                productId,
                authorizationHeader
        );

        return ResponseEntity.noContent().build();
    }
}