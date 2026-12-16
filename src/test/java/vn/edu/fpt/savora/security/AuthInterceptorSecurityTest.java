package vn.edu.fpt.savora.security;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.edu.fpt.savora.dto.response.AuthUserResponse;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.enums.UserStatus;
import vn.edu.fpt.savora.repository.UserRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Kiểm thử tích hợp toàn bộ ma trận bảo mật VĐ-SEC-01 & VĐ-SEC-02:
 * - Chặn truy cập ẩn danh /admin, /staff, /chef và hậu tố tĩnh giả mạo (.css).
 * - Tách quyền STAFF vs CHEF vs CUSTOMER vs ADMIN trên cả Spring Security và AuthInterceptor.
 * - Bật kiểm tra CSRF trên các request thay đổi dữ liệu và phát hành cookie XSRF-TOKEN.
 * - Thu hồi phiên realtime khi tài khoản bị Admin khóa.
 */
@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_sec_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class AuthInterceptorSecurityTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private UserRepository userRepository;

    private MockMvc securedMockMvc;
    private MockMvc mvcOnlyMockMvc;

    @BeforeEach
    void setUp() {
        securedMockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        mvcOnlyMockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    private MockHttpSession sessionForEmail(String email, int roleId, String roleName) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", user.getUserId());
        session.setAttribute("roleId", roleId);
        session.setAttribute("roleName", roleName);
        session.setAttribute("fullName", (user.getFirstName() + " " + user.getLastName()).trim());
        return session;
    }

    @Test
    void anonymousAccessToProtectedPagesAndApisIsBlockedIncludingNoSlashAndFakeSuffix() throws Exception {
        String[] protectedPages = {
                "/admin", "/admin/", "/admin/dashboard",
                "/staff", "/staff/", "/staff/tables",
                "/chef", "/chef/", "/staff/kitchen",
                "/staff/profile", "/customer/reservations"
        };
        for (String uri : protectedPages) {
            securedMockMvc.perform(get(uri))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));

            mvcOnlyMockMvc.perform(get(uri))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));
        }

        // Đường dẫn giả mạo đuôi .css phải bị chặn (302 ở SecurityConfig), không lọt qua suffix bypass
        securedMockMvc.perform(get("/admin.css"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mvcOnlyMockMvc.perform(get("/api/admin/ai-settings;evil.css"))
                .andExpect(status().isUnauthorized());

        // Tài nguyên tĩnh thật trong /assets/** vẫn tải bình thường
        securedMockMvc.perform(get("/assets/js/common/api.js"))
                .andExpect(status().isOk());

        String[] getProtectedApis = {
                "/api/admin/overview", "/api/admin/ai-settings",
                "/api/staff/tables", "/api/staff/kitchen/items",
                "/api/customer/reservations"
        };
        for (String api : getProtectedApis) {
            securedMockMvc.perform(get(api))
                    .andExpect(status().isUnauthorized());

            mvcOnlyMockMvc.perform(get(api))
                    .andExpect(status().isUnauthorized());
        }
        securedMockMvc.perform(post("/api/staff/profile").with(csrf()))
                .andExpect(status().isUnauthorized());
        mvcOnlyMockMvc.perform(post("/api/staff/profile"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void chefAndStaffRolesAreStrictlySeparatedAcrossPagesAndApis() throws Exception {
        MockHttpSession chefSession = sessionForEmail("chef@savora.vn", 4, "CHEF");
        MockHttpSession staffSession = sessionForEmail("staff@savora.vn", 3, "STAFF");
        MockHttpSession customerSession = sessionForEmail("customer@savora.vn", 2, "CUSTOMER");
        MockHttpSession adminSession = sessionForEmail("admin@savora.vn", 1, "ADMIN");

        // CHEF được vào KDS & profile, bị chặn khỏi Waiter POS và Admin
        securedMockMvc.perform(get("/chef").session(chefSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/staff/kitchen").session(chefSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/staff/profile").session(chefSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/api/staff/kitchen/items").session(chefSession)).andExpect(status().isOk());

        securedMockMvc.perform(get("/staff").session(chefSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/staff/tables").session(chefSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/admin").session(chefSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/api/staff/tables").session(chefSession)).andExpect(status().isForbidden());
        securedMockMvc.perform(post("/api/staff/tables/T1-B01/checkout").with(csrf()).session(chefSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isForbidden());
        securedMockMvc.perform(delete("/api/staff/order-items/1").with(csrf()).session(chefSession))
                .andExpect(status().isForbidden());
        mvcOnlyMockMvc.perform(get("/api/staff/tables").session(chefSession)).andExpect(status().isForbidden());

        // STAFF được vào Waiter POS & profile, bị chặn khỏi Chef KDS và Admin
        securedMockMvc.perform(get("/staff").session(staffSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/staff/tables").session(staffSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/staff/profile").session(staffSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/api/staff/tables").session(staffSession)).andExpect(status().isOk());

        securedMockMvc.perform(get("/chef").session(staffSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/staff/kitchen").session(staffSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/admin").session(staffSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/api/staff/kitchen/items").session(staffSession)).andExpect(status().isForbidden());
        securedMockMvc.perform(post("/api/staff/kitchen/items/1/status").with(csrf()).session(staffSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"READY\"}"))
                .andExpect(status().isForbidden());
        mvcOnlyMockMvc.perform(get("/api/staff/kitchen/items").session(staffSession)).andExpect(status().isForbidden());

        // CUSTOMER bị chặn khỏi tất cả Admin, Waiter, Chef, Staff Profile
        securedMockMvc.perform(get("/admin").session(customerSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/staff").session(customerSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/chef").session(customerSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/staff/profile").session(customerSession)).andExpect(redirectedUrl("/home"));
        securedMockMvc.perform(get("/api/admin/overview").session(customerSession)).andExpect(status().isForbidden());
        securedMockMvc.perform(post("/api/staff/profile").with(csrf()).session(customerSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"firstName\":\"Test\"}"))
                .andExpect(status().isForbidden());
        securedMockMvc.perform(get("/customer/reservations").session(customerSession)).andExpect(status().isOk());

        // ADMIN truy cập hợp lệ toàn bộ cổng quản trị và vận hành
        securedMockMvc.perform(get("/admin").session(adminSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/admin/dashboard").session(adminSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/api/admin/ai-settings").session(adminSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/api/staff/tables").session(adminSession)).andExpect(status().isOk());
        securedMockMvc.perform(get("/api/staff/kitchen/items").session(adminSession)).andExpect(status().isOk());
    }

    @Test
    void csrfProtectionRejectsMissingTokenAndIssuesXsrfCookieOnGet() throws Exception {
        MvcResult loginPage = securedMockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie xsrfCookie = loginPage.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(xsrfCookie, "GET /login must issue XSRF-TOKEN cookie for forms and JS fetch()");
        assertFalse(xsrfCookie.getValue().isBlank());

        // Thiếu CSRF token -> 403 Forbidden cho cả API public, API admin và form login
        securedMockMvc.perform(post("/api/public/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"What vouchers do you have?\"}"))
                .andExpect(status().isForbidden());

        MockHttpSession adminSession = sessionForEmail("admin@savora.vn", 1, "ADMIN");
        securedMockMvc.perform(post("/api/admin/ai-settings")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"modelName\":\"gemini-2.5-flash\"}"))
                .andExpect(status().isForbidden());

        securedMockMvc.perform(post("/login")
                        .param("email", "customer@savora.vn")
                        .param("password", "123456"))
                .andExpect(status().isForbidden());

        // Gửi đúng cookie XSRF-TOKEN + header X-XSRF-TOKEN (giống SavoraApp.fetchApi) -> cho qua
        securedMockMvc.perform(post("/api/public/chatbot/ask")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"What vouchers do you have?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // GET /forgot-password cũng phải cấp cookie XSRF-TOKEN và cho phép POST /api/auth/forgot-password/send-otp khi kèm header
        MvcResult forgotPage = securedMockMvc.perform(get("/forgot-password"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie forgotXsrf = forgotPage.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(forgotXsrf, "GET /forgot-password must issue XSRF-TOKEN cookie");
        securedMockMvc.perform(post("/api/auth/forgot-password/send-otp")
                        .cookie(forgotXsrf)
                        .header("X-XSRF-TOKEN", forgotXsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"missing-test@savora.vn\"}"))
                .andExpect(status().isBadRequest());

        MvcResult csrfEndpoint = securedMockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();
        Cookie apiXsrf = csrfEndpoint.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(apiXsrf, "GET /api/auth/csrf must issue XSRF-TOKEN cookie");

        // Login xoay session ID chống session fixation
        MockHttpSession preLoginSession = new MockHttpSession();
        String oldSessionId = preLoginSession.getId();
        securedMockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .session(preLoginSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"customer@savora.vn\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roleName").value("CUSTOMER"));
        assertNotEquals(oldSessionId, preLoginSession.getId(), "Session ID must rotate after login");
    }

    @Test
    void lockedAccountSessionIsInvalidatedRealtimeAcrossProtectedAndAuthMeEndpoints() throws Exception {
        User customer = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
        MockHttpSession customerSession = sessionForEmail("customer@savora.vn", 2, "CUSTOMER");

        securedMockMvc.perform(get("/api/customer/reservations").session(customerSession))
                .andExpect(status().isOk());

        customer.setStatus(UserStatus.LOCKED);
        userRepository.saveAndFlush(customer);
        try {
            securedMockMvc.perform(get("/api/customer/reservations").session(customerSession))
                    .andExpect(status().isForbidden());

            assertTrue(customerSession.isInvalid(), "Locked user session must be invalidated");

            MockHttpSession secondSession = sessionForEmail("customer@savora.vn", 2, "CUSTOMER");
            securedMockMvc.perform(get("/api/auth/me").session(secondSession))
                    .andExpect(status().isForbidden());
        } finally {
            customer.setStatus(UserStatus.ACTIVE);
            userRepository.saveAndFlush(customer);
        }
    }

    @Test
    void customerProfileAndPasswordEndpoints_syncSessionAndEnforceSecurity() throws Exception {
        User customer = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
        String origFirstName = customer.getFirstName();
        String origLastName = customer.getLastName();
        String origPhone = customer.getPhone();
        String origPasswordHash = customer.getPasswordHash();

        try {
            MockHttpSession customerSession = sessionForEmail("customer@savora.vn", 2, "CUSTOMER");

            // Dedicated Customer Profile template renders instead of staff waiter-profile
            MvcResult pageRes = securedMockMvc.perform(get("/customer/profile").session(customerSession))
                    .andExpect(status().isOk())
                    .andReturn();
            String html = pageRes.getResponse().getContentAsString();
            assertTrue(html.contains("customer-profile-form"));
            assertTrue(html.contains("customer-password-form"));
            assertFalse(html.contains("Staff Profile — Savora Waiter Portal"));

            // CUSTOMER blocked from staff password endpoint
            securedMockMvc.perform(post("/api/staff/profile/password")
                            .with(csrf())
                            .session(customerSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"123456\",\"newPassword\":\"654321\",\"confirmPassword\":\"654321\"}"))
                    .andExpect(status().isForbidden());

            // Invalid phone rejected with 400
            securedMockMvc.perform(post("/api/customer/profile")
                            .with(csrf())
                            .session(customerSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"firstName\":\"Guest\",\"lastName\":\"Tester\",\"phone\":\"abc\"}"))
                    .andExpect(status().isBadRequest());

            // Valid profile update refreshes BOTH session.fullName and session.authUser
            securedMockMvc.perform(post("/api/customer/profile")
                            .with(csrf())
                            .session(customerSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"firstName\":\"Minh\",\"lastName\":\"Customer\",\"phone\":\"0901 999 888\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.fullName").value("Minh Customer"));

            assertEquals("Minh Customer", customerSession.getAttribute("fullName"));
            AuthUserResponse refreshed = (AuthUserResponse) customerSession.getAttribute("authUser");
            assertNotNull(refreshed);
            assertEquals("Minh Customer", refreshed.getFullName());
            assertEquals("0901 999 888", refreshed.getPhone());

            // Wrong current password rejected; matching current password updates cleanly
            securedMockMvc.perform(post("/api/customer/profile/password")
                            .with(csrf())
                            .session(customerSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"wrongpw\",\"newPassword\":\"newpass123\",\"confirmPassword\":\"newpass123\"}"))
                    .andExpect(status().isBadRequest());

            securedMockMvc.perform(post("/api/customer/profile/password")
                            .with(csrf())
                            .session(customerSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"123456\",\"newPassword\":\"newpass123\",\"confirmPassword\":\"newpass123\"}"))
                    .andExpect(status().isOk());

            // Verify new password works on login
            securedMockMvc.perform(post("/api/auth/login")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"customer@savora.vn\",\"password\":\"newpass123\"}"))
                    .andExpect(status().isOk());
        } finally {
            User reset = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
            reset.setFirstName(origFirstName);
            reset.setLastName(origLastName);
            reset.setPhone(origPhone);
            reset.setPasswordHash(origPasswordHash);
            userRepository.saveAndFlush(reset);
        }
    }

    @Test
    void adminDashboardAndUploadSupportCsrfRecovery() throws Exception {
        MockHttpSession adminSession = sessionForEmail("admin@savora.vn", 1, "ADMIN");

        MvcResult dashRes = securedMockMvc.perform(get("/admin/dashboard").session(adminSession))
                .andExpect(status().isOk())
                .andReturn();
        String dashHtml = dashRes.getResponse().getContentAsString();
        assertTrue(dashHtml.contains("<meta name=\"_csrf\" content=\""), "Admin dashboard must expose meta _csrf");
        assertTrue(dashHtml.contains("/assets/js/common/api.js?v=9"));
        assertTrue(dashHtml.contains("/assets/js/admin/admin.js?v=22"));

        MockMultipartFile dummyFile = new MockMultipartFile(
                "file", "bad.txt", "text/plain", "not-an-image".getBytes());

        // Missing CSRF token -> 403 CSRF
        securedMockMvc.perform(multipart("/api/admin/upload-image")
                        .file(dummyFile)
                        .param("folder", "savora/dishes")
                        .session(adminSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("CSRF")));

        // Valid CSRF token -> passes CsrfFilter and reaches controller validation (400 on bad.txt)
        securedMockMvc.perform(multipart("/api/admin/upload-image")
                        .file(dummyFile)
                        .param("folder", "savora/dishes")
                        .with(csrf())
                        .session(adminSession))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Unsupported image extension")));
    }
}
