package com.example.ecommerce.repository;

import com.example.ecommerce.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository
        extends JpaRepository<Product, Long> {

    List<Product> findByActiveTrue();
    long countByCategoryIdAndActiveTrue(Long categoryId);
    long countByBrandIdAndActiveTrue(Long brandId);

    @org.springframework.data.jpa.repository.Modifying
    @Query("update Product p set p.brand = :name where p.brandId = :id")
    void renameBrand(@Param("id") Long id, @Param("name") String name);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.productId = :productId")
    Optional<Product> findByIdForUpdate(@Param("productId") Long productId);

    Optional<Product> findByProductIdAndActiveTrue(
            Long productId
    );
}
