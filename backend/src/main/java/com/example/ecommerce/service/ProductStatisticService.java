package com.example.ecommerce.service;

import com.example.ecommerce.dto.ProductStatisticResponse;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.ProductStatistic;
import com.example.ecommerce.repository.ProductRepository;
import com.example.ecommerce.repository.ProductStatisticRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ProductStatisticService {

    private final ProductStatisticRepository statisticRepository;
    private final ProductRepository productRepository;

    public ProductStatisticService(
            ProductStatisticRepository statisticRepository,
            ProductRepository productRepository
    ) {
        this.statisticRepository = statisticRepository;
        this.productRepository = productRepository;
    }

    public List<ProductStatisticResponse> getProductStatistics() {

        List<ProductStatistic> statistics =
                statisticRepository.findAllByOrderByViewCountDesc();

        List<Long> productIds = statistics
                .stream()
                .map(ProductStatistic::getProductId)
                .toList();

        Map<Long, String> productNames =
                productRepository
                        .findAllById(productIds)
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        Product::getProductId,
                                        Product::getProductName
                                )
                        );

        return statistics
                .stream()
                .map(stat -> new ProductStatisticResponse(
                        stat.getProductId(),

                        productNames.getOrDefault(
                                stat.getProductId(),
                                "Sản phẩm #" + stat.getProductId()
                        ),

                        stat.getViewCount(),
                        stat.getCartCount(),
                        stat.getPurchaseCount(),
                        stat.getPurchaseQuantity(),
                        stat.getUpdatedAt()
                ))
                .toList();
    }
}