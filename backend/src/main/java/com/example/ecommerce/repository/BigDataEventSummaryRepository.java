package com.example.ecommerce.repository;

import com.example.ecommerce.entity.BigDataEventSummary;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BigDataEventSummaryRepository
        extends JpaRepository<BigDataEventSummary, String> {
}