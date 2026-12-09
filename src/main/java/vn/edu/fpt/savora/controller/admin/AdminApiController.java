package vn.edu.fpt.savora.controller.admin;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.fpt.savora.common.ApiResponse;
import vn.edu.fpt.savora.dto.response.ReservationDetailResponse;
import vn.edu.fpt.savora.service.AdminPortalService;
import vn.edu.fpt.savora.service.CloudinaryUploadService;
import vn.edu.fpt.savora.service.FeedbackService;
import vn.edu.fpt.savora.service.ReservationService;
import vn.edu.fpt.savora.service.WalletService;

import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminApiController {

    private final AdminPortalService adminPortalService;
    private final CloudinaryUploadService cloudinaryUploadService;
    private final FeedbackService feedbackService;
    private final WalletService walletService;
    private final ReservationService reservationService;

    public record FeedbackReplyRequest(
            @NotBlank(message = "Please enter a reply message.")
            @Size(max = 10000, message = "Reply message is too long.")
            String replyMessage
    ) {
        public FeedbackReplyRequest {
            replyMessage = replyMessage == null ? null : replyMessage.strip();
        }
    }

    @GetMapping("/feedback")
    public ApiResponse<Map<String, Object>> feedback(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "0") int page
    ) {
        return ApiResponse.ok(feedbackService.getAdminFeedbackInbox(search, status, page));
    }

    @PostMapping("/feedback/{id}/reply")
    public ApiResponse<Map<String, Object>> replyFeedback(
            @PathVariable Long id,
            @Valid @RequestBody FeedbackReplyRequest request,
            HttpSession session
    ) {
        String responder = session != null && session.getAttribute("fullName") != null
                ? String.valueOf(session.getAttribute("fullName"))
                : "Savora Admin";
        FeedbackService.ReplyResult result = feedbackService.replyToFeedback(id, request.replyMessage(), responder);
        return ApiResponse.ok(result.notice(), Map.of(
                "feedback", result.feedback(),
                "emailSent", result.emailSent()
        ));
    }

    @DeleteMapping("/feedback/{id}")
    public ApiResponse<Void> deleteFeedback(@PathVariable Long id) {
        feedbackService.deleteFeedback(id);
        return ApiResponse.ok("Deleted guest feedback.", null);
    }

    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> getOverview() {
        return ApiResponse.ok(adminPortalService.getAdminDashboardOverview());
    }

    @PostMapping("/upload-image")
    public ApiResponse<Map<String, String>> uploadImageToCloudinary(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "folder", defaultValue = "savora/dishes") String folder
    ) {
        String secureUrl = cloudinaryUploadService.uploadImage(file, folder);
        return ApiResponse.ok("Uploaded image to Cloudinary!", Map.of("imageUrl", secureUrl));
    }

    @PostMapping("/dishes")
    public ApiResponse<Void> saveDish(@RequestBody Map<String, Object> payload) {
        adminPortalService.saveDish(payload);
        return ApiResponse.ok("Dish saved successfully!", null);
    }

    @PostMapping("/dishes/{dishId}/toggle")
    public ApiResponse<Void> toggleDish(@PathVariable Integer dishId) {
        adminPortalService.toggleDishStatus(dishId);
        return ApiResponse.ok("Updated dish availability status!", null);
    }

    @DeleteMapping("/dishes/{dishId}")
    public ApiResponse<Void> deleteDish(@PathVariable Integer dishId) {
        String message = adminPortalService.deleteDish(dishId);
        return ApiResponse.ok(message, null);
    }

    @PostMapping("/tables")
    public ApiResponse<Void> saveTable(@RequestBody Map<String, Object> payload) {
        adminPortalService.saveTable(payload);
        return ApiResponse.ok("Dining table saved successfully!", null);
    }

    @DeleteMapping("/tables/{tableId}")
    public ApiResponse<Void> deleteTable(@PathVariable Integer tableId) {
        String message = adminPortalService.deleteTable(tableId);
        return ApiResponse.ok(message, null);
    }

    @PostMapping("/vouchers")
    public ApiResponse<Void> saveVoucher(@RequestBody Map<String, Object> payload) {
        adminPortalService.saveVoucher(payload);
        return ApiResponse.ok("Promotional voucher saved successfully!", null);
    }

    @PostMapping("/vouchers/{voucherId}/toggle")
    public ApiResponse<Void> toggleVoucher(@PathVariable Integer voucherId) {
        adminPortalService.toggleVoucherStatus(voucherId);
        return ApiResponse.ok("Updated voucher status!", null);
    }

    @PostMapping("/users")
    public ApiResponse<Void> createUser(@RequestBody Map<String, Object> payload) {
        adminPortalService.createStaffOrUser(payload);
        return ApiResponse.ok("Created new account successfully!", null);
    }

    @PostMapping("/users/{userId}/toggle-status")
    public ApiResponse<Void> toggleUserStatus(@PathVariable Integer userId) {
        adminPortalService.toggleUserStatus(userId);
        return ApiResponse.ok("Updated account lock/active status!", null);
    }

    @DeleteMapping("/users/{userId}")
    public ApiResponse<Void> deleteUser(@PathVariable Integer userId, HttpSession session) {
        Integer actingUserId = session != null && session.getAttribute("userId") instanceof Number num
                ? num.intValue()
                : null;
        String message = adminPortalService.deleteUser(userId, actingUserId);
        return ApiResponse.ok(message, null);
    }

    @PostMapping("/wallet/topups/{txId}/approve")
    public ApiResponse<Map<String, Object>> approveWalletTopUp(
            @PathVariable Integer txId,
            HttpSession session
    ) {
        Integer adminId = session != null && session.getAttribute("userId") instanceof Number num ? num.intValue() : null;
        Map<String, Object> approved = walletService.approveTopUp(txId, adminId);
        return ApiResponse.ok("Approved wallet top-up " + approved.get("txCode") + "!", approved);
    }

    @PostMapping("/wallet/topups/{txId}/reject")
    public ApiResponse<Map<String, Object>> rejectWalletTopUp(
            @PathVariable Integer txId,
            @RequestBody(required = false) Map<String, String> payload,
            HttpSession session
    ) {
        Integer adminId = session != null && session.getAttribute("userId") instanceof Number num ? num.intValue() : null;
        String reason = payload != null ? payload.get("reason") : null;
        Map<String, Object> rejected = walletService.rejectTopUp(txId, adminId, reason);
        return ApiResponse.ok("Rejected wallet top-up " + rejected.get("txCode") + ".", rejected);
    }

    @PostMapping("/reservations/{reservationId}/approve-deposit")
    public ApiResponse<ReservationDetailResponse> approveReservationQrDeposit(
            @PathVariable Integer reservationId,
            HttpSession session
    ) {
        Integer adminId = session != null && session.getAttribute("userId") instanceof Number num ? num.intValue() : null;
        ReservationDetailResponse approved = reservationService.approveQrDeposit(reservationId, adminId);
        return ApiResponse.ok("Approved QR booking deposit for " + approved.getReservationCode() + "!", approved);
    }

    @PostMapping("/reservations/{reservationId}/reject-deposit")
    public ApiResponse<ReservationDetailResponse> rejectReservationQrDeposit(
            @PathVariable Integer reservationId,
            @RequestBody(required = false) Map<String, String> payload,
            HttpSession session
    ) {
        Integer adminId = session != null && session.getAttribute("userId") instanceof Number num ? num.intValue() : null;
        String reason = payload != null ? payload.get("reason") : null;
        ReservationDetailResponse rejected = reservationService.rejectQrDeposit(reservationId, adminId, reason);
        return ApiResponse.ok("Rejected QR booking deposit for " + rejected.getReservationCode() + ".", rejected);
    }
}
