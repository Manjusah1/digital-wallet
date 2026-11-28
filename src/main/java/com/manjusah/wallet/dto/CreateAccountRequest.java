package com.manjusah.wallet.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateAccountRequest(
        @NotBlank(message = "Holder name is required")
        @Size(min = 2, max = 100, message = "Holder name must be 2 to 100 characters")
        @Pattern(regexp = "^[A-Za-z][A-Za-z .'-]*$", message = "Holder name may contain only letters, spaces, . ' -")
        String holderName,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 150)
        String email,

        // Optional: an account can start at zero
        @DecimalMin(value = "0.00", message = "Initial deposit cannot be negative")
        @DecimalMax(value = "100000.00", message = "Initial deposit cannot exceed 100000")
        @Digits(integer = 13, fraction = 2, message = "Amount can have at most 2 decimal places")
        BigDecimal initialDeposit
) {
}
