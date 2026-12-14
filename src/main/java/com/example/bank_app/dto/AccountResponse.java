package com.example.bank_app.dto;

import com.example.bank_app.entity.Account;
import com.example.bank_app.entity.AccountStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AccountResponse(Long id, String accountNumber, String holderName,
                              BigDecimal balance, AccountStatus status, LocalDateTime createdAt) {
    public static AccountResponse from(Account a) {
        return new AccountResponse(a.getId(), a.getAccountNumber(), a.getHolderName(),
                a.getBalance(), a.getStatus(), a.getCreatedAt());
    }
}