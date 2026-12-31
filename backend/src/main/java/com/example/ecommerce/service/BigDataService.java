package com.example.ecommerce.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@Service
public class BigDataService {

    private final JdbcTemplate jdbcTemplate;

    public BigDataService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // ============================
    // 1. Tổng quan dataset
    // ============================
    public Map<String, Object> getOverview() {

        String sql = """
                SELECT
                    total_events,
                    unique_users,
                    unique_products,
                    unique_categories,
                    updated_at
                FROM bigdata_overview
                WHERE id = 1
                """;

        List<Map<String, Object>> result =
                jdbcTemplate.queryForList(sql);

        if (result.isEmpty()) {
            return Collections.emptyMap();
        }

        return result.get(0);
    }

    // ============================
    // 2. Thống kê event
    // ============================
    public List<Map<String, Object>> getEventSummary() {

        String sql = """
                SELECT
                    event_type,
                    event_count,
                    updated_at
                FROM bigdata_event_summary
                ORDER BY event_count DESC
                """;

        return jdbcTemplate.queryForList(sql);
    }

    // ============================
    // 3. Funnel
    // ============================
    public Map<String, Object> getFunnel() {

        String sql = """
                SELECT
                    views,
                    carts,
                    purchases,
                    view_to_cart_rate,
                    cart_to_purchase_rate,
                    view_to_purchase_rate,
                    updated_at
                FROM bigdata_funnel
                WHERE id = 1
                """;

        List<Map<String, Object>> result =
                jdbcTemplate.queryForList(sql);

        if (result.isEmpty()) {
            return Collections.emptyMap();
        }

        return result.get(0);
    }

    // ============================
    // 4. Top Brand
    // ============================
    public List<Map<String, Object>> getTopBrands() {

        String sql = """
                SELECT
                    brand,
                    views,
                    carts,
                    purchases,
                    purchase_revenue,
                    updated_at
                FROM bigdata_top_brands
                ORDER BY purchases DESC, views DESC
                LIMIT 20
                """;

        return jdbcTemplate.queryForList(sql);
    }

    // ============================
    // 5. Top Category
    // ============================
    public List<Map<String, Object>> getTopCategories() {

        String sql = """
                SELECT
                    category,
                    views,
                    carts,
                    purchases,
                    updated_at
                FROM bigdata_top_categories
                ORDER BY purchases DESC, views DESC
                LIMIT 20
                """;

        return jdbcTemplate.queryForList(sql);
    }
}