package com.startmywedding.modules.invitation.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.invitation.entity.Invitation;

/**
 * Only the invitation module uses this.
 */
public interface InvitationRepository extends JpaRepository<Invitation, Long> {

    // Case-sensitive, because the column uses utf8mb4_bin.
    Optional<Invitation> findByToken(String token);

    Optional<Invitation> findByHouseholdId(Long householdId);

    // For the couple's RSVP page: one query for all households
    List<Invitation> findByHouseholdIdIn(Collection<Long> householdIds);

    boolean existsByHouseholdId(Long householdId);
}
