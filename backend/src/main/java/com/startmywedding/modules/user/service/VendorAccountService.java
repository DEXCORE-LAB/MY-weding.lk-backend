package com.startmywedding.modules.user.service;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.user.entity.User;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.exception.InvalidVendorStatusTransitionException;
import com.startmywedding.modules.user.repository.UserRepository;

/**
 * The way other modules read and change a vendor account's status (SMW-90).
 * The allowed moves are in VendorAccountStatus; a wrong move throws
 * InvalidVendorStatusTransitionException (400) and nothing is saved.
 * Each change locks the user row, so two changes at once can't both win.
 *
 * Note for SMW-105: approve/reject must also update vendor.status (vendor module)
 * in the SAME transaction, so the two status columns never disagree.
 */
@Service
public class VendorAccountService {

    private static final Logger log = LoggerFactory.getLogger(VendorAccountService.class);

    private final UserRepository userRepository;

    public VendorAccountService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    // Empty for couples and admins; 404 if the user doesn't exist
    @Transactional(readOnly = true)
    public Optional<VendorAccountStatus> getStatus(Long userId) {
        return Optional.ofNullable(find(userId).getVendorStatus());
    }

    // SMW-96: APPLICATION_NOT_SUBMITTED -> PENDING_REVIEW
    @Transactional
    public void submitApplication(Long userId) {
        move(userId, VendorAccountStatus.PENDING_REVIEW);
    }

    // SMW-105: PENDING_REVIEW -> APPROVED
    @Transactional
    public void approve(Long userId) {
        move(userId, VendorAccountStatus.APPROVED);
    }

    // SMW-105: PENDING_REVIEW -> REJECTED
    @Transactional
    public void reject(Long userId) {
        move(userId, VendorAccountStatus.REJECTED);
    }

    private void move(Long userId, VendorAccountStatus next) {
        User user = userRepository.findWithLockById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        VendorAccountStatus from = user.getVendorStatus();
        try {
            user.moveVendorStatus(next);
        } catch (InvalidVendorStatusTransitionException ex) {
            log.info("Vendor status move refused for user {}: {} -> {}", userId, from, next);
            throw ex;
        }
        userRepository.save(user);
        log.info("Vendor status of user {}: {} -> {}", userId, from, next);
    }

    private User find(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
