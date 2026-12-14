package com.example.bank_app.dto;

import com.example.bank_app.entity.Transaction;
import com.example.bank_app.entity.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransactionResponse(Long id, String accountNumber, TransactionType type,
                                  BigDecimal amount, BigDecimal balanceAfter,
                                  String reference, LocalDateTime createdAt) {
    public static TransactionResponse from(Transaction t) {
        return new TransactionResponse(t.getId(), t.getAccount().getAccountNumber(), t.getType(),
                t.getAmount(), t.getBalanceAfter(), t.getReference(), t.getCreatedAt());
    }
}