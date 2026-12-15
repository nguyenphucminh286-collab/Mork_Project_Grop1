package vn.edu.fpt.savora.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.fpt.savora.dto.request.LoginRequest;
import vn.edu.fpt.savora.dto.response.AuthUserResponse;
import vn.edu.fpt.savora.entity.EmailVerification;
import vn.edu.fpt.savora.entity.Role;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.enums.UserStatus;
import vn.edu.fpt.savora.exception.AppException;
import vn.edu.fpt.savora.exception.ErrorCode;
import vn.edu.fpt.savora.exception.ForgotPasswordException;
import vn.edu.fpt.savora.mapper.AuthUserMapper;
import vn.edu.fpt.savora.repository.EmailVerificationRepository;
import vn.edu.fpt.savora.repository.RoleRepository;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.security.util.PasswordUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthForgotPasswordServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private EmailVerificationRepository emailVerificationRepository;
    @Mock
    private SavoraEmailService emailService;
    @Mock
    private AuthUserMapper authUserMapper;

    @InjectMocks
    private AuthService authService;

    private static final ZoneId ZONE = ZoneId.systemDefault();

    private Instant currentInstant;
    private User activeUser;
    private final List<EmailVerification> storedVerifications = new ArrayList<>();
    private final AtomicInteger nextVerificationId = new AtomicInteger(1);

    @BeforeEach
    void setUp() {
        currentInstant = Instant.parse("2026-11-30T07:00:00Z");
        authService.setClock(Clock.fixed(currentInstant, ZONE));

        storedVerifications.clear();
        nextVerificationId.set(1);

        Role customerRole = Role.builder()
                .roleId(2)
                .roleName("CUSTOMER")
                .build();

        activeUser = User.builder()
                .userId(10)
                .firstName("Minh")
                .lastName("Nguyen")
                .email("guest@savora.vn")
                .passwordHash(PasswordUtils.hashPassword("OldPass123"))
                .status(UserStatus.ACTIVE)
                .roles(new HashSet<>(Set.of(customerRole)))
                .build();

        lenient().when(userRepository.findByEmailIgnoreCase(anyString())).thenAnswer(inv -> {
            String email = inv.getArgument(0);
            if (email != null && email.trim().equalsIgnoreCase(activeUser.getEmail())) {
                return Optional.of(activeUser);
            }
            return Optional.empty();
        });
        lenient().when(userRepository.findByEmailForUpdate(anyString())).thenAnswer(inv -> {
            String email = inv.getArgument(0);
            if (email != null && email.trim().equalsIgnoreCase(activeUser.getEmail())) {
                return Optional.of(activeUser);
            }
            return Optional.empty();
        });

        lenient().when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        lenient().when(emailVerificationRepository.findByEmailIgnoreCaseAndIsUsedFalse(anyString()))
                .thenAnswer(inv -> {
                    String email = inv.getArgument(0);
                    return storedVerifications.stream()
                            .filter(v -> v.getEmail() != null
                                    && v.getEmail().equalsIgnoreCase(email)
                                    && !Boolean.TRUE.equals(v.getIsUsed()))
                            .collect(Collectors.toList());
                });

        lenient().when(emailVerificationRepository.findTopByEmailIgnoreCaseAndIsUsedFalseOrderByCreatedAtDesc(anyString()))
                .thenAnswer(inv -> {
                    String email = inv.getArgument(0);
                    return storedVerifications.stream()
                            .filter(v -> v.getEmail() != null
                                    && v.getEmail().equalsIgnoreCase(email)
                                    && !Boolean.TRUE.equals(v.getIsUsed()))
                            .max(Comparator.comparing(
                                            EmailVerification::getCreatedAt,
                                            Comparator.nullsFirst(Comparator.naturalOrder()))
                                    .thenComparing(
                                            EmailVerification::getVerificationId,
                                            Comparator.nullsFirst(Comparator.naturalOrder())));
                });

        lenient().when(emailVerificationRepository.saveAll(anyIterable())).thenAnswer(inv -> {
            Iterable<EmailVerification> items = inv.getArgument(0);
            List<EmailVerification> saved = new ArrayList<>();
            items.forEach(saved::add);
            return saved;
        });

        lenient().when(emailVerificationRepository.saveAndFlush(any(EmailVerification.class)))
                .thenAnswer(inv -> {
                    EmailVerification ev = inv.getArgument(0);
                    if (ev.getCreatedAt() == null) {
                        ev.setCreatedAt(LocalDateTime.ofInstant(currentInstant, ZONE));
                    }
                    if (ev.getVerificationId() == null) {
                        ev.setVerificationId(nextVerificationId.getAndIncrement());
                        storedVerifications.add(ev);
                    } else if (storedVerifications.stream()
                            .noneMatch(existing -> ev.getVerificationId().equals(existing.getVerificationId()))) {
                        storedVerifications.add(ev);
                    }
                    return ev;
                });

        lenient().when(authUserMapper.toResponse(any(User.class))).thenAnswer(inv -> {
            User user = inv.getArgument(0);
            return AuthUserResponse.builder()
                    .userId(user.getUserId())
                    .fullName(user.getFirstName() + " " + user.getLastName())
                    .email(user.getEmail())
                    .build();
        });
    }

    private void advanceSeconds(long seconds) {
        currentInstant = currentInstant.plusSeconds(seconds);
        authService.setClock(Clock.fixed(currentInstant, ZONE));
    }

    @Test
    void sendPasswordResetOtp_sends90SecondOtpAndAllowsOnly1Resend() {
        Map<String, Object> first = authService.sendPasswordResetOtp("  GUEST@savora.vn  ");
        assertEquals(90, first.get("expireSeconds"));
        assertEquals(1, first.get("resendsRemaining"));

        List<EmailVerification> firstActive = storedVerifications.stream()
                .filter(v -> !Boolean.TRUE.equals(v.getIsUsed()))
                .toList();
        assertEquals(1, firstActive.size());
        EmailVerification otp1 = firstActive.get(0);
        assertEquals(90L, Duration.between(otp1.getCreatedAt(), otp1.getExpiredAt()).getSeconds());

        // Inside 20s cooldown
        advanceSeconds(10);
        ForgotPasswordException cooldownEx = assertThrows(
                ForgotPasswordException.class,
                () -> authService.sendPasswordResetOtp("guest@savora.vn"));
        assertEquals("OTP_COOLDOWN", cooldownEx.getErrorCode());

        // Past 20s cooldown -> 1 resend allowed, invalidates OTP #1
        advanceSeconds(11);
        Map<String, Object> resend = authService.sendPasswordResetOtp("guest@savora.vn");
        assertEquals(0, resend.get("resendsRemaining"));
        assertTrue(Boolean.TRUE.equals(otp1.getIsUsed()));

        verify(emailService, times(2)).sendPasswordResetOtpEmail(
                anyString(),
                eq("guest@savora.vn"),
                anyString(),
                eq(AuthService.OTP_EXPIRATION_SECONDS));

        // 3rd send in same 15m cycle must be blocked even after cooldown
        advanceSeconds(25);
        ForgotPasswordException limitEx = assertThrows(
                ForgotPasswordException.class,
                () -> authService.sendPasswordResetOtp("guest@savora.vn"));
        assertEquals("OTP_RESEND_LIMIT_REACHED", limitEx.getErrorCode());
        verify(emailService, times(2)).sendPasswordResetOtpEmail(anyString(), anyString(), anyString(), anyInt());

        // After 15m cycle window expires, a fresh cycle starts with 1 resend available again
        advanceSeconds(AuthService.OTP_CYCLE_WINDOW_MINUTES * 60L);
        Map<String, Object> newCycle = authService.sendPasswordResetOtp("guest@savora.vn");
        assertEquals(1, newCycle.get("resendsRemaining"));
    }

    @Test
    void sendPasswordResetOtp_rejectsUnknownAndLockedAccounts() {
        IllegalArgumentException unknownEx = assertThrows(
                IllegalArgumentException.class,
                () -> authService.sendPasswordResetOtp("unknown@savora.vn"));
        assertEquals("No Savora account found with this email address.", unknownEx.getMessage());

        activeUser.setStatus(UserStatus.LOCKED);
        AppException lockedEx = assertThrows(
                AppException.class,
                () -> authService.sendPasswordResetOtp("guest@savora.vn"));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, lockedEx.getErrorCode());

        verify(emailService, never()).sendPasswordResetOtpEmail(anyString(), anyString(), anyString(), anyInt());
    }

    @Test
    void verifyAndReset_rejectsExpiredOtpAfter90Seconds() {
        authService.sendPasswordResetOtp("guest@savora.vn");

        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendPasswordResetOtpEmail(
                anyString(),
                eq("guest@savora.vn"),
                otpCaptor.capture(),
                eq(AuthService.OTP_EXPIRATION_SECONDS));
        String otp = otpCaptor.getValue();

        advanceSeconds(AuthService.OTP_EXPIRATION_SECONDS);

        ForgotPasswordException verifyEx = assertThrows(
                ForgotPasswordException.class,
                () -> authService.verifyPasswordResetOtp("guest@savora.vn", otp));
        assertEquals("OTP_EXPIRED", verifyEx.getErrorCode());

        ForgotPasswordException resetEx = assertThrows(
                ForgotPasswordException.class,
                () -> authService.resetPasswordWithOtp("guest@savora.vn", otp, "NewPass123", "NewPass123"));
        assertEquals("OTP_EXPIRED", resetEx.getErrorCode());
    }

    @Test
    void verifyAndReset_modeBWarningsAt3AndDailyLockAt4UnlocksNextDayWhileLoginWorks() {
        authService.sendPasswordResetOtp("guest@savora.vn");

        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendPasswordResetOtpEmail(
                anyString(),
                eq("guest@savora.vn"),
                otpCaptor.capture(),
                eq(AuthService.OTP_EXPIRATION_SECONDS));
        String otp1 = otpCaptor.getValue();
        String wrongOtp = "000000".equals(otp1) ? "999999" : "000000";

        // Attempt 1: incorrect
        ForgotPasswordException ex1 = assertThrows(
                ForgotPasswordException.class,
                () -> authService.verifyPasswordResetOtp("guest@savora.vn", wrongOtp));
        assertEquals("OTP_INCORRECT", ex1.getErrorCode());
        assertEquals(1, activeUser.getOtpFailedCountToday());

        // Attempt 2: yellow warning
        ForgotPasswordException ex2 = assertThrows(
                ForgotPasswordException.class,
                () -> authService.verifyPasswordResetOtp("guest@savora.vn", wrongOtp));
        assertEquals("OTP_WARNING", ex2.getErrorCode());
        assertEquals(2, activeUser.getOtpFailedCountToday());

        // Attempt 3: critical warning & active OTP invalidated
        ForgotPasswordException ex3 = assertThrows(
                ForgotPasswordException.class,
                () -> authService.verifyPasswordResetOtp("guest@savora.vn", wrongOtp));
        assertEquals("OTP_CRITICAL_WARNING", ex3.getErrorCode());
        assertEquals(3, activeUser.getOtpFailedCountToday());
        assertTrue(Boolean.TRUE.equals(ex3.getDetails().get("otpInvalidated")));

        ForgotPasswordException invalidatedEx = assertThrows(
                ForgotPasswordException.class,
                () -> authService.verifyPasswordResetOtp("guest@savora.vn", otp1));
        assertEquals("OTP_INVALIDATED", invalidatedEx.getErrorCode());

        // Use 1 resend allowance; failedToday remains 3
        advanceSeconds(25);
        authService.sendPasswordResetOtp("guest@savora.vn");
        assertEquals(3, activeUser.getOtpFailedCountToday());

        // Attempt 4 (> 3): locks password reset for the rest of today
        ForgotPasswordException lockEx = assertThrows(
                ForgotPasswordException.class,
                () -> authService.verifyPasswordResetOtp("guest@savora.vn", wrongOtp));
        assertEquals("OTP_DAILY_LOCKED", lockEx.getErrorCode());
        assertTrue(Boolean.TRUE.equals(lockEx.getDetails().get("dailyLocked")));
        assertNotNull(activeUser.getOtpLockedUntil());

        assertTrue(Boolean.TRUE.equals(authService.getForgotPasswordStatus("guest@savora.vn").get("dailyLocked")));

        ForgotPasswordException blockedSend = assertThrows(
                ForgotPasswordException.class,
                () -> authService.sendPasswordResetOtp("guest@savora.vn"));
        assertEquals("OTP_DAILY_LOCKED", blockedSend.getErrorCode());

        // Normal password sign-in must STILL work while forgot-password is locked today
        LoginRequest existingLogin = new LoginRequest();
        existingLogin.setEmail("guest@savora.vn");
        existingLogin.setPassword("OldPass123");
        AuthUserResponse loginRes = authService.login(existingLogin);
        assertEquals("guest@savora.vn", loginRes.getEmail());

        // Advance into next calendar day -> daily lock clears automatically
        advanceSeconds(24 * 60 * 60L);
        assertFalse(Boolean.TRUE.equals(authService.getForgotPasswordStatus("guest@savora.vn").get("dailyLocked")));
        assertDoesNotThrow(() -> authService.sendPasswordResetOtp("guest@savora.vn"));
        assertEquals(0, activeUser.getOtpFailedCountToday());
    }

    @Test
    void resetPasswordWithOtp_updatesBCryptHashClearsDailyCountersAndAllowsNewLogin() {
        authService.sendPasswordResetOtp("guest@savora.vn");

        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendPasswordResetOtpEmail(
                anyString(),
                eq("guest@savora.vn"),
                otpCaptor.capture(),
                eq(AuthService.OTP_EXPIRATION_SECONDS));
        String otp = otpCaptor.getValue();
        String wrongOtp = "000000".equals(otp) ? "999999" : "000000";

        // 1 wrong try recorded today
        assertThrows(ForgotPasswordException.class, () -> authService.verifyPasswordResetOtp("guest@savora.vn", wrongOtp));
        assertEquals(1, activeUser.getOtpFailedCountToday());

        AppException mismatchEx = assertThrows(
                AppException.class,
                () -> authService.resetPasswordWithOtp("guest@savora.vn", otp, "NewStrongPass99", "DifferentPass99"));
        assertEquals(ErrorCode.PASSWORD_MISMATCH, mismatchEx.getErrorCode());

        assertDoesNotThrow(() -> authService.verifyPasswordResetOtp("guest@savora.vn", otp));
        authService.resetPasswordWithOtp("guest@savora.vn", otp, "NewStrongPass99", "NewStrongPass99");

        assertTrue(PasswordUtils.checkPassword("NewStrongPass99", activeUser.getPasswordHash()));
        assertFalse(PasswordUtils.checkPassword("OldPass123", activeUser.getPasswordHash()));
        assertTrue(storedVerifications.stream().allMatch(v -> Boolean.TRUE.equals(v.getIsUsed())));
        assertEquals(0, activeUser.getOtpFailedCountToday());
        assertEquals(0, activeUser.getOtpCycleSendCount());
        assertNull(activeUser.getOtpLockedUntil());

        LoginRequest newLogin = new LoginRequest();
        newLogin.setEmail("guest@savora.vn");
        newLogin.setPassword("NewStrongPass99");
        AuthUserResponse loginResponse = authService.login(newLogin);
        assertEquals("guest@savora.vn", loginResponse.getEmail());

        LoginRequest oldLogin = new LoginRequest();
        oldLogin.setEmail("guest@savora.vn");
        oldLogin.setPassword("OldPass123");
        AppException invalidCredEx = assertThrows(
                AppException.class,
                () -> authService.login(oldLogin));
        assertEquals(ErrorCode.INVALID_CREDENTIALS, invalidCredEx.getErrorCode());
    }

    @Test
    void updateUserProfile_validatesPhoneAndReturnsRefreshedAuthUser() {
        when(userRepository.findById(10)).thenReturn(Optional.of(activeUser));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(authUserMapper.toResponse(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            return AuthUserResponse.builder()
                    .userId(u.getUserId())
                    .fullName((u.getFirstName() + " " + u.getLastName()).trim())
                    .email(u.getEmail())
                    .phone(u.getPhone())
                    .build();
        });

        IllegalArgumentException badPhone = assertThrows(IllegalArgumentException.class,
                () -> authService.updateUserProfile(10, Map.of("firstName", "Long", "lastName", "Tran", "phone", "123")));
        assertTrue(badPhone.getMessage().contains("valid phone"));

        AuthUserResponse updated = authService.updateUserProfile(10, Map.of(
                "firstName", "Long",
                "lastName", "Tran",
                "phone", "+84 901 234 567",
                "gender", "MALE",
                "address", "Hoa Lac, Hanoi"
        ));
        assertEquals("Long Tran", updated.getFullName());
        assertEquals("+84 901 234 567", updated.getPhone());
        assertEquals("Hoa Lac, Hanoi", activeUser.getAddress());
    }

    @Test
    void changePassword_verifiesCurrentPasswordAndHashesNewPassword() {
        when(userRepository.findById(10)).thenReturn(Optional.of(activeUser));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        IllegalArgumentException wrongCurrent = assertThrows(IllegalArgumentException.class,
                () -> authService.changePassword(10, "WrongPass1", "NewPass99", "NewPass99"));
        assertTrue(wrongCurrent.getMessage().contains("incorrect"));

        IllegalArgumentException mismatch = assertThrows(IllegalArgumentException.class,
                () -> authService.changePassword(10, "OldPass123", "NewPass99", "OtherPass99"));
        assertTrue(mismatch.getMessage().contains("does not match"));

        authService.changePassword(10, "OldPass123", "NewPass99", "NewPass99");
        assertTrue(PasswordUtils.checkPassword("NewPass99", activeUser.getPasswordHash()));
        assertFalse(PasswordUtils.checkPassword("OldPass123", activeUser.getPasswordHash()));
    }
}
