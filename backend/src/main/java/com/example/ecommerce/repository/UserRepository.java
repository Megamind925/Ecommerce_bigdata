package com.example.ecommerce.repository;

import com.example.ecommerce.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository
        extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.fullName = :name, u.phone = :phone, u.address = :address "
            + "where u.userId = :id and u.active = true")
    int updateContactDetails(@Param("id") Long userId, @Param("name") String fullName,
            @Param("phone") String phone, @Param("address") String address);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.passwordHash = :hash where u.userId = :id and u.active = true")
    int updatePasswordHash(@Param("id") Long userId, @Param("hash") String passwordHash);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.active = :active where u.userId = :id")
    int updateActive(@Param("id") Long userId, @Param("active") boolean active);
}
