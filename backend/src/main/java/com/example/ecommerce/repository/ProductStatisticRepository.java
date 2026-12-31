package com.example.ecommerce.repository;

import com.example.ecommerce.entity.ProductStatistic;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProductStatisticRepository
        extends JpaRepository<ProductStatistic, Long> {

    List<ProductStatistic> findAllByOrderByViewCountDesc();
}