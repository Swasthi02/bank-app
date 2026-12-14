package com.example.bank_app.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record AmountRequest(@NotNull @DecimalMin("0.01") BigDecimal amount) {}