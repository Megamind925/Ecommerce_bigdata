package com.example.ecommerce.entity;

import java.io.Serializable;
import java.util.Objects;

public class BigDataSimilarProductId implements Serializable {

    private Long productId;
    private Integer rankNo;

    public BigDataSimilarProductId() {
    }

    public BigDataSimilarProductId(Long productId, Integer rankNo) {
        this.productId = productId;
        this.rankNo = rankNo;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BigDataSimilarProductId id
                && Objects.equals(productId, id.productId)
                && Objects.equals(rankNo, id.rankNo);
    }

    @Override
    public int hashCode() {
        return Objects.hash(productId, rankNo);
    }
}
