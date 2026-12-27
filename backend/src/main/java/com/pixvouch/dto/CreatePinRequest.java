package com.pixvouch.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreatePinRequest(
        @NotNull(message = "posX is required")
        @DecimalMin(value = "0.00", message = "posX must be between 0.00 and 100.00")
        @DecimalMax(value = "100.00", message = "posX must be between 0.00 and 100.00")
        @Digits(integer = 3, fraction = 2, message = "posX must have at most 2 decimal places")
        BigDecimal posX,

        @NotNull(message = "posY is required")
        @DecimalMin(value = "0.00", message = "posY must be between 0.00 and 100.00")
        @DecimalMax(value = "100.00", message = "posY must be between 0.00 and 100.00")
        @Digits(integer = 3, fraction = 2, message = "posY must have at most 2 decimal places")
        BigDecimal posY,

        @NotBlank(message = "commentText is required")
        @Size(max = 5000, message = "commentText must not exceed 5000 characters")
        String commentText
) {
}
