package com.example.ecommerce.repository;

import com.example.ecommerce.entity.BigDataSimilarProduct;
import com.example.ecommerce.entity.BigDataSimilarProductId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BigDataSimilarProductRepository
        extends JpaRepository<BigDataSimilarProduct, BigDataSimilarProductId> {

    List<BigDataSimilarProduct> findAllByOrderByProductIdAscRankNoAsc();
}
