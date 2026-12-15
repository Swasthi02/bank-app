package com.example.bank_app.service;

import com.example.bank_app.dto.TransactionResponse;
import com.example.bank_app.dto.TransferRequest;
import com.example.bank_app.entity.Account;
import com.example.bank_app.entity.AccountStatus;
import com.example.bank_app.entity.Transaction;
import com.example.bank_app.entity.TransactionType;
import com.example.bank_app.exception.BusinessRuleException;
import com.example.bank_app.exception.ResourceNotFoundException;
import com.example.bank_app.repository.AccountRepository;
import com.example.bank_app.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock AccountRepository accounts;
    @Mock TransactionRepository txns;
    @InjectMocks TransactionService service;

    @BeforeEach
    void setUp() {
        // saving a transaction just hands the same object back, like the real repository does
        lenient().when(txns.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ---------- deposit / withdraw ----------

    @Test
    void deposit_increasesBalanceAndRecordsTransaction() {
        Account a = account("111", "Asha", "100.00", AccountStatus.ACTIVE);
        when(accounts.findById(1L)).thenReturn(Optional.of(a));

        TransactionResponse response = service.deposit(1L, new BigDecimal("50.00"));

        assertThat(a.getBalance()).isEqualByComparingTo("150.00");
        assertThat(response.type()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(response.balanceAfter()).isEqualByComparingTo("150.00");
        verify(txns).save(any(Transaction.class));
    }

    @Test
    void withdraw_insufficientFunds_throwsAndChangesNothing() {
        Account a = account("111", "Asha", "50.00", AccountStatus.ACTIVE);
        when(accounts.findById(1L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.withdraw(1L, new BigDecimal("100.00")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Insufficient funds");

        assertThat(a.getBalance()).isEqualByComparingTo("50.00");
        verify(txns, never()).save(any(Transaction.class));
    }

    @Test
    void withdraw_exactBalance_isAllowed() {
        Account a = account("111", "Asha", "100.00", AccountStatus.ACTIVE);
        when(accounts.findById(1L)).thenReturn(Optional.of(a));

        service.withdraw(1L, new BigDecimal("100.00"));

        assertThat(a.getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void withdraw_fromClosedAccount_throws() {
        Account a = account("111", "Asha", "500.00", AccountStatus.CLOSED);
        when(accounts.findById(1L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.withdraw(1L, new BigDecimal("10.00")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("not active");

        verify(txns, never()).save(any(Transaction.class));
    }

    @Test
    void deposit_unknownAccount_throwsNotFound() {
        when(accounts.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deposit(99L, new BigDecimal("10.00")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------- transfer ----------

    @Test
    void transfer_movesMoneyAndRecordsBothLegs() {
        Account from = account("111", "Asha", "1000.00", AccountStatus.ACTIVE);
        Account to = account("222", "Ravi", "500.00", AccountStatus.ACTIVE);
        when(accounts.findByAccountNumber("111")).thenReturn(Optional.of(from));
        when(accounts.findByAccountNumber("222")).thenReturn(Optional.of(to));

        TransactionResponse response = service.transfer(
                new TransferRequest("111", "222", new BigDecimal("300.00")), "key-1");

        assertThat(from.getBalance()).isEqualByComparingTo("700.00");
        assertThat(to.getBalance()).isEqualByComparingTo("800.00");
        assertThat(response.type()).isEqualTo(TransactionType.TRANSFER_OUT);

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(txns, times(2)).save(captor.capture());
        List<Transaction> saved = captor.getAllValues();
        Transaction debit = saved.get(0);
        Transaction credit = saved.get(1);

        assertThat(debit.getType()).isEqualTo(TransactionType.TRANSFER_OUT);
        assertThat(credit.getType()).isEqualTo(TransactionType.TRANSFER_IN);
        assertThat(debit.getReference()).isNotNull().isEqualTo(credit.getReference());
        assertThat(debit.getIdempotencyKey()).isEqualTo("key-1");
        assertThat(credit.getIdempotencyKey()).isNull();
        assertThat(debit.getBalanceAfter()).isEqualByComparingTo("700.00");
        assertThat(credit.getBalanceAfter()).isEqualByComparingTo("800.00");
    }

    @Test
    void transfer_toSameAccount_throwsBeforeTouchingAnything() {
        assertThatThrownBy(() -> service.transfer(
                new TransferRequest("111", "111", new BigDecimal("10.00")), null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Cannot transfer to the same account");

        verify(accounts, never()).findByAccountNumber(any());
        verify(txns, never()).save(any(Transaction.class));
    }

    @Test
    void transfer_insufficientFunds_throwsAndBalancesUnchanged() {
        Account from = account("111", "Asha", "100.00", AccountStatus.ACTIVE);
        Account to = account("222", "Ravi", "500.00", AccountStatus.ACTIVE);
        when(accounts.findByAccountNumber("111")).thenReturn(Optional.of(from));
        when(accounts.findByAccountNumber("222")).thenReturn(Optional.of(to));

        assertThatThrownBy(() -> service.transfer(
                new TransferRequest("111", "222", new BigDecimal("300.00")), null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Insufficient funds");

        assertThat(from.getBalance()).isEqualByComparingTo("100.00");
        assertThat(to.getBalance()).isEqualByComparingTo("500.00");
        verify(txns, never()).save(any(Transaction.class));
    }

    @Test
    void transfer_toClosedAccount_throws() {
        Account from = account("111", "Asha", "1000.00", AccountStatus.ACTIVE);
        Account to = account("222", "Ravi", "500.00", AccountStatus.CLOSED);
        when(accounts.findByAccountNumber("111")).thenReturn(Optional.of(from));
        when(accounts.findByAccountNumber("222")).thenReturn(Optional.of(to));

        assertThatThrownBy(() -> service.transfer(
                new TransferRequest("111", "222", new BigDecimal("10.00")), null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("not active");

        assertThat(from.getBalance()).isEqualByComparingTo("1000.00");
    }

    @Test
    void transfer_toUnknownAccount_throwsNotFound() {
        Account from = account("111", "Asha", "1000.00", AccountStatus.ACTIVE);
        when(accounts.findByAccountNumber("111")).thenReturn(Optional.of(from));
        when(accounts.findByAccountNumber("999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.transfer(
                new TransferRequest("111", "999", new BigDecimal("10.00")), null))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThat(from.getBalance()).isEqualByComparingTo("1000.00");
    }

    @Test
    void transfer_withRepeatedIdempotencyKey_returnsOriginalAndMovesNoMoney() {
        Account from = account("111", "Asha", "700.00", AccountStatus.ACTIVE);
        Transaction original = new Transaction();
        original.setAccount(from);
        original.setType(TransactionType.TRANSFER_OUT);
        original.setAmount(new BigDecimal("300.00"));
        original.setBalanceAfter(new BigDecimal("700.00"));
        original.setReference("ref-1");
        original.setIdempotencyKey("key-1");
        when(txns.findByIdempotencyKey("key-1")).thenReturn(Optional.of(original));

        TransactionResponse response = service.transfer(
                new TransferRequest("111", "222", new BigDecimal("300.00")), "key-1");

        assertThat(response.reference()).isEqualTo("ref-1");
        assertThat(from.getBalance()).isEqualByComparingTo("700.00");
        verify(accounts, never()).findByAccountNumber(any());
        verify(txns, never()).save(any(Transaction.class));
    }

    // ---------- history ----------

    @Test
    void history_unknownAccount_throwsNotFound() {
        when(accounts.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> service.history(99L, PageRequest.of(0, 10)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------- helper ----------

    private Account account(String number, String holder, String balance, AccountStatus status) {
        Account a = new Account();
        a.setAccountNumber(number);
        a.setHolderName(holder);
        a.setBalance(new BigDecimal(balance));
        a.setStatus(status);
        return a;
    }
}