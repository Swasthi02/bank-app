package com.example.bank_app.service;

import com.example.bank_app.dto.*;
import com.example.bank_app.entity.*;
import com.example.bank_app.exception.*;
import com.example.bank_app.repository.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.UUID;

@Service
public class TransactionService {

    private final AccountRepository accounts;
    private final TransactionRepository txns;

    public TransactionService(AccountRepository accounts, TransactionRepository txns) {
        this.accounts = accounts;
        this.txns = txns;
    }

    @Transactional
    public TransactionResponse deposit(Long accountId, BigDecimal amount) {
        Account a = activeById(accountId);
        a.setBalance(a.getBalance().add(amount));
        return TransactionResponse.from(record(a, TransactionType.DEPOSIT, amount, null, null));
    }

    @Transactional
    public TransactionResponse withdraw(Long accountId, BigDecimal amount) {
        Account a = activeById(accountId);
        requireFunds(a, amount);
        a.setBalance(a.getBalance().subtract(amount));
        return TransactionResponse.from(record(a, TransactionType.WITHDRAWAL, amount, null, null));
    }

    @Transactional
    public TransactionResponse transfer(TransferRequest req, String idempotencyKey) {
        if (idempotencyKey != null) {
            var existing = txns.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return TransactionResponse.from(existing.get());   // replay: do nothing new
            }
        }
        if (req.fromAccountNumber().equals(req.toAccountNumber())) {
            throw new BusinessRuleException("Cannot transfer to the same account");
        }
        Account from = activeByNumber(req.fromAccountNumber());
        Account to = activeByNumber(req.toAccountNumber());
        requireFunds(from, req.amount());

        from.setBalance(from.getBalance().subtract(req.amount()));
        to.setBalance(to.getBalance().add(req.amount()));

        String reference = UUID.randomUUID().toString();
        Transaction debit = record(from, TransactionType.TRANSFER_OUT, req.amount(), reference, idempotencyKey);
        record(to, TransactionType.TRANSFER_IN, req.amount(), reference, null);
        return TransactionResponse.from(debit);
    }

    @Transactional(readOnly = true)
    public Page<TransactionResponse> history(Long accountId, Pageable pageable) {
        if (!accounts.existsById(accountId)) {
            throw new ResourceNotFoundException("Account not found: " + accountId);
        }
        return txns.findByAccountIdOrderByCreatedAtDesc(accountId, pageable)
                .map(TransactionResponse::from);
    }

    // ---- helpers ----

    private Transaction record(Account a, TransactionType type, BigDecimal amount,
                               String reference, String idempotencyKey) {
        accounts.save(a);
        Transaction t = new Transaction();
        t.setAccount(a);
        t.setType(type);
        t.setAmount(amount);
        t.setBalanceAfter(a.getBalance());
        t.setReference(reference);
        t.setIdempotencyKey(idempotencyKey);
        return txns.save(t);
    }

    private void requireFunds(Account a, BigDecimal amount) {
        if (a.getBalance().compareTo(amount) < 0) {
            throw new BusinessRuleException("Insufficient funds");
        }
    }

    private Account activeById(Long id) {
        Account a = accounts.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + id));
        requireActive(a);
        return a;
    }

    private Account activeByNumber(String number) {
        Account a = accounts.findByAccountNumber(number)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + number));
        requireActive(a);
        return a;
    }

    private void requireActive(Account a) {
        if (a.getStatus() != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("Account " + a.getAccountNumber() + " is not active");
        }
    }
}