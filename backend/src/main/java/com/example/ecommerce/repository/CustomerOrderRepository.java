package com.example.ecommerce.repository;

import com.example.ecommerce.entity.CustomerOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.Set;

public interface CustomerOrderRepository
        extends JpaRepository<CustomerOrder, Long>, JpaSpecificationExecutor<CustomerOrder> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.orderId = :id")
    Optional<CustomerOrder> findForUpdate(@Param("id") Long id);

    // Sản phẩm user đã mua trong các đơn chưa hủy (để không gợi ý lại).
    @Query("select distinct d.productId from OrderDetail d, CustomerOrder o "
            + "where d.orderId = o.orderId and o.userId = :userId and o.orderStatus <> 'CANCELLED'")
    Set<Long> findPurchasedProductIds(@Param("userId") Long userId);
}
