package vn.edu.fpt.savora.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.fpt.savora.security.util.PasswordUtils;
import vn.edu.fpt.savora.dto.request.LoginRequest;
import vn.edu.fpt.savora.dto.request.RegisterRequest;
import vn.edu.fpt.savora.dto.response.AuthUserResponse;
import vn.edu.fpt.savora.enums.Gender;
import vn.edu.fpt.savora.enums.UserStatus;
import vn.edu.fpt.savora.entity.EmailVerification;
import vn.edu.fpt.savora.entity.Role;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.repository.EmailVerificationRepository;
import vn.edu.fpt.savora.repository.RoleRepository;
import vn.edu.fpt.savora.mapper.AuthUserMapper;
import vn.edu.fpt.savora.exception.AppException;
import vn.edu.fpt.savora.exception.ErrorCode;
import vn.edu.fpt.savora.exception.ForgotPasswordException;
import vn.edu.fpt.savora.repository.UserRepository;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Handles authentication business logic for Email/Password, Google OAuth2 sign-in, and OTP password recovery.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    public static final int OTP_EXPIRATION_SECONDS = 90;
    public static final int OTP_RESEND_COOLDOWN_SECONDS = 20;
    public static final int OTP_MAX_RESENDS_PER_CYCLE = 1;
    public static final int OTP_CYCLE_WINDOW_MINUTES = 15;
    public static final int OTP_WARNING_THRESHOLD = 3;
    public static final int OTP_DAILY_LOCK_THRESHOLD = 4;

    private static final DateTimeFormatter UNLOCK_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm 'on' dd/MM/yyyy");

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final SavoraEmailService emailService;
    private final AuthUserMapper authUserMapper;

    private final SecureRandom secureRandom = new SecureRandom();
    private Clock clock = Clock.systemDefaultZone();

    void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    public AuthUserResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("Invalid email or password."));

        if (!PasswordUtils.checkPassword(request.getPassword(), user.getPasswordHash())) {
            throw new AppException(ErrorCode.INVALID_CREDENTIALS);
        }

        if (user.getStatus() == UserStatus.LOCKED) {
            throw new AppException(ErrorCode.ACCOUNT_LOCKED);
        }

        if (user.getStatus() == UserStatus.PENDING) {
            throw new AppException(ErrorCode.ACCOUNT_PENDING);
        }

        return buildAuthUserResponse(user);
    }

    /**
     * Register a new Customer account in MySQL
     */
    @Transactional
    public AuthUserResponse register(RegisterRequest request) {
        String email = request.getEmail().trim().toLowerCase();

        if (!request.getPassword().equals(request.getConfirmPassword())) {
            throw new AppException(ErrorCode.PASSWORD_MISMATCH);
        }

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new AppException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }

        Role customerRole = roleRepository.findByRoleName("CUSTOMER")
                .orElseGet(() -> roleRepository.save(
                        Role.builder().roleName("CUSTOMER").description("Customer").build()
                ));

        Gender genderEnum = Gender.OTHER;
        if (request.getGender() != null && !request.getGender().isBlank()) {
            try {
                genderEnum = Gender.valueOf(request.getGender().trim().toUpperCase());
            } catch (IllegalArgumentException ignored) {
                genderEnum = Gender.OTHER;
            }
        }

        User newUser = User.builder()
                .firstName(request.getFirstName().trim())
                .lastName(request.getLastName().trim())
                .email(email)
                .phone(request.getPhone() != null ? request.getPhone().trim() : null)
                .passwordHash(PasswordUtils.hashPassword(request.getPassword()))
                .avatarUrl("https://res.cloudinary.com/dej5mxdrt/image/upload/v1780061324/OIP_dbbjuo.jpg")
                .gender(genderEnum)
                .status(UserStatus.ACTIVE)
                .roles(Set.of(customerRole))
                .build();

        User savedUser = userRepository.save(newUser);
        return buildAuthUserResponse(savedUser);
    }

    /**
     * Handles Google OAuth2 sign-in and user provisioning.
     */
    @Transactional
    public AuthUserResponse loginWithOAuth2(OAuth2User oauth2User) {
        String email = oauth2User.getAttribute("email");
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Google account did not provide an email address.");
        }
        String normalizedEmail = email.trim().toLowerCase();

        String givenName = oauth2User.getAttribute("given_name");
        String familyName = oauth2User.getAttribute("family_name");
        String fullNameAttr = oauth2User.getAttribute("name");
        Object pictureAttr = oauth2User.getAttribute("picture");
        String picture = (pictureAttr instanceof String str && !str.isBlank()) ? str : null;

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);

        if (user == null) {
            Role customerRole = roleRepository.findByRoleName("CUSTOMER")
                    .orElseGet(() -> roleRepository.save(
                            Role.builder().roleName("CUSTOMER").description("Customer").build()
                    ));

            String firstName = (familyName != null && !familyName.isBlank()) ? familyName : "Customer";
            String lastName = (givenName != null && !givenName.isBlank())
                    ? givenName
                    : (fullNameAttr != null ? fullNameAttr : "Savora");

            user = User.builder()
                    .firstName(firstName)
                    .lastName(lastName)
                    .email(normalizedEmail)
                    .passwordHash(PasswordUtils.hashPassword(UUID.randomUUID().toString()))
                    .avatarUrl(picture != null ? picture : "https://res.cloudinary.com/dej5mxdrt/image/upload/v1780061324/OIP_dbbjuo.jpg")
                    .gender(Gender.OTHER)
                    .status(UserStatus.ACTIVE)
                    .roles(Set.of(customerRole))
                    .build();

            user = userRepository.save(user);
        } else {
            if (user.getStatus() == UserStatus.LOCKED) {
                throw new AppException(ErrorCode.ACCOUNT_LOCKED);
            }
            if (user.getStatus() == UserStatus.PENDING) {
                throw new AppException(ErrorCode.ACCOUNT_PENDING);
            }
            if (picture != null && !picture.isBlank()) {
                user.setAvatarUrl(picture);
                user = userRepository.save(user);
            }
        }

        return buildAuthUserResponse(user);
    }

    private AuthUserResponse buildAuthUserResponse(User user) {
        Role primaryRole = user.getRoles().stream().findFirst()
                .orElseGet(() -> Role.builder().roleId(2).roleName("CUSTOMER").build());

        AuthUserResponse result = authUserMapper.toResponse(user);
        result.setRoleId(primaryRole.getRoleId());
        result.setRoleName(primaryRole.getRoleName());
        String redirect = "/home";
        if ("ADMIN".equalsIgnoreCase(primaryRole.getRoleName()) || Integer.valueOf(1).equals(primaryRole.getRoleId())) {
            redirect = "/admin/dashboard";
        } else if ("STAFF".equalsIgnoreCase(primaryRole.getRoleName()) || Integer.valueOf(3).equals(primaryRole.getRoleId())) {
            redirect = "/staff/tables";
        } else if ("CHEF".equalsIgnoreCase(primaryRole.getRoleName()) || Integer.valueOf(4).equals(primaryRole.getRoleId())) {
            redirect = "/staff/kitchen";
        }
        result.setRedirectUrl(redirect);
        return result;
    }

    /**
     * Update authenticated user's profile fields and return refreshed session DTO.
     */
    @Transactional
    public AuthUserResponse updateUserProfile(Integer userId, Map<String, String> payload) {
        if (userId == null) {
            throw new IllegalArgumentException("Please sign in to update your profile.");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found."));
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new IllegalArgumentException("This account is locked.");
        }

        if (payload != null) {
            if (payload.containsKey("firstName")) {
                String firstName = payload.get("firstName") == null ? "" : payload.get("firstName").trim();
                if (firstName.isEmpty()) {
                    throw new IllegalArgumentException("First name cannot be empty.");
                }
                if (firstName.length() > 100) {
                    throw new IllegalArgumentException("First name must not exceed 100 characters.");
                }
                user.setFirstName(firstName);
            }

            if (payload.containsKey("lastName")) {
                String lastName = payload.get("lastName") == null ? "" : payload.get("lastName").trim();
                if (lastName.isEmpty()) {
                    throw new IllegalArgumentException("Last name cannot be empty.");
                }
                if (lastName.length() > 100) {
                    throw new IllegalArgumentException("Last name must not exceed 100 characters.");
                }
                user.setLastName(lastName);
            }

            if (payload.containsKey("phone")) {
                String phone = payload.get("phone") == null ? "" : payload.get("phone").trim();
                if (phone.isEmpty()) {
                    user.setPhone(null);
                } else {
                    String digitsOnly = phone.replaceAll("\\D", "");
                    if (!phone.matches("^[0-9+\\s()-]{8,20}$") || digitsOnly.length() < 8 || digitsOnly.length() > 15) {
                        throw new IllegalArgumentException("Please enter a valid phone number (8-15 digits).");
                    }
                    user.setPhone(phone);
                }
            }

            if (payload.containsKey("address")) {
                String address = payload.get("address") == null ? "" : payload.get("address").trim();
                if (address.length() > 500) {
                    throw new IllegalArgumentException("Address must not exceed 500 characters.");
                }
                user.setAddress(address.isEmpty() ? null : address);
            }

            if (payload.containsKey("gender") && payload.get("gender") != null && !payload.get("gender").isBlank()) {
                try {
                    user.setGender(Gender.valueOf(payload.get("gender").trim().toUpperCase()));
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException("Invalid gender selection.");
                }
            }
        }

        User saved = userRepository.saveAndFlush(user);
        return buildAuthUserResponse(saved);
    }

    /**
     * Verify current password and update password hash for authenticated user.
     */
    @Transactional
    public void changePassword(Integer userId, String currentPassword, String newPassword, String confirmPassword) {
        if (userId == null) {
            throw new IllegalArgumentException("Please sign in to change your password.");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found."));
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new IllegalArgumentException("This account is locked.");
        }
        if (user.getPasswordHash() == null || user.getPasswordHash().isBlank()) {
            throw new IllegalArgumentException("Password sign-in is not configured for this account. Use Forgot Password instead.");
        }
        if (currentPassword == null || currentPassword.isEmpty()) {
            throw new IllegalArgumentException("Current password is required.");
        }
        if (!PasswordUtils.checkPassword(currentPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("Current password is incorrect.");
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalArgumentException("New password must be at least 6 characters.");
        }
        if (newPassword.length() > 100) {
            throw new IllegalArgumentException("New password must not exceed 100 characters.");
        }
        if (newPassword.equals(currentPassword)) {
            throw new IllegalArgumentException("New password must be different from your current password.");
        }
        if (confirmPassword == null || !newPassword.equals(confirmPassword)) {
            throw new IllegalArgumentException("New password confirmation does not match.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        user.setPasswordHash(PasswordUtils.hashPassword(newPassword));
        user.setOtpFailedDate(now.toLocalDate());
        user.setOtpFailedCountToday(0);
        user.setOtpLockedUntil(null);
        user.setOtpCycleStartedAt(null);
        user.setOtpCycleSendCount(0);
        userRepository.saveAndFlush(user);
    }

    /**
     * Check whether an email currently has an active daily forgot-password lockout (safe background status check).
     */
    @Transactional(noRollbackFor = {ForgotPasswordException.class, IllegalArgumentException.class, AppException.class})
    public Map<String, Object> getForgotPasswordStatus(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return Map.of("dailyLocked", false);
        }
        String email = rawEmail.trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        if (user == null || user.getStatus() == UserStatus.LOCKED) {
            return Map.of("dailyLocked", false);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (syncDailyOtpState(user, now)) {
            userRepository.saveAndFlush(user);
        }
        if (isDailyLocked(user, now)) {
            String unlockLabel = formatUnlockLabel(user.getOtpLockedUntil());
            return buildAttemptDetails(
                    email,
                    safeInt(user.getOtpFailedCountToday()),
                    0,
                    "locked",
                    true,
                    true,
                    unlockLabel);
        }
        return Map.of("dailyLocked", false);
    }

    /**
     * Step 1: Validate account, enforce daily lock & 1-resend cycle limit + 20s cooldown, and email a 90s 6-digit OTP.
     */
    // Rollback OTP nếu gửi email thất bại; chỉ giữ trạng thái khi gặp ForgotPasswordException (cooldown/khóa)
    @Transactional(noRollbackFor = {ForgotPasswordException.class})
    public Map<String, Object> sendPasswordResetOtp(String rawEmail) {
        LocalDateTime now = LocalDateTime.now(clock);
        String email = normalizeEmail(rawEmail);
        User user = requireRecoverableUser(email, now);

        int maxSendsPerCycle = 1 + OTP_MAX_RESENDS_PER_CYCLE;
        if (user.getOtpCycleStartedAt() == null
                || !now.isBefore(user.getOtpCycleStartedAt().plusMinutes(OTP_CYCLE_WINDOW_MINUTES))) {
            user.setOtpCycleStartedAt(now);
            user.setOtpCycleSendCount(0);
        }

        int sendsInCycle = safeInt(user.getOtpCycleSendCount());
        if (sendsInCycle >= maxSendsPerCycle) {
            LocalDateTime cycleResetAt = user.getOtpCycleStartedAt().plusMinutes(OTP_CYCLE_WINDOW_MINUTES);
            long remainingSec = Math.max(1L, Duration.between(now, cycleResetAt).getSeconds());
            long waitMinutes = (remainingSec + 59L) / 60L;
            Map<String, Object> details = buildAttemptDetails(
                    email, safeInt(user.getOtpFailedCountToday()), 0, "warning", false, false, null);
            details.put("waitMinutes", waitMinutes);
            throw new ForgotPasswordException(
                    "OTP_RESEND_LIMIT_REACHED",
                    "Resend limit reached (1/1 already used). Please check your Spam folder or wait "
                            + waitMinutes + " minute(s) before starting a new OTP request.",
                    details);
        }

        emailVerificationRepository.findTopByEmailIgnoreCaseAndIsUsedFalseOrderByCreatedAtDesc(email)
                .ifPresent(latest -> {
                    if (latest.getCreatedAt() != null) {
                        long elapsedSec = Duration.between(latest.getCreatedAt(), now).getSeconds();
                        if (elapsedSec >= 0 && elapsedSec < OTP_RESEND_COOLDOWN_SECONDS) {
                            long waitSec = OTP_RESEND_COOLDOWN_SECONDS - elapsedSec;
                            Map<String, Object> details = buildAttemptDetails(
                                    email,
                                    safeInt(user.getOtpFailedCountToday()),
                                    Math.max(0, maxSendsPerCycle - sendsInCycle),
                                    "warning",
                                    false,
                                    false,
                                    null);
                            details.put("cooldownRemaining", waitSec);
                            throw new ForgotPasswordException(
                                    "OTP_COOLDOWN",
                                    "Please wait " + waitSec + " seconds before requesting another OTP code.",
                                    details);
                        }
                    }
                });

        List<EmailVerification> oldUnused = emailVerificationRepository.findByEmailIgnoreCaseAndIsUsedFalse(email);
        if (!oldUnused.isEmpty()) {
            for (EmailVerification old : oldUnused) {
                old.setIsUsed(true);
            }
            emailVerificationRepository.saveAll(oldUnused);
        }

        int updatedSendCount = sendsInCycle + 1;
        user.setOtpCycleSendCount(updatedSendCount);
        userRepository.saveAndFlush(user);

        String otpCode = String.format("%06d", secureRandom.nextInt(1_000_000));
        EmailVerification verification = EmailVerification.builder()
                .email(email)
                .otpCode(otpCode)
                .expiredAt(now.plusSeconds(OTP_EXPIRATION_SECONDS))
                .isUsed(false)
                .createdAt(now)
                .build();
        emailVerificationRepository.saveAndFlush(verification);

        String recipientName = ((user.getFirstName() != null ? user.getFirstName() : "") + " "
                + (user.getLastName() != null ? user.getLastName() : "")).trim();
        emailService.sendPasswordResetOtpEmail(recipientName, email, otpCode, OTP_EXPIRATION_SECONDS);

        int resendsRemaining = Math.max(0, maxSendsPerCycle - updatedSendCount);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("email", email);
        response.put("expireSeconds", OTP_EXPIRATION_SECONDS);
        response.put("cooldownSeconds", OTP_RESEND_COOLDOWN_SECONDS);
        response.put("resendsRemaining", resendsRemaining);
        response.put("maxResends", OTP_MAX_RESENDS_PER_CYCLE);
        response.put("failedToday", safeInt(user.getOtpFailedCountToday()));
        response.put("warningThreshold", OTP_WARNING_THRESHOLD);
        response.put("dailyLockThreshold", OTP_DAILY_LOCK_THRESHOLD);
        return response;
    }

    /**
     * Step 2: Check that the 6-digit OTP matches, is within 90s TTL, and enforce Mode B escalating warnings / daily lock.
     */
    @Transactional(noRollbackFor = {ForgotPasswordException.class, IllegalArgumentException.class, AppException.class})
    public Map<String, Object> verifyPasswordResetOtp(String rawEmail, String rawOtpCode) {
        LocalDateTime now = LocalDateTime.now(clock);
        String email = normalizeEmail(rawEmail);
        User user = requireRecoverableUser(email, now);

        EmailVerification active = findActiveOtpOrThrow(user, email, now);
        validateOtpMatch(user, active, rawOtpCode, now);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("email", email);
        result.put("verified", true);
        result.put("failedToday", safeInt(user.getOtpFailedCountToday()));
        result.put("resendsRemaining", computeResendsRemaining(user, now));
        return result;
    }

    /**
     * Step 3: Re-verify active OTP, update BCrypt password hash, clear daily counters, and mark OTP single-use.
     */
    @Transactional(noRollbackFor = {ForgotPasswordException.class, IllegalArgumentException.class, AppException.class})
    public void resetPasswordWithOtp(String rawEmail, String rawOtpCode, String newPassword, String confirmPassword) {
        String email = normalizeEmail(rawEmail);
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalArgumentException("New password must be at least 6 characters long.");
        }
        if (!newPassword.equals(confirmPassword)) {
            throw new AppException(ErrorCode.PASSWORD_MISMATCH);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        User user = requireRecoverableUser(email, now);

        EmailVerification active = findActiveOtpOrThrow(user, email, now);
        validateOtpMatch(user, active, rawOtpCode, now);

        user.setPasswordHash(PasswordUtils.hashPassword(newPassword));
        user.setOtpFailedDate(now.toLocalDate());
        user.setOtpFailedCountToday(0);
        user.setOtpLockedUntil(null);
        user.setOtpCycleStartedAt(null);
        user.setOtpCycleSendCount(0);
        userRepository.saveAndFlush(user);

        active.setIsUsed(true);
        emailVerificationRepository.saveAndFlush(active);
    }

    private String normalizeEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new IllegalArgumentException("Please enter your email address.");
        }
        return rawEmail.trim().toLowerCase();
    }

    private User requireRecoverableUser(String email, LocalDateTime now) {
        // Khóa ghi (PESSIMISTIC_WRITE) để chống race condition tăng số lần nhập sai OTP / gửi OTP song song
        User user = userRepository.findByEmailForUpdate(email)
                .orElseThrow(() -> new IllegalArgumentException("No Savora account found with this email address."));
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new AppException(ErrorCode.ACCOUNT_LOCKED);
        }
        if (syncDailyOtpState(user, now)) {
            userRepository.saveAndFlush(user);
        }
        if (isDailyLocked(user, now)) {
            String unlockLabel = formatUnlockLabel(user.getOtpLockedUntil());
            throw new ForgotPasswordException(
                    "OTP_DAILY_LOCKED",
                    "Too many incorrect OTP attempts (>3). Password recovery is locked until " + unlockLabel + ".",
                    buildAttemptDetails(
                            email,
                            safeInt(user.getOtpFailedCountToday()),
                            0,
                            "locked",
                            true,
                            true,
                            unlockLabel));
        }
        return user;
    }

    private boolean syncDailyOtpState(User user, LocalDateTime now) {
        boolean changed = false;
        LocalDate today = now.toLocalDate();
        if (user.getOtpLockedUntil() != null && !now.isBefore(user.getOtpLockedUntil())) {
            user.setOtpLockedUntil(null);
            user.setOtpFailedCountToday(0);
            user.setOtpFailedDate(today);
            user.setOtpCycleSendCount(0);
            user.setOtpCycleStartedAt(null);
            changed = true;
        } else if (user.getOtpFailedDate() == null || !today.equals(user.getOtpFailedDate())) {
            if (safeInt(user.getOtpFailedCountToday()) != 0 || user.getOtpFailedDate() != null) {
                changed = true;
            }
            user.setOtpFailedDate(today);
            user.setOtpFailedCountToday(0);
        }
        return changed;
    }

    private boolean isDailyLocked(User user, LocalDateTime now) {
        return user.getOtpLockedUntil() != null && now.isBefore(user.getOtpLockedUntil());
    }

    private int computeResendsRemaining(User user, LocalDateTime now) {
        int maxSendsPerCycle = 1 + OTP_MAX_RESENDS_PER_CYCLE;
        if (user.getOtpCycleStartedAt() == null
                || !now.isBefore(user.getOtpCycleStartedAt().plusMinutes(OTP_CYCLE_WINDOW_MINUTES))) {
            return OTP_MAX_RESENDS_PER_CYCLE;
        }
        return Math.max(0, maxSendsPerCycle - safeInt(user.getOtpCycleSendCount()));
    }

    private EmailVerification findActiveOtpOrThrow(User user, String normalizedEmail, LocalDateTime now) {
        int failedToday = safeInt(user.getOtpFailedCountToday());
        int resendsRemaining = computeResendsRemaining(user, now);

        EmailVerification verification = emailVerificationRepository
                .findTopByEmailIgnoreCaseAndIsUsedFalseOrderByCreatedAtDesc(normalizedEmail)
                .orElseThrow(() -> new ForgotPasswordException(
                        "OTP_INVALIDATED",
                        resendsRemaining > 0
                                ? "No active verification code found. Please click Resend Code (1 left) to get a fresh OTP."
                                : "No active verification code found and your resend allowance (1/1) has been used for this cycle.",
                        buildAttemptDetails(
                                normalizedEmail, failedToday, resendsRemaining, "warning", true, false, null)));

        if (verification.getExpiredAt() == null || !verification.getExpiredAt().isAfter(now)) {
            throw new ForgotPasswordException(
                    "OTP_EXPIRED",
                    resendsRemaining > 0
                            ? "This verification code expired after 1 minute 30 seconds (01:30). Click Resend Code (1 left) to receive a replacement OTP."
                            : "This verification code expired after 1 minute 30 seconds (01:30), and your resend allowance (1/1) has already been used.",
                    buildAttemptDetails(
                            normalizedEmail, failedToday, resendsRemaining, "error", false, false, null));
        }

        return verification;
    }

    private void validateOtpMatch(User user, EmailVerification verification, String rawOtp, LocalDateTime now) {
        String code = rawOtp != null ? rawOtp.trim() : "";
        if (code.equals(verification.getOtpCode())) {
            return;
        }

        LocalDate today = now.toLocalDate();
        int failedToday = safeInt(user.getOtpFailedCountToday()) + 1;
        user.setOtpFailedDate(today);
        user.setOtpFailedCountToday(failedToday);
        int resendsRemaining = computeResendsRemaining(user, now);

        if (failedToday == 1) {
            userRepository.saveAndFlush(user);
            throw new ForgotPasswordException(
                    "OTP_INCORRECT",
                    "Incorrect verification code (1/3). 2 attempts remaining before security warning.",
                    buildAttemptDetails(user.getEmail(), failedToday, resendsRemaining, "error", false, false, null));
        }
        if (failedToday == 2) {
            userRepository.saveAndFlush(user);
            throw new ForgotPasswordException(
                    "OTP_WARNING",
                    "Warning (2/3): Incorrect verification code. Only 1 attempt left before critical security warning!",
                    buildAttemptDetails(user.getEmail(), failedToday, resendsRemaining, "warning", false, false, null));
        }
        if (failedToday == OTP_WARNING_THRESHOLD) {
            verification.setIsUsed(true);
            emailVerificationRepository.saveAndFlush(verification);
            userRepository.saveAndFlush(user);
            throw new ForgotPasswordException(
                    "OTP_CRITICAL_WARNING",
                    "CRITICAL WARNING (3/3): Incorrect OTP entered 3 times. Current OTP has been cancelled. One more wrong attempt today will LOCK password reset until tomorrow!",
                    buildAttemptDetails(user.getEmail(), failedToday, resendsRemaining, "critical", true, false, null));
        }

        LocalDateTime unlockAt = today.plusDays(1).atStartOfDay();
        String unlockLabel = formatUnlockLabel(unlockAt);
        user.setOtpLockedUntil(unlockAt);
        userRepository.saveAndFlush(user);
        verification.setIsUsed(true);
        emailVerificationRepository.saveAndFlush(verification);

        throw new ForgotPasswordException(
                "OTP_DAILY_LOCKED",
                "Too many incorrect OTP attempts (>3). Password reset has been locked until " + unlockLabel + ".",
                buildAttemptDetails(user.getEmail(), failedToday, 0, "locked", true, true, unlockLabel));
    }

    private Map<String, Object> buildAttemptDetails(
            String email,
            int failedToday,
            int resendsRemaining,
            String warningTone,
            boolean otpInvalidated,
            boolean dailyLocked,
            String unlockAt) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("email", email);
        map.put("failedToday", failedToday);
        map.put("warningThreshold", OTP_WARNING_THRESHOLD);
        map.put("dailyLockThreshold", OTP_DAILY_LOCK_THRESHOLD);
        map.put("resendsRemaining", resendsRemaining);
        map.put("warningTone", warningTone);
        map.put("otpInvalidated", otpInvalidated);
        map.put("dailyLocked", dailyLocked);
        if (unlockAt != null) {
            map.put("unlockAt", unlockAt);
        }
        return map;
    }

    private String formatUnlockLabel(LocalDateTime unlockAt) {
        return unlockAt != null ? unlockAt.format(UNLOCK_TIME_FMT) : "00:00 tomorrow";
    }

    private int safeInt(Integer value) {
        return value != null ? value : 0;
    }

    /**
     * Kiểm tra tài khoản trong phiên hiện tại còn ACTIVE hay không (dùng cho /api/auth/me).
     */
    @Transactional(readOnly = true)
    public AuthUserResponse getActiveUserIfValid(Integer userId) {
        if (userId == null) {
            return null;
        }
        return userRepository.findById(userId)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .map(this::buildAuthUserResponse)
                .orElse(null);
    }
}
