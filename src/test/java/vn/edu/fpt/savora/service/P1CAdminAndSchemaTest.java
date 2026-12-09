package vn.edu.fpt.savora.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import vn.edu.fpt.savora.dto.request.QrOrderSubmitRequest;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.entity.Voucher;
import vn.edu.fpt.savora.enums.DishStatus;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.enums.VoucherStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.ReservationRepository;
import vn.edu.fpt.savora.repository.VoucherRepository;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Kiểm thử tích hợp cho nhóm P1-C:
 * - VĐ-DB-01: Script savora_mysql_schema.sql đồng bộ đầy đủ với Entity/AI schema.
 * - VĐ-DB-04: OrderItem giữ snapshot tên món và bảo vệ bàn có lịch sử đơn/đặt bàn khỏi bị xóa cứng.
 * - VĐ-BIZ-08: Validate chặt lưu món, voucher (chống ghi đè trùng mã, giữ ngày/số lượng/status), và role whitelist tạo user.
 */
@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_p1c_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class P1CAdminAndSchemaTest {

    @Autowired
    private AdminPortalService adminPortalService;
    @Autowired
    private QrOrderService qrOrderService;
    @Autowired
    private DishRepository dishRepository;
    @Autowired
    private DiningTableRepository diningTableRepository;
    @Autowired
    private ReservationRepository reservationRepository;
    @Autowired
    private VoucherRepository voucherRepository;

    @Test
    void mysqlSchemaScriptContainsAllRequiredTablesAndColumnsWithoutPlaintextPasswords() throws Exception {
        Path schemaPath = Path.of("database", "savora_mysql_schema.sql");
        if (!Files.exists(schemaPath)) {
            schemaPath = Path.of("Mork_Project_Grop1", "database", "savora_mysql_schema.sql");
        }
        String sql = Files.readString(schemaPath);
        assertTrue(sql.contains("CREATE TABLE ai_chat_config"));
        assertTrue(sql.contains("CREATE TABLE ai_chat_usage_logs"));
        assertTrue(sql.contains("qr_token VARCHAR(64)"));
        assertTrue(sql.contains("voucher_detached BOOLEAN"));
        assertTrue(sql.contains("dish_name_snapshot VARCHAR(200)"));
        assertFalse(sql.contains("'123456'"), "Schema seed must only contain BCrypt hashes, never plaintext '123456'");
    }

    @Test
    void orderItemPreservesDishNameSnapshotAndDeleteTableProtectsHistoricalIntegrity() {
        Dish dish = dishRepository.findAll().stream()
                .filter(d -> d.getStatus() == DishStatus.AVAILABLE)
                .findFirst()
                .orElseThrow();
        String originalDishName = dish.getDishName();

        DiningTable historicalTable = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-P1C-HIST")
                .tableName("Historical Audit Table")
                .area("1st Floor")
                .capacity(4)
                .status(TableStatus.AVAILABLE)
                .build());

        QrOrderSubmitRequest.QrCartItemRequest item = new QrOrderSubmitRequest.QrCartItemRequest();
        item.setDishId(dish.getDishId());
        item.setQuantity(1);
        QrOrderSubmitRequest req = new QrOrderSubmitRequest();
        req.setTableCode(historicalTable.getTableCode());
        req.setItems(List.of(item));

        QrTableSessionResponse session = qrOrderService.submitQrOrder(req, null, true);
        Integer itemId = session.getPlacedItems().get(0).getOrderItemId();
        qrOrderService.updateKitchenItemStatusByChef(itemId, "COOKING");
        qrOrderService.updateKitchenItemStatusByChef(itemId, "READY");
        qrOrderService.markOrderItemServed(itemId);
        qrOrderService.checkoutTableOrder(historicalTable.getTableCode(), "CASH", null);
        qrOrderService.updateTableStatusByWaiter(historicalTable.getTableCode(), "SET_AVAILABLE", null, null);

        // Đổi tên món ở catalog -> lịch sử đơn hàng vẫn giữ tên cũ lúc đặt (VĐ-DB-04)
        dish.setDishName("Renamed Future Steak Edition");
        dishRepository.saveAndFlush(dish);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> orders = (List<Map<String, Object>>) adminPortalService.getAdminDashboardOverview().get("orders");
        Map<String, Object> targetOrder = orders.stream()
                .filter(o -> historicalTable.getTableCode().equals(o.get("tableCode")))
                .findFirst()
                .orElseThrow();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) targetOrder.get("items");
        assertEquals(originalDishName, items.get(0).get("dishName"),
                "Invoice history must preserve dishNameSnapshot instead of mutating when Dish is renamed");

        // Khôi phục tên món tránh ảnh hưởng DB test khác
        dish.setDishName(originalDishName);
        dishRepository.saveAndFlush(dish);

        // Xóa bàn đã có hóa đơn lịch sử -> chuyển MAINTENANCE thay vì xóa cứng làm mất FK bàn
        String deleteMsg = adminPortalService.deleteTable(historicalTable.getTableId());
        assertTrue(deleteMsg.contains("MAINTENANCE"));
        assertEquals(TableStatus.MAINTENANCE,
                diningTableRepository.findById(historicalTable.getTableId()).orElseThrow().getStatus());

        // Bàn đang có đặt bàn CONFIRMED -> cấm xóa
        DiningTable reservedTable = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-P1C-RES")
                .tableName("Reserved Table")
                .area("1st Floor")
                .capacity(2)
                .status(TableStatus.AVAILABLE)
                .build());
        reservationRepository.saveAndFlush(Reservation.builder()
                .reservationCode("SAV-P1C-RES")
                .customerName("Booking Owner")
                .customerPhone("0901231234")
                .diningTable(reservedTable)
                .reservationDate(LocalDate.now().plusDays(2))
                .reservationTime(LocalTime.of(19, 0))
                .adultCount(2)
                .status(ReservationStatus.CONFIRMED)
                .build());
        assertThrows(IllegalArgumentException.class, () -> adminPortalService.deleteTable(reservedTable.getTableId()));

        // Bàn sạch chưa từng phát sinh đơn/booking -> cho phép xóa cứng
        DiningTable unusedTable = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-P1C-FREE")
                .tableName("Unused Table")
                .area("2nd Floor")
                .capacity(2)
                .status(TableStatus.AVAILABLE)
                .build());
        adminPortalService.deleteTable(unusedTable.getTableId());
        assertTrue(diningTableRepository.findById(unusedTable.getTableId()).isEmpty());
    }

    @Test
    void adminSaveDishVoucherAndUserEnforceBusinessValidationRules() {
        // 1. saveDish validation
        assertThrows(IllegalArgumentException.class, () -> adminPortalService.saveDish(Map.of(
                "dishName", "Bad Price Dish", "price", "500"
        )));
        assertThrows(IllegalArgumentException.class, () -> adminPortalService.saveDish(Map.of(
                "dishName", "Invalid Discount Dish", "price", "200000", "discountPrice", "250000"
        )));

        // 2. saveVoucher validation: chống trùng mã khi tạo mới & bảo toàn quota/dates/status
        Map<String, Object> createVoucher = new HashMap<>();
        createVoucher.put("voucherCode", "P1CSPRING");
        createVoucher.put("discountPercent", 20);
        createVoucher.put("quantity", 42);
        createVoucher.put("startDate", "2026-12-01");
        createVoucher.put("endDate", "2027-01-15");
        createVoucher.put("status", "DISABLED");
        createVoucher.put("description", "Winter Gala");
        adminPortalService.saveVoucher(createVoucher);

        Voucher saved = voucherRepository.findByVoucherCodeIgnoreCase("P1CSPRING").orElseThrow();
        assertEquals(42, saved.getQuantity());
        assertEquals(VoucherStatus.DISABLED, saved.getStatus());
        assertEquals(LocalDate.of(2026, 12, 1), saved.getStartDate().toLocalDate());
        assertEquals(LocalDate.of(2027, 1, 15), saved.getEndDate().toLocalDate());

        // Tạo mới trùng mã phải báo lỗi chứ không ghi đè ngầm
        assertThrows(IllegalArgumentException.class, () -> adminPortalService.saveVoucher(Map.of(
                "voucherCode", "P1CSPRING",
                "discountPercent", 10,
                "description", "Duplicate attempt"
        )));

        // Ngày kết thúc <= ngày bắt đầu phải bị chặn
        assertThrows(IllegalArgumentException.class, () -> adminPortalService.saveVoucher(Map.of(
                "voucherCode", "BADDATES",
                "discountPercent", 10,
                "startDate", "2027-02-01",
                "endDate", "2027-01-01"
        )));

        // 3. createStaffOrUser role whitelist & password length validation
        assertThrows(IllegalArgumentException.class, () -> adminPortalService.createStaffOrUser(Map.of(
                "email", "badrole@savora.vn",
                "firstName", "Hacker",
                "roleName", "SUPER_ROOT",
                "password", "123456"
        )));
        assertThrows(IllegalArgumentException.class, () -> adminPortalService.createStaffOrUser(Map.of(
                "email", "shortpw@savora.vn",
                "firstName", "Short",
                "roleName", "STAFF",
                "password", "123"
        )));
    }
}
