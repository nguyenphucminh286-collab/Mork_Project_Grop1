package vn.edu.fpt.savora.controller.staff;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import vn.edu.fpt.savora.common.ApiResponse;
import vn.edu.fpt.savora.dto.request.QrOrderSubmitRequest;
import vn.edu.fpt.savora.dto.response.AuthUserResponse;
import vn.edu.fpt.savora.dto.response.ChefKitchenItemResponse;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.dto.response.StaffTableCardResponse;
import vn.edu.fpt.savora.service.AuthService;
import vn.edu.fpt.savora.service.QrOrderService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/staff")
@RequiredArgsConstructor
public class StaffTableApiController {

    private final QrOrderService qrOrderService;
    private final AuthService authService;

    @GetMapping("/tables")
    public ApiResponse<List<StaffTableCardResponse>> getAllTables() {
        return ApiResponse.ok(qrOrderService.getAllTablesForStaffDashboard());
    }

    @GetMapping("/tables/{tableCode}/session")
    public ApiResponse<QrTableSessionResponse> getTableDetail(@PathVariable String tableCode) {
        return ApiResponse.ok(qrOrderService.getTableSession(tableCode));
    }

    @PostMapping("/tables/order")
    public ApiResponse<QrTableSessionResponse> addDishesByWaiter(
            @Valid @RequestBody QrOrderSubmitRequest request,
            HttpSession session
    ) {
        Integer userId = session != null ? (Integer) session.getAttribute("userId") : null;
        QrTableSessionResponse updated = qrOrderService.submitQrOrder(request, userId, true);
        return ApiResponse.ok("Added dishes to table " + request.getTableCode() + "!", updated);
    }

    @DeleteMapping("/order-items/{orderItemId}")
    public ApiResponse<QrTableSessionResponse> removePendingItem(@PathVariable Integer orderItemId) {
        QrTableSessionResponse updated = qrOrderService.removePendingOrderItem(orderItemId);
        return ApiResponse.ok("Removed pending dish from order.", updated);
    }

    @PostMapping("/order-items/{orderItemId}/serve")
    public ApiResponse<QrTableSessionResponse> serveOrderItem(@PathVariable Integer orderItemId) {
        QrTableSessionResponse updated = qrOrderService.markOrderItemServed(orderItemId);
        return ApiResponse.ok("Marked dish as SERVED.", updated);
    }

    @PostMapping("/tables/{tableCode}/status")
    public ApiResponse<QrTableSessionResponse> updateTableStatus(
            @PathVariable String tableCode,
            @RequestBody Map<String, Object> payload,
            HttpSession session
    ) {
        String action = payload != null && payload.get("action") != null ? String.valueOf(payload.get("action")) : "";
        Integer reservationId = null;
        if (payload != null && payload.get("reservationId") != null) {
            try {
                reservationId = Integer.parseInt(String.valueOf(payload.get("reservationId")));
            } catch (NumberFormatException ignored) {
                throw new IllegalArgumentException("Invalid reservationId.");
            }
        }
        Integer staffId = session != null ? (Integer) session.getAttribute("userId") : null;
        QrTableSessionResponse updated = qrOrderService.updateTableStatusByWaiter(tableCode, action, reservationId, staffId);
        return ApiResponse.ok("Updated table " + tableCode + " status.", updated);
    }

    @PostMapping("/tables/{tableCode}/voucher")
    public ApiResponse<QrTableSessionResponse> applyVoucherToTable(
            @PathVariable String tableCode,
            @RequestBody(required = false) Map<String, String> payload
    ) {
        String voucherCode = payload != null ? payload.get("voucherCode") : null;
        QrTableSessionResponse updated = qrOrderService.applyVoucherToTableOrder(tableCode, voucherCode);
        String msg = (voucherCode != null && !voucherCode.isBlank())
                ? "Applied voucher " + voucherCode.trim().toUpperCase() + " to Table " + tableCode + "!"
                : "Removed voucher from Table " + tableCode + ".";
        return ApiResponse.ok(msg, updated);
    }

