package vn.edu.fpt.savora.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ForgotPasswordRequest {

    @NotBlank(message = "Please enter your email address")
    @Email(message = "Invalid email format")
    private String email;
}
