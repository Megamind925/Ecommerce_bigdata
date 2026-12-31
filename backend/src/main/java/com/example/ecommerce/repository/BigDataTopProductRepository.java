package com.example.ecommerce.repository;

import com.example.ecommerce.entity.BigDataTopProduct;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BigDataTopProductRepository
        extends JpaRepository<BigDataTopProduct, Long> {

    List<BigDataTopProduct> findTop10ByOrderByPurchasesDescViewsDescProductIdAsc();
}
