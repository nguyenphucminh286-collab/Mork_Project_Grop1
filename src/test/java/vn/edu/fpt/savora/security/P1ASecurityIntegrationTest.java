package vn.edu.fpt.savora.security;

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
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.entity.RestaurantOrder;
import vn.edu.fpt.savora.entity.Role;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.enums.DishStatus;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.UserStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.ReservationRepository;
import vn.edu.fpt.savora.repository.RestaurantOrderRepository;
import vn.edu.fpt.savora.repository.RoleRepository;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.security.util.PasswordUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Kiểm thử tích hợp cho P1-A:
 * - VĐ-SEC-06: Chống IDOR hủy đặt bàn của người khác hoặc đơn khách vãng lai (customer == null).
 * - VĐ-SEC-04: Xác thực qr_token cho QR bàn, che PII trên public endpoint,
 *   và không để khách quét QR ghi đè customer của đơn đang mở.
 */
@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_p1a_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class P1ASecurityIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private RoleRepository roleRepository;
    @Autowired
    private ReservationRepository reservationRepository;
    @Autowired
    private DiningTableRepository diningTableRepository;
    @Autowired
    private DishRepository dishRepository;
    @Autowired
    private RestaurantOrderRepository restaurantOrderRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private MockHttpSession sessionFor(User user, String roleName, int roleId) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", user.getUserId());
        session.setAttribute("roleId", roleId);
        session.setAttribute("roleName", roleName);
        session.setAttribute("fullName", (user.getFirstName() + " " + user.getLastName()).trim());
        return session;
    }

    private User ensureCustomer(String email, String firstName) {
        return userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            Role role = roleRepository.findByRoleName("CUSTOMER").orElseThrow();
            return userRepository.saveAndFlush(User.builder()
                    .firstName(firstName)
                    .lastName("Tester")
                    .email(email)
                    .phone("0988777666")
                    .passwordHash(PasswordUtils.hashPassword("123456"))
                    .status(UserStatus.ACTIVE)
                    .roles(new HashSet<>(Set.of(role)))
                    .build());
        });
    }

    @Test
    void customerCannotCancelOthersOrGuestReservationButCanCancelOwn() throws Exception {
        User owner = ensureCustomer("customer@savora.vn", "Customer");
        User attacker = ensureCustomer("attacker.p1a@savora.vn", "Attacker");

        DiningTable vipTable = diningTableRepository.findByTableCodeIgnoreCase("VIP-01").orElseThrow();

        Reservation othersRes = reservationRepository.saveAndFlush(Reservation.builder()
                .reservationCode("SAV-IDOR-OWN")
                .customer(owner)
                .customerName("Owner Guest")
                .customerPhone("0901111222")
                .diningTable(vipTable)
                .reservationDate(LocalDate.now().plusDays(3))
                .reservationTime(LocalTime.of(19, 0))
                .adultCount(2)
                .childCount(0)
                .status(ReservationStatus.CONFIRMED)
                .build());

        Reservation guestRes = reservationRepository.saveAndFlush(Reservation.builder()
                .reservationCode("SAV-IDOR-GUEST")
                .customer(null)
                .customerName("Walk-in Phone Guest")
                .customerPhone("0903333444")
                .diningTable(vipTable)
                .reservationDate(LocalDate.now().plusDays(4))
                .reservationTime(LocalTime.of(19, 0))
                .adultCount(2)
                .childCount(0)
                .status(ReservationStatus.CONFIRMED)
                .build());

        MockHttpSession attackerSession = sessionFor(attacker, "CUSTOMER", 2);
        MockHttpSession ownerSession = sessionFor(owner, "CUSTOMER", 2);

        // Attacker không thể hủy đơn của Owner hoặc đơn khách vãng lai (customer == null)
        mockMvc.perform(post("/api/customer/reservations/" + othersRes.getReservationId() + "/cancel")
                        .with(csrf())
                        .session(attackerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Sabotage\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("COMMON_403"));

        mockMvc.perform(post("/api/customer/reservations/" + guestRes.getReservationId() + "/cancel")
                        .with(csrf())
                        .session(attackerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Sabotage guest\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("COMMON_403"));

        assertEquals(ReservationStatus.CONFIRMED,
                reservationRepository.findById(othersRes.getReservationId()).orElseThrow().getStatus());
        assertEquals(ReservationStatus.CONFIRMED,
                reservationRepository.findById(guestRes.getReservationId()).orElseThrow().getStatus());

        // Chính chủ được phép hủy đơn của mình
        mockMvc.perform(post("/api/customer/reservations/" + othersRes.getReservationId() + "/cancel")
                        .with(csrf())
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Change plans\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertEquals(ReservationStatus.CANCELLED,
                reservationRepository.findById(othersRes.getReservationId()).orElseThrow().getStatus());
    }

    @Test
    void publicQrRequiresValidTokenMasksPiiAndDoesNotOverwriteActiveOrderCustomer() throws Exception {
        DiningTable tableT2 = diningTableRepository.findByTableCodeIgnoreCase("T2-B01").orElseThrow();
        assertNotNull(tableT2.getQrToken());

        // Thiếu hoặc sai token -> 403 trên API công khai, cảnh báo trên trang QR
        mockMvc.perform(get("/api/public/qr/session").param("table", "T2-B01"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("COMMON_403"));

        mockMvc.perform(get("/api/public/qr/session").param("table", "T2-B01").param("token", "wrong-token"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/qr/table/T2-B01"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("qr-access-error-banner")));

        // Đúng token -> 200 OK và ẩn toàn bộ PII khách đặt bàn (tên/SĐT/ghi chú riêng)
        mockMvc.perform(get("/api/public/qr/session")
                        .param("table", "T2-B01")
                        .param("token", tableT2.getQrToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tableCode").value("T2-B01"))
                .andExpect(jsonPath("$.data.reservedCustomerName").value(nullValue()))
                .andExpect(jsonPath("$.data.reservedCustomerPhone").value(nullValue()))
                .andExpect(jsonPath("$.data.nextBookingCustomerName").value(nullValue()))
                .andExpect(jsonPath("$.data.reservedSpecialRequest").value(nullValue()))
                .andExpect(jsonPath("$.data.qrToken").value(nullValue()))
                .andExpect(jsonPath("$.data.tableReservations").isEmpty());

        // Staff vẫn xem được PII hợp lệ trên API nội bộ
        User staff = userRepository.findByEmailIgnoreCase("staff@savora.vn").orElseThrow();
        MockHttpSession staffSession = sessionFor(staff, "STAFF", 3);
        mockMvc.perform(get("/api/staff/tables/T2-B01/session").session(staffSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.qrToken").value(tableT2.getQrToken()))
                .andExpect(jsonPath("$.data.tableReservations").isNotEmpty());

        // Staff/Admin mở /qr/table/{code} trực tiếp -> tự điều hướng kèm token hợp lệ; Customer thì vẫn bị chặn
        mockMvc.perform(get("/qr/table/T2-B01").session(staffSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/qr/table/T2-B01?token=" + tableT2.getQrToken()));

        User nonStaffCustomer = ensureCustomer("qr.check.p1a@savora.vn", "Customer");
        MockHttpSession customerSession = sessionFor(nonStaffCustomer, "CUSTOMER", 2);
        mockMvc.perform(get("/qr/table/T2-B01").session(customerSession))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("qr-access-error-banner")));

        // Bàn đang có đơn Walk-in mở chưa gắn customer -> User khác đăng nhập quét QR gọi thêm món không được ghi đè customer
        DiningTable tableT1 = diningTableRepository.findByTableCodeIgnoreCase("T1-B01").orElseThrow();
        Dish availableDish = dishRepository.findAll().stream()
                .filter(d -> d.getStatus() == DishStatus.AVAILABLE)
                .findFirst()
                .orElseThrow();

        // Không có token -> bị chặn
        String noTokenBody = "{\"tableCode\":\"T1-B01\",\"items\":[{\"dishId\":" + availableDish.getDishId() + ",\"quantity\":1}]}";
        mockMvc.perform(post("/api/public/qr/order")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(noTokenBody))
                .andExpect(status().isForbidden());

        // Mở đơn ẩn danh với token hợp lệ trước
        String withTokenBody = "{\"tableCode\":\"T1-B01\",\"qrToken\":\"" + tableT1.getQrToken() + "\",\"items\":[{\"dishId\":" + availableDish.getDishId() + ",\"quantity\":1}]}";
        mockMvc.perform(post("/api/public/qr/order")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withTokenBody))
                .andExpect(status().isOk());

        // Customer khác đăng nhập gọi tiếp vào bàn đang có đơn mở -> KHÔNG được chiếm order.customer
        User attacker = ensureCustomer("attacker.p1a@savora.vn", "Attacker");
        MockHttpSession attackerSession = sessionFor(attacker, "CUSTOMER", 2);
        mockMvc.perform(post("/api/public/qr/order")
                        .with(csrf())
                        .session(attackerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withTokenBody))
                .andExpect(status().isOk());

        List<RestaurantOrder> active = restaurantOrderRepository.findAllByDiningTable_TableIdAndOrderTypeAndStatusIn(
                tableT1.getTableId(),
                OrderType.DINE_IN,
                List.of(OrderStatus.OPEN, OrderStatus.PREPARING, OrderStatus.SERVED)
        );
        assertEquals(1, active.size());
        assertNull(active.get(0).getCustomer(), "Public QR caller must not hijack customer ownership of an already open order");
    }
}
