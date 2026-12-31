package com.example.ecommerce.service;

import com.example.ecommerce.entity.*;
import com.example.ecommerce.repository.*;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class BigDataAnalyticsService {

    private final BigDataOverviewRepository overviewRepository;
    private final BigDataEventSummaryRepository eventSummaryRepository;
    private final BigDataFunnelRepository funnelRepository;
    private final BigDataTopBrandRepository brandRepository;
    private final BigDataTopCategoryRepository categoryRepository;
    private final BigDataTopProductRepository productRepository;

    public BigDataAnalyticsService(
            BigDataOverviewRepository overviewRepository,
            BigDataEventSummaryRepository eventSummaryRepository,
            BigDataFunnelRepository funnelRepository,
            BigDataTopBrandRepository brandRepository,
            BigDataTopCategoryRepository categoryRepository,
            BigDataTopProductRepository productRepository) {

        this.overviewRepository = overviewRepository;
        this.eventSummaryRepository = eventSummaryRepository;
        this.funnelRepository = funnelRepository;
        this.brandRepository = brandRepository;
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
    }

    public BigDataOverview getOverview() {
        return overviewRepository
                .findById(1)
                .orElse(null);
    }

    public List<BigDataEventSummary> getEvents() {
        return eventSummaryRepository.findAll();
    }

    public BigDataFunnel getFunnel() {
        return funnelRepository
                .findById(1)
                .orElse(null);
    }

    public List<BigDataTopBrand> getTopBrands() {
        return brandRepository.findAllByOrderByPurchasesDesc();
    }

    public List<BigDataTopCategory> getTopCategories() {
        return categoryRepository.findAllByOrderByPurchasesDesc();
    }

    public List<BigDataTopProduct> getTopProducts() {
        return productRepository.findTop10ByOrderByPurchasesDescViewsDescProductIdAsc();
    }
}
