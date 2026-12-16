package vn.edu.fpt.savora.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import vn.edu.fpt.savora.common.ApiResponse;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestControllerAdvice(annotations = RestController.class)
public class GlobalExceptionHandler {

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiResponse<Void>> handleApp(AppException ex) {
        ErrorCode c = ex.getErrorCode();
        String message = (ex.getMessage() != null && !ex.getMessage().isBlank()) ? ex.getMessage() : c.getMessage();
        return ResponseEntity.status(c.getStatus()).body(ApiResponse.error(c.getCode(), message));
    }

    @ExceptionHandler(ForgotPasswordException.class)
    public ResponseEntity<ApiResponse<Map<String, Object>>> handleForgotPassword(ForgotPasswordException ex) {
        ApiResponse<Map<String, Object>> body = ApiResponse.<Map<String, Object>>builder()
                .success(false)
                .errorCode(ex.getErrorCode())
                .message(ex.getMessage())
                .data(ex.getDetails())
                .build();
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleBad(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(ApiResponse.error("COMMON_400", ex.getMessage()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return ResponseEntity.badRequest().body(ApiResponse.error("COMMON_400", "Image size exceeds the maximum limit of 5MB."));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(e -> errors.putIfAbsent(e.getField(), e.getDefaultMessage()));
        String firstMsg = errors.values().stream().findFirst().orElse("Validation failed.");
        ApiResponse<Void> body = ApiResponse.error("VALIDATION_001", firstMsg);
        body.setErrors(errors);
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(Throwable.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Throwable ex) {
        log.error("[GlobalExceptionHandler] Unhandled API error: {}", ex.getMessage(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("COMMON_500", "An unexpected error occurred. Please try again later."));
    }
}
