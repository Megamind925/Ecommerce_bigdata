package com.example.ecommerce.repository;

import com.example.ecommerce.entity.AuthToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AuthTokenRepository
        extends JpaRepository<AuthToken, Long> {

    Optional<AuthToken> findByToken(String token);

    void deleteByToken(String token);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from AuthToken t where t.user.userId = :id and t.token <> :token")
    int deleteOtherSessions(@Param("id") Long userId, @Param("token") String token);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from AuthToken t where t.user.userId = :id")
    int deleteAllSessions(@Param("id") Long userId);
}