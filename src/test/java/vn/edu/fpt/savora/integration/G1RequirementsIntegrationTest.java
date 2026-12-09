package vn.edu.fpt.savora.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.edu.fpt.savora.dto.request.QrOrderSubmitRequest;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.enums.DishStatus;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.RoleRepository;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.service.AdminPortalService;
import vn.edu.fpt.savora.service.QrOrderService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_g1_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class G1RequirementsIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private DishRepository dishRepository;
    @Autowired
    private DiningTableRepository diningTableRepository;
    @Autowired
    private RoleRepository roleRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private QrOrderService qrOrderService;
    @Autowired
    private AdminPortalService adminPortalService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private static Path resolveAsset(String relative) {
        Path direct = Path.of(relative);
        if (Files.exists(direct)) return direct;
        return Path.of("Mork_Project_Grop1", relative);
    }

    private MockHttpSession sessionFor(String email, String role) {
        var u = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        var r = roleRepository.findByRoleName(role).orElseThrow();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", u.getUserId());
        session.setAttribute("roleId", r.getRoleId());
        session.setAttribute("roleName", r.getRoleName());
        session.setAttribute("fullName", (u.getFirstName() + " " + u.getLastName()).trim());
        return session;
    }

    @Test
    void soldOutDishesAppearInQrMenuAndAreRejectedIfOrdered() throws Exception {
        Dish soldOutDish = dishRepository.findAll().stream()
                .filter(d -> d.getStatus() == DishStatus.OUT_OF_STOCK)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected seeded OUT_OF_STOCK sample dish"));

        mockMvc.perform(get("/api/public/pasgo/menu").param("includeSoldOut", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[?(@.dishId==" + soldOutDish.getDishId() + ")].status").value(hasItem("OUT_OF_STOCK")));

        DiningTable table = diningTableRepository.findByTableCodeIgnoreCase("T2-B02").orElseThrow();
        String badBody = "{\"tableCode\":\"T2-B02\",\"qrToken\":\"" + table.getQrToken() + "\",\"items\":[{\"dishId\":" + soldOutDish.getDishId() + ",\"quantity\":1}]}";
        mockMvc.perform(post("/api/public/qr/order")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", containsString("currently unavailable")));

        String qrOrderHtml = Files.readString(resolveAsset("src/main/resources/templates/public/qr/qr-order.html"));
        String qrOrderJs = Files.readString(resolveAsset("src/main/resources/static/assets/js/public/qr-order.js"));
        String qrOrderCss = Files.readString(resolveAsset("src/main/resources/static/assets/css/public/qr-order.css"));
        assertFalse(qrOrderHtml.contains("btn-show-qr-modal"));
        assertFalse(qrOrderHtml.contains("Show Table QR Code"));
        assertTrue(qrOrderJs.contains("includeSoldOut=true"));
        assertTrue(qrOrderJs.contains("qr-dish-card--sold-out"));
        assertTrue(qrOrderJs.contains("Sold Out"));
        assertTrue(qrOrderCss.contains(".qr-dish-card--sold-out"));
    }

    @Test
    void adminReceivesOrdersByTableNumberAndAppliesBirthdayEventDiscountAtCheckout() throws Exception {
        MockHttpSession adminSession = sessionFor("admin@savora.vn", "ADMIN");
        MockHttpSession staffSession = sessionFor("staff@savora.vn", "STAFF");

        // 1. Seeded Birthday order on T1-B04 appears immediately in Admin Overview with Table Code & Birthday discount
        mockMvc.perform(get("/api/admin/overview").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orders[?(@.orderCode=='ORD-SAV-880104')].tableCode").value(hasItem("T1-B04")))
                .andExpect(jsonPath("$.data.orders[?(@.orderCode=='ORD-SAV-880104')].eventOccasion").value(hasItem("Birthday")))
                .andExpect(jsonPath("$.data.orders[?(@.orderCode=='ORD-SAV-880104')].eventDiscountPercent").value(hasItem(15)));

        // 2. Guest scans QR on dedicated test table T-G1-01 -> Admin immediately receives it under T-G1-01
        DiningTable table = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-G1-01")
                .tableName("G1 Verification Table")
                .area("1st Floor")
                .capacity(4)
                .status(TableStatus.AVAILABLE)
                .qrToken("g1token123")
                .build());
        Dish availableDish = dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE).get(0);

        QrOrderSubmitRequest.QrCartItemRequest item = new QrOrderSubmitRequest.QrCartItemRequest();
        item.setDishId(availableDish.getDishId());
        item.setQuantity(2);
        QrOrderSubmitRequest req = new QrOrderSubmitRequest();
        req.setTableCode(table.getTableCode());
        req.setQrToken(table.getQrToken());
        req.setItems(List.of(item));

        QrTableSessionResponse placed = qrOrderService.submitQrOrder(req, null, false);
        assertEquals("T-G1-01", placed.getTableCode());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> adminOrders = (List<Map<String, Object>>) adminPortalService.getAdminDashboardOverview().get("orders");
        Map<String, Object> received = adminOrders.stream()
                .filter(o -> placed.getOrderCode().equals(o.get("orderCode")))
                .findFirst()
                .orElseThrow();
        assertEquals("T-G1-01", received.get("tableCode"));
        assertEquals("OPEN", received.get("status"));

        // Mark all dishes SERVED so checkout is allowed
        placed.getPlacedItems().forEach(i -> {
            qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "COOKING");
            qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "READY");
            qrOrderService.markOrderItemServed(i.getOrderItemId());
        });

        // 3. Apply Birthday (-15%) event discount via Waiter API and checkout
        mockMvc.perform(post("/api/staff/tables/T-G1-01/event-discount")
                        .with(csrf())
                        .session(staffSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventOccasion\":\"Birthday\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eventOccasion").value("Birthday"))
                .andExpect(jsonPath("$.data.eventDiscountPercent").value(15));

        BigDecimal unitPrice = availableDish.getDiscountPrice() != null ? availableDish.getDiscountPrice() : availableDish.getPrice();
        BigDecimal expectedSub = unitPrice.multiply(BigDecimal.valueOf(2));
        BigDecimal expectedDisc = expectedSub.multiply(BigDecimal.valueOf(15)).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
        BigDecimal expectedTotal = expectedSub.subtract(expectedDisc);

        mockMvc.perform(post("/api/staff/tables/T-G1-01/checkout")
                        .with(csrf())
                        .session(staffSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"CASH\",\"eventOccasion\":\"Birthday\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> afterOrders = (List<Map<String, Object>>) adminPortalService.getAdminDashboardOverview().get("orders");
        Map<String, Object> settled = afterOrders.stream()
                .filter(o -> placed.getOrderCode().equals(o.get("orderCode")))
                .findFirst()
                .orElseThrow();
        assertEquals("PAID", settled.get("status"));
        assertEquals("Birthday", settled.get("eventOccasion"));
        assertEquals(15, settled.get("eventDiscountPercent"));
        assertEquals(0, expectedDisc.compareTo((BigDecimal) settled.get("discountAmount")));
        assertEquals(0, expectedTotal.compareTo((BigDecimal) settled.get("totalAmount")));

        String adminHtml = Files.readString(resolveAsset("src/main/resources/templates/admin/dashboard/admin-dashboard.html"));
        String adminJs = Files.readString(resolveAsset("src/main/resources/static/assets/js/admin/admin.js"));
        String waiterHtml = Files.readString(resolveAsset("src/main/resources/templates/staff/table/waiter-tables.html"));
        assertTrue(adminHtml.contains("id=\"adm-live-orders-grid\""));
        assertTrue(adminJs.contains("renderLiveOrdersPanel"));
        assertTrue(waiterHtml.contains("id=\"bill-event-occasion-select\""));
    }
}
