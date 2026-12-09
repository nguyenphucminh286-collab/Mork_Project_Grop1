package vn.edu.fpt.savora.controller.customer;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import vn.edu.fpt.savora.common.ApiResponse;
import vn.edu.fpt.savora.service.WalletService;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/api/customer/wallet")
@RequiredArgsConstructor
public class CustomerWalletApiController {

    private final WalletService walletService;

    @GetMapping
    public ApiResponse<Map<String, Object>> getWalletOverview(HttpSession session) {
        Integer userId = session != null && session.getAttribute("userId") instanceof Integer uid ? uid : null;
        return ApiResponse.ok(walletService.getCustomerWalletOverview(userId));
    }

    @PostMapping("/topup")
    public ApiResponse<Map<String, Object>> createTopUp(
            @RequestBody Map<String, Object> payload,
            HttpSession session
    ) {
        Integer userId = session != null && session.getAttribute("userId") instanceof Integer uid ? uid : null;
        BigDecimal amount = null;
        if (payload != null && payload.get("amount") != null) {
            try {
                amount = new BigDecimal(String.valueOf(payload.get("amount")).trim());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Invalid top-up amount format.");
            }
        }
        Map<String, Object> created = walletService.createTopUpRequest(userId, amount);
        return ApiResponse.ok("Created 15-minute VietQR top-up code!", created);
    }

    @PostMapping("/topups/{txId}/confirm-sent")
    public ApiResponse<Map<String, Object>> confirmTopUpSent(
            @PathVariable Integer txId,
            HttpSession session
    ) {
        Integer userId = session != null && session.getAttribute("userId") instanceof Integer uid ? uid : null;
        Map<String, Object> updated = walletService.confirmTopUpTransferSent(txId, userId);
        return ApiResponse.ok("Confirmed transfer — awaiting Admin approval.", updated);
    }

    @PostMapping("/topups/{txId}/cancel")
    public ApiResponse<Map<String, Object>> cancelTopUp(
            @PathVariable Integer txId,
            HttpSession session
    ) {
        Integer userId = session != null && session.getAttribute("userId") instanceof Integer uid ? uid : null;
        Map<String, Object> cancelled = walletService.cancelTopUpRequest(txId, userId);
        return ApiResponse.ok("Cancelled wallet top-up request.", cancelled);
    }
}
