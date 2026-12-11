package com.onboardiq.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of POST /api/users. "Signup date not in the future" is checked in UserService
 * against the Asia/Kolkata clock rather than with @PastOrPresent, which would use the
 * server's own time zone and could reject today's date in the early IST morning.
 */
public record CreateUserRequest(
        @NotBlank(message = "Name is required")
        @Size(max = 100, message = "Name must be at most 100 characters")
        String name,

        @NotBlank(message = "Email is required")
        @Email(regexp = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", message = "Email format is invalid")
        @Size(max = 150, message = "Email must be at most 150 characters")
        String email,

        @Size(max = 50, message = "Role must be at most 50 characters")
        String role,

        @NotNull(message = "Signup date is required")
        LocalDate signupDate) {
}
