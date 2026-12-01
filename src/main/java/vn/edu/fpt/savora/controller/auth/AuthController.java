package vn.edu.fpt.savora.controller.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import vn.edu.fpt.savora.common.ApiResponse;
import vn.edu.fpt.savora.dto.request.ForgotPasswordRequest;
import vn.edu.fpt.savora.dto.request.LoginRequest;
import vn.edu.fpt.savora.dto.request.RegisterRequest;
import vn.edu.fpt.savora.dto.request.ResetPasswordRequest;
import vn.edu.fpt.savora.dto.request.VerifyOtpRequest;
import vn.edu.fpt.savora.dto.response.AuthUserResponse;
import vn.edu.fpt.savora.security.util.SecurityAuthorizationSupport;
import vn.edu.fpt.savora.service.AuthService;
import vn.edu.fpt.savora.service.UserActivityTrackingService;

import java.util.Map;

/**
 * Authentication REST API (Email/Password sign-in, registration, Google OAuth2, and sign-out).
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final UserActivityTrackingService userActivityTrackingService;

    @PostMapping("/login")
    public ApiResponse<AuthUserResponse> login(@Valid @RequestBody LoginRequest request, HttpSession session, HttpServletRequest req) {
        if (session != null && session.getAttribute("userId") != null) {
            return ApiResponse.error("You are already signed in. Please sign out first.");
        }
        AuthUserResponse authUser = authService.login(request);
        SecurityAuthorizationSupport.establishAuthenticatedSession(req, session, authUser);
        userActivityTrackingService.recordUserLogin(authUser, req);
        return ApiResponse.ok("Signed in successfully!", authUser);
    }

    @PostMapping("/register")
    public ApiResponse<AuthUserResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpSession session,
            HttpServletRequest req
    ) {
        if (session != null && session.getAttribute("userId") != null) {
            return ApiResponse.error("You are already signed in. Please sign out first.");
        }
        AuthUserResponse authUser = authService.register(request);
        SecurityAuthorizationSupport.establishAuthenticatedSession(req, session, authUser);
        return ApiResponse.ok("Account created successfully!", authUser);
    }

    @GetMapping("/me")
    public ApiResponse<AuthUserResponse> getCurrentUser(
            HttpSession session,
            Authentication authentication,
            HttpServletRequest req
    ) {
        Object rawUserId = session != null ? session.getAttribute("userId") : null;
        if (rawUserId instanceof Integer userId) {
            AuthUserResponse activeUser = authService.getActiveUserIfValid(userId);
            if (activeUser == null) {
                SecurityAuthorizationSupport.clearAuthentication(req, session);
                return ApiResponse.error("Your account has been locked or deactivated.");
            }
            session.setAttribute("authUser", activeUser);
            return ApiResponse.ok(activeUser);
        }

        AuthUserResponse authUser = null;
        if (authentication != null && authentication.getPrincipal() instanceof OAuth2User oauth2User) {
            authUser = authService.loginWithOAuth2(oauth2User);
            SecurityAuthorizationSupport.establishAuthenticatedSession(req, session, authUser);
        }
        if (authUser == null) {
            return ApiResponse.error("Not signed in");
        }
        return ApiResponse.ok(authUser);
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpSession session, HttpServletRequest req) {
        SecurityAuthorizationSupport.clearAuthentication(req, session);
        return ApiResponse.ok("Signed out successfully", null);
    }

    @GetMapping("/csrf")
    public ApiResponse<Map<String, Object>> getCsrfToken(HttpServletRequest req) {
        CsrfToken token = (CsrfToken) req.getAttribute(CsrfToken.class.getName());
        if (token == null) {
            token = (CsrfToken) req.getAttribute("_csrf");
        }
        String value = token != null && token.getToken() != null ? token.getToken() : "";
        return ApiResponse.ok(Map.of("token", value));
    }

    @GetMapping("/forgot-password/status")
    public ApiResponse<Map<String, Object>> getForgotPasswordStatus(@RequestParam(required = false) String email) {
        return ApiResponse.ok(authService.getForgotPasswordStatus(email));
    }

    @PostMapping("/forgot-password/send-otp")
    public ApiResponse<Map<String, Object>> sendForgotPasswordOtp(@Valid @RequestBody ForgotPasswordRequest request) {
        Map<String, Object> data = authService.sendPasswordResetOtp(request.getEmail());
        int resendsLeft = data.get("resendsRemaining") instanceof Number n ? n.intValue() : 0;
        String suffix = resendsLeft > 0
                ? " (Valid for 1 minute 30 seconds; 1 resend available if not received.)"
                : " (Valid for 1 minute 30 seconds; 1/1 resend allowance used.)";
        return ApiResponse.ok("A 6-digit verification code has been sent to " + data.get("email") + "." + suffix, data);
    }

    @PostMapping("/forgot-password/verify-otp")
    public ApiResponse<Map<String, Object>> verifyForgotPasswordOtp(@Valid @RequestBody VerifyOtpRequest request) {
        Map<String, Object> data = authService.verifyPasswordResetOtp(request.getEmail(), request.getOtpCode());
        return ApiResponse.ok("Verification code confirmed!", data);
    }

    @PostMapping("/forgot-password/reset")
    public ApiResponse<Void> resetForgotPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPasswordWithOtp(
                request.getEmail(),
                request.getOtpCode(),
                request.getNewPassword(),
                request.getConfirmPassword()
        );
        return ApiResponse.ok("Password updated successfully! Please sign in with your new password.", null);
    }
}
