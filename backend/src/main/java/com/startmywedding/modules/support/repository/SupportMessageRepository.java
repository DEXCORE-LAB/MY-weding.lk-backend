package com.startmywedding.modules.support.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.support.entity.SupportMessage;

/**
 * Only the support module uses this.
 */
public interface SupportMessageRepository extends JpaRepository<SupportMessage, Long> {

    // Oldest first; ids only grow
    List<SupportMessage> findByTicketIdOrderByIdAsc(Long ticketId);
}
