package com.example.ecommerce.repository;

import com.example.ecommerce.entity.EventOutbox;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EventOutboxRepository extends JpaRepository<EventOutbox, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from EventOutbox e where e.eventId = :id")
    Optional<EventOutbox> findForUpdate(@Param("id") String id);
    @Query("select e.eventId from EventOutbox e where e.publishedAt is null and e.nextAttemptAt <= :now order by e.createdAt, e.eventId")
    List<String> readyIds(@Param("now") LocalDateTime now, Pageable pageable);
}
