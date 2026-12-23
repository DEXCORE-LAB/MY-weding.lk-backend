package com.startmywedding.modules.support.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import com.startmywedding.modules.support.entity.SupportTicket;
import com.startmywedding.modules.support.entity.SupportTicketStatus;

import jakarta.persistence.LockModeType;

/**
 * Only the support module uses this. Sort comes from the Pageable.
 */
public interface SupportTicketRepository extends JpaRepository<SupportTicket, Long> {

    Page<SupportTicket> findByUserId(Long userId, Pageable pageable);

    Page<SupportTicket> findByStatus(SupportTicketStatus status, Pageable pageable);

    // Empty for someone else's ticket, so the API answers 404
    Optional<SupportTicket> findByIdAndUserId(Long id, Long userId);

    // SELECT ... FOR UPDATE: a reply and a close wait for each other. Must run inside a transaction.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SupportTicket> findWithLockByIdAndUserId(Long id, Long userId);

    // The same for admins, any user's ticket
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SupportTicket> findWithLockById(Long id);
}
