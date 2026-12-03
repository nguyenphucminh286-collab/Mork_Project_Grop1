package vn.edu.fpt.savora.controller.customer;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import vn.edu.fpt.savora.common.ApiResponse;
import vn.edu.fpt.savora.dto.request.QrDishRatingRequest;
import vn.edu.fpt.savora.dto.request.QrOrderSubmitRequest;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.service.DishReviewService;
import vn.edu.fpt.savora.service.QrOrderService;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/public/qr")
@RequiredArgsConstructor
public class QrOrderApiController {

    private final QrOrderService qrOrderService;
    private final DishReviewService dishReviewService;

    @GetMapping("/session")
    public ApiResponse<QrTableSessionResponse> getTableSession(
            @RequestParam(name = "table", defaultValue = "T1-B01") String tableCode,
            @RequestParam(name = "token", required = false) String qrToken
    ) {
        return ApiResponse.ok(qrOrderService.getPublicTableSession(tableCode, qrToken));
    }

    @PostMapping("/order")
    public ApiResponse<QrTableSessionResponse> submitTableOrder(
            @Valid @RequestBody QrOrderSubmitRequest request,
            HttpSession session
    ) {
        Integer userId = session != null ? (Integer) session.getAttribute("userId") : null;
        QrTableSessionResponse updated = qrOrderService.submitQrOrder(request, userId, false);
        return ApiResponse.ok("Order sent to kitchen successfully!", updated);
    }

    @PostMapping("/rate")
    public ApiResponse<Map<String, Object>> rateServedDish(
            @Valid @RequestBody QrDishRatingRequest request,
            HttpSession session
    ) {
        qrOrderService.verifyPublicQrAccess(request.getTableCode(), request.getQrToken());
        Integer userId = session != null ? (Integer) session.getAttribute("userId") : null;
        Map<String, Object> ratingInfo = dishReviewService.rateServedDish(request, userId);
        QrTableSessionResponse updatedSession = qrOrderService.getPublicTableSession(request.getTableCode(), request.getQrToken());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rating", ratingInfo);
        payload.put("session", updatedSession);
        return ApiResponse.ok("Thank you! Your dish rating has been saved.", payload);
    }

    @PostMapping("/voucher")
    public ApiResponse<QrTableSessionResponse> applyVoucher(
            @RequestBody(required = false) Map<String, String> payload
    ) {
        throw new IllegalArgumentException(
                "Promotional vouchers are linked to pre-booked reservations and cannot be selected or changed manually from Table QR."
        );
    }
}
