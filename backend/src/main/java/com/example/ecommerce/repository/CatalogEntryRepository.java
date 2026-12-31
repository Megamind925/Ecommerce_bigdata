package com.example.ecommerce.repository;

import com.example.ecommerce.entity.CatalogEntry;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface CatalogEntryRepository extends JpaRepository<CatalogEntry, Long> {
    List<CatalogEntry> findByKindOrderByNameAsc(String kind);
    List<CatalogEntry> findByKindAndActiveTrueOrderByNameAsc(String kind);
    boolean existsByKindAndNormalizedNameAndIdNot(String kind, String name, Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CatalogEntry c where c.id = :id")
    Optional<CatalogEntry> findForUpdate(@Param("id") Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CatalogEntry c where c.kind = 'BRAND' and c.normalizedName = :name")
    Optional<CatalogEntry> findBrandForUpdate(@Param("name") String name);
}
