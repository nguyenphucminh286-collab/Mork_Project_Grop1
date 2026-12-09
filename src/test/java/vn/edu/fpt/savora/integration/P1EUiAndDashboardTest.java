package vn.edu.fpt.savora.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.repository.UserRepository;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Kiểm thử UI/Frontend tích hợp cho nhóm P1-E (VĐ-UI-02, VĐ-UI-04) & P1-D UI:
 * - Mobile drawer toggle trên header công khai không phá vỡ layout sticky.
 * - Bộ lọc ngày, phân trang hóa đơn, form voucher đầy đủ trên Admin Dashboard.
 * - Quy tắc CSS tránh Toast bị Chatbot che khuất và ẩn Sidebar khi in hóa đơn.
 */
@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_p1e_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class P1EUiAndDashboardTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private UserRepository userRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private Path resolveAsset(String relativePath) {
        Path direct = Path.of(relativePath);
        return Files.exists(direct) ? direct : Path.of("Mork_Project_Grop1", relativePath);
    }

    @Test
    void homeAndAdminViewsExposeMobileNavDepositControlsOrderDateFiltersAndPrintRules() throws Exception {
        mockMvc.perform(get("/home"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"mobile-nav-toggle\"")))
                .andExpect(content().string(containsString("id=\"site-mobile-nav\"")))
                .andExpect(content().string(containsString("id=\"pasgo-preorder-dish\"")))
                .andExpect(content().string(containsString("id=\"btn-open-preorder-menu\"")))
                .andExpect(content().string(containsString("id=\"pasgo-preorder-menu-modal\"")))
                .andExpect(content().string(containsString("id=\"pasgo-preorder-confirm-modal\"")))
                .andExpect(content().string(containsString("id=\"btn-preorder-confirm-agree\"")))
                .andExpect(content().string(containsString("id=\"pasgo-deposit-box\"")))
                .andExpect(content().string(containsString("id=\"pasgo-deposit-method\"")))
                .andExpect(content().string(containsString("id=\"pasgo-qr-deposit-modal\"")));

        User admin = userRepository.findByEmailIgnoreCase("admin@savora.vn").orElseThrow();
        MockHttpSession adminSession = new MockHttpSession();
        adminSession.setAttribute("userId", admin.getUserId());
        adminSession.setAttribute("roleId", 1);
        adminSession.setAttribute("roleName", "ADMIN");
        adminSession.setAttribute("fullName", "Admin Savora");

        mockMvc.perform(get("/admin/dashboard").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"adm-order-from\"")))
                .andExpect(content().string(containsString("id=\"adm-order-to\"")))
                .andExpect(content().string(containsString("id=\"adm-orders-pagination\"")))
                .andExpect(content().string(containsString("id=\"adm-voucher-qty\"")))
                .andExpect(content().string(containsString("id=\"adm-voucher-start\"")))
                .andExpect(content().string(containsString("id=\"adm-voucher-end\"")))
                .andExpect(content().string(containsString("id=\"adm-voucher-status\"")))
                .andExpect(content().string(containsString("id=\"tab-wallet-approvals\"")));

        String globalCss = Files.readString(resolveAsset("src/main/resources/static/assets/css/public/global.css"));
        assertTrue(globalCss.contains(".header__menu-btn"));
        assertTrue(globalCss.contains(".header__nav.is-mobile-open"));

        String homeCss = Files.readString(resolveAsset("src/main/resources/static/assets/css/public/home.css"));
        assertTrue(homeCss.contains("top: 94px;"));
        assertTrue(homeCss.contains("z-index: 2950;"));
        assertTrue(homeCss.contains(".preorder-modal__scroll"));

        String homeJs = Files.readString(resolveAsset("src/main/resources/static/assets/js/public/home.js"));
        assertTrue(homeJs.contains("openPreorderMenuModal"));
        assertTrue(homeJs.contains("openPreorderConfirmModal"));

        String adminCss = Files.readString(resolveAsset("src/main/resources/static/assets/css/admin/admin.css"));
        assertTrue(adminCss.contains(".admin-sidebar"));
        assertTrue(adminCss.contains("@media print"));

        String adminJs = Files.readString(resolveAsset("src/main/resources/static/assets/js/admin/admin.js"));
        assertTrue(adminJs.contains("bankRevenue"));
        assertTrue(adminJs.contains("cashRevenue"));
        assertTrue(adminJs.contains("VietQR Bank Transfer"));
        assertTrue(adminJs.contains("Cash Payment"));
        assertFalse(adminJs.contains("cardRevenue"));
        assertFalse(adminJs.contains("Card Payment"));
        assertFalse(adminJs.contains("VNPay"));
        assertTrue(adminJs.contains("olderHistoryBills"));

        String waiterTablesHtml = Files.readString(resolveAsset("src/main/resources/templates/staff/table/waiter-tables.html"));
        assertTrue(waiterTablesHtml.contains("value=\"BANK_TRANSFER\""));
        assertTrue(waiterTablesHtml.contains("value=\"CASH\""));
        assertFalse(waiterTablesHtml.contains("value=\"CARD\""));
        assertFalse(waiterTablesHtml.contains("value=\"VN_PAY\""));
        assertFalse(waiterTablesHtml.contains("Card Payment"));
    }
}
