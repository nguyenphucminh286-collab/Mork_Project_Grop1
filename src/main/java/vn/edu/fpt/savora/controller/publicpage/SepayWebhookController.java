package vn.edu.fpt.savora.controller.publicpage;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import vn.edu.fpt.savora.dto.request.SepayWebhookPayload;
import vn.edu.fpt.savora.exception.AppException;
import vn.edu.fpt.savora.service.SepayWebhookService;

import java.util.Map;

/**
 * Public webhook receiver for SePay automated bank transfer notifications.
 * Protected by shared API key in Authorization header ("Apikey <key>").
 */
@RestController
@RequestMapping("/api/public/webhooks")
@RequiredArgsConstructor
public class SepayWebhookController {

    private final SepayWebhookService sepayWebhookService;

    @PostMapping("/sepay")
    public ResponseEntity<Map<String, Object>> receiveSepayWebhook(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody(required = false) SepayWebhookPayload payload
    ) {
        try {
            Map<String, Object> body = sepayWebhookService.processSepayWebhook(authorization, payload);
            return ResponseEntity.ok(body);
        } catch (AppException ex) {
            HttpStatus status = ex.getErrorCode().getStatus() != null
                    ? ex.getErrorCode().getStatus()
                    : HttpStatus.UNAUTHORIZED;
            return ResponseEntity.status(status).body(Map.of(
                    "success", false,
                    "message", ex.getMessage()
            ));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", ex.getMessage()
            ));
        }
    }
}
