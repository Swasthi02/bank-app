package com.example.bank_app.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;

public record CreateAccountRequest(
        @NotBlank String holderName,
        @DecimalMin("0.00") BigDecimal initialDeposit) {}