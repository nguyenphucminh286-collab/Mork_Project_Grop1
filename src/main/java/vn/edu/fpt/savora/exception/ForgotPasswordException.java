package vn.edu.fpt.savora.exception;

import lombok.Getter;

import java.util.Collections;
import java.util.Map;

/**
 * Domain exception for forgot-password OTP flows that preserves structured state details for the UI.
 */
@Getter
public class ForgotPasswordException extends IllegalArgumentException {

    private final String errorCode;
    private final Map<String, Object> details;

    public ForgotPasswordException(String errorCode, String message, Map<String, Object> details) {
        super(message);
        this.errorCode = errorCode;
        this.details = details != null ? Collections.unmodifiableMap(details) : Collections.emptyMap();
    }
}
