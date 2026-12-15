package com.example.bank_app;

import com.example.bank_app.dto.AccountResponse;
import com.example.bank_app.dto.CreateAccountRequest;
import com.example.bank_app.dto.TransactionResponse;
import com.example.bank_app.dto.TransferRequest;
import com.example.bank_app.entity.TransactionType;
import com.example.bank_app.exception.BusinessRuleException;
import com.example.bank_app.repository.AccountRepository;
import com.example.bank_app.service.AccountService;
import com.example.bank_app.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class MoneyMovementIntegrationTest {

    @Autowired AccountService accountService;
    @Autowired TransactionService transactionService;
    @Autowired AccountRepository accounts;

    @Test
    void transfer_persistsBalancesAndBothLedgerEntries() {
        AccountResponse asha = open("Asha", "1000.00");
        AccountResponse ravi = open("Ravi", "500.00");

        transactionService.transfer(
                new TransferRequest(asha.accountNumber(), ravi.accountNumber(), new BigDecimal("300.00")), null);

        assertThat(balanceOf(asha.id())).isEqualByComparingTo("700.00");
        assertThat(balanceOf(ravi.id())).isEqualByComparingTo("800.00");
        assertThat(ledger(asha.id())).extracting(TransactionResponse::type)
                .containsExactly(TransactionType.TRANSFER_OUT);
        assertThat(ledger(ravi.id())).extracting(TransactionResponse::type)
                .containsExactly(TransactionType.TRANSFER_IN);
    }

    @Test
    void transfer_withSameIdempotencyKey_movesMoneyOnlyOnce() {
        AccountResponse asha = open("Asha", "1000.00");
        AccountResponse ravi = open("Ravi", "500.00");
        String key = UUID.randomUUID().toString();
        TransferRequest request =
                new TransferRequest(asha.accountNumber(), ravi.accountNumber(), new BigDecimal("300.00"));

        TransactionResponse first = transactionService.transfer(request, key);
        TransactionResponse second = transactionService.transfer(request, key);

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(balanceOf(asha.id())).isEqualByComparingTo("700.00");
        assertThat(balanceOf(ravi.id())).isEqualByComparingTo("800.00");
        assertThat(ledger(asha.id())).hasSize(1);
    }

    @Test
    void failedTransfer_leavesBalancesAndLedgerUntouched() {
        AccountResponse asha = open("Asha", "100.00");
        AccountResponse ravi = open("Ravi", "500.00");

        assertThatThrownBy(() -> transactionService.transfer(
                new TransferRequest(asha.accountNumber(), ravi.accountNumber(), new BigDecimal("300.00")), null))
                .isInstanceOf(BusinessRuleException.class);

        assertThat(balanceOf(asha.id())).isEqualByComparingTo("100.00");
        assertThat(balanceOf(ravi.id())).isEqualByComparingTo("500.00");
        assertThat(ledger(asha.id())).isEmpty();
        assertThat(ledger(ravi.id())).isEmpty();
    }

    @Test
    void concurrentWithdrawals_neverOverdrawAndLedgerMatchesBalance() throws Exception {
        AccountResponse account = open("Concurrent", "500.00");
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                ready.countDown();
                go.await();                       // all threads fire at the same moment
                try {
                    transactionService.withdraw(account.id(), new BigDecimal("100.00"));
                    return true;
                } catch (Exception e) {           // conflict or insufficient funds
                    return false;
                }
            }));
        }
        ready.await();
        go.countDown();

        int successes = 0;
        for (Future<Boolean> f : results) {
            if (f.get(30, TimeUnit.SECONDS)) successes++;
        }
        pool.shutdown();

        BigDecimal expected = new BigDecimal("500.00")
                .subtract(new BigDecimal("100.00").multiply(BigDecimal.valueOf(successes)));

        assertThat(successes).isBetween(1, 5);                    // funds only cover 5 withdrawals
        assertThat(balanceOf(account.id())).isEqualByComparingTo(expected);
        assertThat(balanceOf(account.id())).isNotNegative();
        assertThat(ledger(account.id())).hasSize(successes);      // no lost updates, no phantom entries
    }

    // ---------- helpers ----------

    private AccountResponse open(String holder, String balance) {
        return accountService.create(new CreateAccountRequest(holder, new BigDecimal(balance)));
    }

    private BigDecimal balanceOf(Long id) {
        return accounts.findById(id).orElseThrow().getBalance();
    }

    private List<TransactionResponse> ledger(Long accountId) {
        return transactionService.history(accountId, PageRequest.of(0, 50)).getContent();
    }
}