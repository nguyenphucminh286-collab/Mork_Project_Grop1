package vn.edu.fpt.savora.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.edu.fpt.savora.dto.response.AuthUserResponse;
import vn.edu.fpt.savora.exception.AppException;
import vn.edu.fpt.savora.exception.ErrorCode;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.security.filter.SessionSecurityBridgeFilter;
import vn.edu.fpt.savora.security.util.SecurityAuthorizationSupport;
import vn.edu.fpt.savora.service.AuthService;
import vn.edu.fpt.savora.service.UserActivityTrackingService;

import java.io.IOException;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final AuthService authService;
    private final UserActivityTrackingService userActivityTrackingService;
    private final UserRepository userRepository;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
            ObjectProvider<ClientRegistrationRepository> registrationRepository) throws Exception {

        // Bật CSRF dùng Cookie XSRF-TOKEN (HttpOnly=false để JS fetch/Thymeleaf form đều đọc & gửi được)
        CsrfTokenRequestAttributeHandler csrfRequestHandler = new CsrfTokenRequestAttributeHandler();
        csrfRequestHandler.setCsrfRequestAttributeName("_csrf");

        http.cors(Customizer.withDefaults())
            .csrf(csrf -> csrf
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .csrfTokenRequestHandler(csrfRequestHandler)
                .ignoringRequestMatchers("/api/auth/forgot-password/**", "/api/public/webhooks/**")
            )
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/assets/**", "/components/**", "/public/**", "/favicon.ico", "/error").permitAll()
                .requestMatchers("/", "/home", "/contact", "/login", "/register", "/forgot-password").permitAll()
                .requestMatchers("/qr/order", "/qr/table/**").permitAll()
                .requestMatchers("/oauth2/**", "/login/oauth2/**", "/logout").permitAll()
                .requestMatchers("/api/public/**", "/api/auth/**").permitAll()
                // Tách riêng phân hệ Bếp KDS: chỉ CHEF hoặc ADMIN được vào (chặn STAFF)
                .requestMatchers("/chef", "/chef/**", "/staff/kitchen", "/staff/kitchen/**",
                        "/api/staff/kitchen", "/api/staff/kitchen/**").hasAnyRole("CHEF", "ADMIN")
                // Hồ sơ nhân viên dùng chung cho STAFF, CHEF và ADMIN (chặn CUSTOMER)
                .requestMatchers("/staff/profile", "/staff/profile/**",
                        "/api/staff/profile", "/api/staff/profile/**").hasAnyRole("STAFF", "CHEF", "ADMIN")
                // Quầy bàn & thu ngân: chỉ STAFF hoặc ADMIN (chặn CHEF và CUSTOMER)
                .requestMatchers("/staff", "/staff/**", "/api/staff", "/api/staff/**").hasAnyRole("STAFF", "ADMIN")
                // Khu vực quản trị: chỉ ADMIN
                .requestMatchers("/admin", "/admin/**", "/api/admin", "/api/admin/**").hasRole("ADMIN")
                // Khu vực khách hàng: yêu cầu đã đăng nhập
                .requestMatchers("/customer", "/customer/**", "/api/customer", "/api/customer/**").authenticated()
                .anyRequest().authenticated()
            )
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) -> {
                    String path = SecurityAuthorizationSupport.normalizeRequestPath(request);
                    if (SecurityAuthorizationSupport.isApiRequest(path)) {
                        SecurityAuthorizationSupport.writeJsonResponse(
                                response, HttpServletResponse.SC_UNAUTHORIZED, "Please sign in to continue.");
                    } else {
                        response.sendRedirect("/login");
                    }
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    String path = SecurityAuthorizationSupport.normalizeRequestPath(request);
                    if (accessDeniedException instanceof CsrfException) {
                        boolean hasXsrfCookie = false;
                        if (request.getCookies() != null) {
                            for (jakarta.servlet.http.Cookie c : request.getCookies()) {
                                if ("XSRF-TOKEN".equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                                    hasXsrfCookie = true;
                                    break;
                                }
                            }
                        }
                        String xsrfHdr = request.getHeader("X-XSRF-TOKEN");
                        log.warn("[SecurityConfig][CSRF] {} {} rejected: {} | hasXsrfCookie={} | hasXsrfHeader={}",
                                request.getMethod(), path, accessDeniedException.getMessage(),
                                hasXsrfCookie, xsrfHdr != null && !xsrfHdr.isBlank());
                        if (SecurityAuthorizationSupport.isApiRequest(path)) {
                            SecurityAuthorizationSupport.writeJsonResponse(
                                    response, HttpServletResponse.SC_FORBIDDEN,
                                    "Invalid or missing CSRF security token. Please refresh the page and try again.");
                        } else {
                            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Invalid or missing CSRF security token.");
                        }
                        return;
                    }
                    if (SecurityAuthorizationSupport.isApiRequest(path)) {
                        SecurityAuthorizationSupport.writeJsonResponse(
                                response, HttpServletResponse.SC_FORBIDDEN,
                                "You do not have permission to access this resource.");
                    } else {
                        response.sendRedirect("/home");
                    }
                })
            )
            .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
            .addFilterBefore(new SessionSecurityBridgeFilter(userRepository), AuthorizationFilter.class);

        if (registrationRepository.getIfAvailable() != null) {
            http.oauth2Login(oauth -> oauth.loginPage("/login")
                .successHandler((request, response, authentication) -> {
                    try {
                        OAuth2User principal = (OAuth2User) authentication.getPrincipal();
                        AuthUserResponse user = authService.loginWithOAuth2(principal);
                        SecurityAuthorizationSupport.establishAuthenticatedSession(
                                request, request.getSession(true), user);
                        userActivityTrackingService.recordUserLogin(user, request);
                        response.sendRedirect(user.getRedirectUrl() != null ? user.getRedirectUrl() : "/home");
                    } catch (AppException | IllegalArgumentException ex) {
                        SecurityContextHolder.clearContext();
                        HttpSession session = request.getSession(false);
                        if (session != null) {
                            session.invalidate();
                        }
                        boolean locked = ex instanceof AppException appEx
                                && appEx.getErrorCode() == ErrorCode.ACCOUNT_LOCKED;
                        response.sendRedirect(locked ? "/login?locked=true" : "/login?error=oauth2_failed");
                    }
                }).failureUrl("/login?error=oauth2_failed"));
        }

        http.logout(logout -> logout.logoutUrl("/logout")
            .logoutSuccessUrl("/login?logout")
            .invalidateHttpSession(true)
            .clearAuthentication(true)
            .deleteCookies("JSESSIONID"));

        return http.build();
    }

    /**
     * Nạp giá trị CsrfToken sớm trên GET để Spring ghi cookie XSRF-TOKEN trước khi response commit.
     */
    private static final class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(
                HttpServletRequest request,
                HttpServletResponse response,
                FilterChain filterChain
        ) throws ServletException, IOException {
            String path = SecurityAuthorizationSupport.normalizeRequestPath(request);
            if (!SecurityAuthorizationSupport.isStaticResourcePath(path)) {
                CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
                if (csrfToken == null) {
                    csrfToken = (CsrfToken) request.getAttribute("_csrf");
                }
                if (csrfToken != null) {
                    csrfToken.getToken();
                }
            }
            filterChain.doFilter(request, response);
        }
    }
}
