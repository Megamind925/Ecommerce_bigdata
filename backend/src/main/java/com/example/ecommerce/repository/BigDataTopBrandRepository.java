package com.example.ecommerce.repository;

import com.example.ecommerce.entity.BigDataTopBrand;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BigDataTopBrandRepository
        extends JpaRepository<BigDataTopBrand, String> {

    List<BigDataTopBrand> findAllByOrderByPurchasesDesc();
}