    @PostMapping("/tables/{tableCode}/event-discount")
    public ApiResponse<QrTableSessionResponse> applyEventDiscountToTable(
            @PathVariable String tableCode,
            @RequestBody(required = false) Map<String, String> payload
    ) {
        String eventOccasion = payload != null ? payload.get("eventOccasion") : null;
        QrTableSessionResponse updated = qrOrderService.applyEventOccasionToTableOrder(tableCode, eventOccasion);
        String msg = updated.getEventDiscountPercent() != null && updated.getEventDiscountPercent() > 0
                ? "Applied " + updated.getEventDiscountLabel() + " to Table " + tableCode + "!"
                : "Cleared event discount from Table " + tableCode + ".";
        return ApiResponse.ok(msg, updated);
    }

    @PostMapping("/tables/{tableCode}/payment-qr")
    public ApiResponse<QrTableSessionResponse> generateTablePaymentQr(@PathVariable String tableCode) {
        QrTableSessionResponse updated = qrOrderService.generateTablePaymentQr(tableCode);
        return ApiResponse.ok("Generated 15-minute VietQR payment code for Table " + tableCode + ".", updated);
    }

    @PostMapping("/tables/{tableCode}/checkout")
    public ApiResponse<QrTableSessionResponse> checkoutTableBill(
            @PathVariable String tableCode,
            @RequestBody(required = false) Map<String, String> payload,
            HttpSession session
    ) {
        String paymentMethod = payload != null ? payload.get("paymentMethod") : "CASH";
        boolean hasVoucherKey = payload != null && payload.containsKey("voucherCode");
        String voucherCode = hasVoucherKey ? payload.get("voucherCode") : null;
        boolean hasEventKey = payload != null && payload.containsKey("eventOccasion");
        String eventOccasion = hasEventKey ? payload.get("eventOccasion") : null;
        Integer cashierId = session != null ? (Integer) session.getAttribute("userId") : null;
        QrTableSessionResponse updated = qrOrderService.checkoutTableOrder(
                tableCode, paymentMethod, voucherCode, hasVoucherKey, eventOccasion, hasEventKey, cashierId);
        return ApiResponse.ok("Bill paid & closed for Table " + tableCode + "!", updated);
    }

    @GetMapping("/kitchen/items")
    public ApiResponse<List<ChefKitchenItemResponse>> getKitchenQueue() {
        return ApiResponse.ok(qrOrderService.getChefKitchenQueue());
    }

    @PostMapping("/kitchen/items/{orderItemId}/status")
    public ApiResponse<ChefKitchenItemResponse> updateKitchenItemStatus(
            @PathVariable Integer orderItemId,
            @RequestBody Map<String, String> payload
    ) {
        String status = payload != null ? payload.get("status") : "";
        ChefKitchenItemResponse updated = qrOrderService.updateKitchenItemStatusByChef(orderItemId, status);
        return ApiResponse.ok("Dish status updated to " + updated.getItemStatus() + "!", updated);
    }

    @PostMapping("/profile")
    public ApiResponse<Map<String, Object>> updateWaiterProfile(
            @RequestBody Map<String, String> payload,
            HttpSession session
    ) {
        Integer userId = session != null ? (Integer) session.getAttribute("userId") : null;
        if (userId == null) {
            throw new IllegalArgumentException("Please sign in to update your profile.");
        }
        AuthUserResponse updated = authService.updateUserProfile(userId, payload);
        session.setAttribute("fullName", updated.getFullName());
        session.setAttribute("authUser", updated);
        return ApiResponse.ok("Profile updated successfully!", Map.of(
                "fullName", updated.getFullName(),
                "phone", updated.getPhone() != null ? updated.getPhone() : ""
        ));
    }

    @PostMapping("/profile/password")
    public ApiResponse<Void> changeStaffPassword(
            @RequestBody Map<String, String> payload,
            HttpSession session
    ) {
        Integer userId = session != null ? (Integer) session.getAttribute("userId") : null;
        if (userId == null) {
            throw new IllegalArgumentException("Please sign in to change your password.");
        }
        String currentPassword = payload != null ? payload.get("currentPassword") : null;
        String newPassword = payload != null ? payload.get("newPassword") : null;
        String confirmPassword = payload != null ? payload.get("confirmPassword") : null;
        authService.changePassword(userId, currentPassword, newPassword, confirmPassword);
        return ApiResponse.ok("Password changed successfully!", null);
    }
}
