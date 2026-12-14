package com.example.bank_app.controller;

import com.example.bank_app.dto.*;
import com.example.bank_app.service.TransactionService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class TransactionController {

    private final TransactionService service;

    public TransactionController(TransactionService service) { this.service = service; }

    @PostMapping("/accounts/{id}/deposit")
    public ResponseEntity<TransactionResponse> deposit(@PathVariable Long id,
                                                       @Valid @RequestBody AmountRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.deposit(id, req.amount()));
    }

    @PostMapping("/accounts/{id}/withdraw")
    public ResponseEntity<TransactionResponse> withdraw(@PathVariable Long id,
                                                        @Valid @RequestBody AmountRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.withdraw(id, req.amount()));
    }

    @PostMapping("/transfers")
    public ResponseEntity<TransactionResponse> transfer(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.transfer(req, idempotencyKey));
    }

    @GetMapping("/accounts/{id}/transactions")
    public Page<TransactionResponse> history(@PathVariable Long id, Pageable pageable) {
        return service.history(id, pageable);
    }
}