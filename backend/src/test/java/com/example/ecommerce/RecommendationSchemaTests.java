package com.example.ecommerce;

import com.example.ecommerce.entity.*;
import jakarta.persistence.Column;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RecommendationSchemaTests {

    @Test void compositeIdsCompareByValue() {
        assertEquals(new UserRecommendationId(1L, 2), new UserRecommendationId(1L, 2));
        assertEquals(new UserRecommendationId(1L, 2).hashCode(), new UserRecommendationId(1L, 2).hashCode());
        assertNotEquals(new UserRecommendationId(1L, 2), new UserRecommendationId(1L, 3));
        assertEquals(new ProductRecommendationId(5L, 1), new ProductRecommendationId(5L, 1));
        assertEquals(new BigDataSimilarProductId(5L, 1), new BigDataSimilarProductId(5L, 1));
    }

    @Test void tableNamesMatchSparkSnapshots() {
        assertEquals("user_recommendations", UserRecommendation.class.getAnnotation(Table.class).name());
        assertEquals("product_recommendations", ProductRecommendation.class.getAnnotation(Table.class).name());
        assertEquals("bigdata_similar_products", BigDataSimilarProduct.class.getAnnotation(Table.class).name());
        assertEquals("recommendation_runs", RecommendationRun.class.getAnnotation(Table.class).name());
        assertEquals(UserRecommendationId.class, UserRecommendation.class.getAnnotation(IdClass.class).value());
    }

    @Test void runColumnsUseSparkNames() throws Exception {
        assertEquals("partitions", RecommendationRun.class.getDeclaredField("partitionCount").getAnnotation(Column.class).name());
        assertEquals("rank_no", UserRecommendation.class.getDeclaredField("rankNo").getAnnotation(Column.class).name());
        assertEquals(500, RecommendationRun.class.getDeclaredField("errorMessage").getAnnotation(Column.class).length());
        assertEquals("precision_at_10", RecommendationRun.class.getDeclaredField("precisionAt10").getAnnotation(Column.class).name());
    }
}
