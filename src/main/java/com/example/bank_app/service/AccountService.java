package com.example.bank_app.service;

import com.example.bank_app.dto.*;
import com.example.bank_app.entity.*;
import com.example.bank_app.exception.ResourceNotFoundException;
import com.example.bank_app.repository.AccountRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class AccountService {

    private final AccountRepository repo;

    public AccountService(AccountRepository repo) { this.repo = repo; }

    @Transactional
    public AccountResponse create(CreateAccountRequest req) {
        Account a = new Account();
        a.setAccountNumber(generateAccountNumber());
        a.setHolderName(req.holderName());
        a.setBalance(req.initialDeposit() == null ? BigDecimal.ZERO : req.initialDeposit());
        return AccountResponse.from(repo.save(a));
    }

    @Transactional(readOnly = true)
    public AccountResponse get(Long id) { return AccountResponse.from(findOrThrow(id)); }

    @Transactional(readOnly = true)
    public Page<AccountResponse> list(Pageable pageable) {
        return repo.findAll(pageable).map(AccountResponse::from);
    }

    @Transactional
    public AccountResponse update(Long id, UpdateAccountRequest req) {
        Account a = findOrThrow(id);
        a.setHolderName(req.holderName());
        return AccountResponse.from(repo.save(a));
    }

    @Transactional
    public void delete(Long id) {
        Account a = findOrThrow(id);
        a.setStatus(AccountStatus.CLOSED);   // soft delete: banks keep records
        repo.save(a);
    }

    private Account findOrThrow(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + id));
    }

    private String generateAccountNumber() {
        String number;
        do {
            number = String.valueOf(ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L));
        } while (repo.existsByAccountNumber(number));
        return number;
    }
}