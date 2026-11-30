package vn.edu.fpt.savora.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class VerifyOtpRequest {

    @NotBlank(message = "Email address is required")
    @Email(message = "Invalid email format")
    private String email;

    @NotBlank(message = "Please enter the 6-digit verification code")
    @Pattern(regexp = "\\d{6}", message = "Verification code must be exactly 6 digits")
    private String otpCode;
}
