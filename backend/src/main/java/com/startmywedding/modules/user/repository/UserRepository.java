package com.startmywedding.modules.user.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import com.startmywedding.modules.user.entity.User;

import jakarta.persistence.LockModeType;

/**
 * Only the user module uses this. Other modules go through the user service.
 * Emails are stored lowercase, so pass them in trimmed and lowercased.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    // SELECT ... FOR UPDATE: two status changes on the same user wait for each other (SMW-90).
    // Must run inside a transaction.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findWithLockById(Long id);
}
