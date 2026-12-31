package com.example.ecommerce.repository;

import com.example.ecommerce.entity.CheckoutRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface CheckoutRequestRepository extends JpaRepository<CheckoutRequest, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from CheckoutRequest r where r.requestKey = :key")
    Optional<CheckoutRequest> findForUpdate(@Param("key") String key);
}
