package com.startmywedding.modules.user.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.dto.UserSummary;
import com.startmywedding.modules.user.dto.response.UserResponse;
import com.startmywedding.modules.user.entity.User;
import com.startmywedding.modules.user.event.PasswordChangedEvent;
import com.startmywedding.modules.user.entity.UserStatus;
import com.startmywedding.modules.user.entity.VendorAccountStatus;
import com.startmywedding.modules.user.repository.UserRepository;

/**
 * The only way other modules read or create users.
 */
@Service
public class UserService {

    public static final String EMAIL_ALREADY_REGISTERED = "Email already registered";

    // BCrypt only uses the first 72 bytes and Spring refuses longer passwords.
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public UserResponse createUser(String email, String rawPassword, String fullName, String phone, Role role) {
        User user = newUser(email, rawPassword, fullName, phone, role);
        if (role == Role.VENDOR) {
            user.startVendorRegistration();
        }
        return save(user);
    }

    /**
     * Couple sign-up (SMW-94). The caller has already checked the request: names are trimmed and
     * valid, the phone is normalised (+94XXXXXXXXX) and the terms were accepted at termsAcceptedAt.
     * Full name becomes "Bride & Groom". Same 409 as createUser for a taken email.
     */
    @Transactional
    public UserResponse createCouple(String email, String rawPassword, String brideName, String groomName,
            String phone, Instant termsAcceptedAt) {
        String bride = brideName.trim();
        String groom = groomName.trim();
        User user = newUser(email, rawPassword, bride + " & " + groom, phone, Role.COUPLE);
        user.setCoupleNames(bride, groom);
        user.setTermsAcceptedAt(termsAcceptedAt);
        return save(user);
    }

    // Shared by createUser and createCouple; nothing is saved yet
    private User newUser(String email, String rawPassword, String fullName, String phone, Role role) {
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateResourceException(EMAIL_ALREADY_REGISTERED);
        }
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new BadRequestException("Password is too long");
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setFullName(fullName.trim());
        user.setPhone(phone == null || phone.isBlank() ? null : phone.trim());
        user.setRole(role);
        return user;
    }

    private UserResponse save(User user) {
        try {
            return toResponse(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException ex) {
            // Two sign-ups with the same email at the same moment: the unique index wins.
            throw new DuplicateResourceException(EMAIL_ALREADY_REGISTERED);
        }
    }

    /**
     * Saves a new BCrypt hash. Callers check who may do this (e.g. a valid reset link).
     * The "password changed" email goes out after the commit (PasswordChangedEmailListener).
     */
    @Transactional
    public void changePassword(Long userId, String rawPassword) {
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new BadRequestException("Password is too long");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        userRepository.save(user);
        eventPublisher.publishEvent(
                new PasswordChangedEvent(user.getId(), user.getEmail(), user.getFullName(), Instant.now()));
    }

    /**
     * Vendor re-apply (SMW-90): new password, name and phone, email unverified again, status
     * back to EMAIL_NOT_VERIFIED. Only from EMAIL_NOT_VERIFIED, APPLICATION_NOT_SUBMITTED or
     * REJECTED (the status rules refuse the rest). No login needed, so it sends no
     * "password changed" email; the caller emails a new code. Old application data stays.
     */
    @Transactional
    public UserResponse restartVendorRegistration(Long userId, String rawPassword, String fullName, String phone) {
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new BadRequestException("Password is too long");
        }
        User user = userRepository.findWithLockById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        // Checked again under the lock: a disabled account is never reopened
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new DuplicateResourceException(EMAIL_ALREADY_REGISTERED);
        }
        user.moveVendorStatus(VendorAccountStatus.EMAIL_NOT_VERIFIED);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setFullName(fullName.trim());
        user.setPhone(phone == null || phone.isBlank() ? null : phone.trim());
        user.setEmailVerified(false);
        return toResponse(userRepository.save(user));
    }

    /**
     * Sets email_verified. Returns true if it changed, false if it was already verified.
     * A vendor also moves on to APPLICATION_NOT_SUBMITTED (SMW-90).
     */
    @Transactional
    public boolean markEmailVerified(Long userId) {
        User user = userRepository.findWithLockById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.isEmailVerified()) {
            return false;
        }
        user.setEmailVerified(true);
        if (user.getVendorStatus() == VendorAccountStatus.EMAIL_NOT_VERIFIED) {
            user.moveVendorStatus(VendorAccountStatus.APPLICATION_NOT_SUBMITTED);
        }
        userRepository.save(user);
        return true;
    }

    @Transactional(readOnly = true)
    public Optional<UserAccount> findAccountByEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }
        return userRepository.findByEmail(normalizeEmail(email)).map(UserService::toAccount);
    }

    @Transactional(readOnly = true)
    public Optional<UserAccount> findAccountById(Long id) {
        return userRepository.findById(id).map(UserService::toAccount);
    }

    // For the public RSVP page (SMW-125): the two names and nothing else about the user
    @Transactional(readOnly = true)
    public Optional<CoupleNames> findCoupleNames(Long userId) {
        return userRepository.findById(userId)
                .map(user -> new CoupleNames(user.getBrideName(), user.getGroomName()));
    }

    // Couple names for a list of users in one query, by user id (SMW-134). Unknown ids are left out.
    @Transactional(readOnly = true)
    public Map<Long, CoupleNames> findCoupleNamesByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId,
                        user -> new CoupleNames(user.getBrideName(), user.getGroomName())));
    }

    /**
     * Only for the demo couple in DevVendorSeeder (SMW-156): fills the empty names, one that is
     * already there stays. Returns true if something changed; does nothing for other roles.
     */
    @Transactional
    public boolean fillEmptyCoupleNames(Long userId, String brideName, String groomName) {
        User user = userRepository.findWithLockById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        boolean noBride = user.getBrideName() == null || user.getBrideName().isBlank();
        boolean noGroom = user.getGroomName() == null || user.getGroomName().isBlank();
        if (user.getRole() != Role.COUPLE || (!noBride && !noGroom)) {
            return false;
        }
        user.setCoupleNames(noBride ? brideName : user.getBrideName(), noGroom ? groomName : user.getGroomName());
        userRepository.save(user);
        return true;
    }

    // Names and roles for a list of users in one query, by user id (SMW-138). Unknown ids are left out.
    @Transactional(readOnly = true)
    public Map<Long, UserSummary> findSummaries(Collection<Long> ids) {
        return userRepository.findAllById(ids).stream()
                .map(user -> new UserSummary(user.getId(), user.getFullName(), user.getRole()))
                .collect(Collectors.toMap(UserSummary::id, Function.identity()));
    }

    @Transactional(readOnly = true)
    public UserResponse getById(Long id) {
        return userRepository.findById(id)
                .map(UserService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    @Transactional(readOnly = true)
    public boolean existsByEmail(String email) {
        return userRepository.existsByEmail(normalizeEmail(email));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static UserAccount toAccount(User user) {
        return new UserAccount(user.getId(), user.getEmail(), user.getPasswordHash(), user.getRole(),
                user.getFullName(), user.getStatus() == UserStatus.ACTIVE, user.getVendorStatus());
    }

    private static UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getRole(), user.getFullName(),
                user.getPhone(), user.getStatus().name(), user.isEmailVerified(), user.getCreatedAt(),
                user.getVendorStatus(), user.getBrideName(), user.getGroomName());
    }
}
