package vn.edu.fpt.savora.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.repository.EmailVerificationRepository;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.security.util.PasswordUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;

/**
 * Kiểm thử P1-A cho VĐ-SEC-07(P1) (bỏ plain-text password fallback)
 * và VĐ-DB-03 (rollback OTP khi gửi SMTP thất bại trong sendPasswordResetOtp).
 */
@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_otp_rollback_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class AuthPasswordResetSecurityIntegrationTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmailVerificationRepository emailVerificationRepository;

    @MockitoBean
    private SavoraEmailService emailService;

    @Test
    void passwordUtilsRejectsPlainTextAndAcceptsBcryptOnly() {
        assertFalse(PasswordUtils.checkPassword("123456", "123456"),
                "Plain-text password comparison must be completely rejected");
        String bcrypt = PasswordUtils.hashPassword("123456");
        assertTrue(PasswordUtils.checkPassword("123456", bcrypt));
        assertFalse(PasswordUtils.checkPassword("wrong", bcrypt));
    }

    @Test
    void sendPasswordResetOtpRollsBackWhenSmtpFailsSoUserCanRetryImmediately() {
        String email = "customer@savora.vn";
        User before = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        before.setOtpCycleStartedAt(null);
        before.setOtpCycleSendCount(0);
        before.setOtpFailedCountToday(0);
        before.setOtpLockedUntil(null);
        userRepository.saveAndFlush(before);
        emailVerificationRepository.deleteAll();

        doThrow(new IllegalArgumentException("SMTP connection timed out"))
                .when(emailService)
                .sendPasswordResetOtpEmail(anyString(), anyString(), anyString(), anyInt());

        assertThrows(IllegalArgumentException.class, () -> authService.sendPasswordResetOtp(email));

        // Transaction phải rollback hoàn toàn: không lưu OTP rác, không lưu chu kỳ resend
        assertTrue(emailVerificationRepository.findByEmailIgnoreCaseAndIsUsedFalse(email).isEmpty(),
                "OTP verification record must be rolled back on SMTP failure");
        User afterFailure = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertNull(afterFailure.getOtpCycleStartedAt(), "OTP cycle timestamp must roll back when SMTP fails");
        assertEquals(0, afterFailure.getOtpCycleSendCount() == null ? 0 : afterFailure.getOtpCycleSendCount());

        // Khi SMTP hoạt động lại, người dùng gửi lại ngay được mà không bị kẹt cooldown 60s
        doNothing().when(emailService)
                .sendPasswordResetOtpEmail(anyString(), anyString(), anyString(), anyInt());
        Map<String, Object> result = authService.sendPasswordResetOtp(email);
        assertEquals(1, emailVerificationRepository.findByEmailIgnoreCaseAndIsUsedFalse(email).size());
        assertEquals(20, ((Number) result.get("cooldownSeconds")).intValue());
    }
}
