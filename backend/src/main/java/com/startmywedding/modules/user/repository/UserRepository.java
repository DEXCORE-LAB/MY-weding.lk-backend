package com.startmywedding.modules.user.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.user.entity.User;

/**
 * Only the user module uses this. Other modules go through the user service.
 * Emails are stored lowercase, so pass them in trimmed and lowercased.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);
}
