package com.manjusah.wallet.service;

import com.manjusah.wallet.dto.AccountResponse;
import com.manjusah.wallet.dto.CreateAccountRequest;
import com.manjusah.wallet.dto.PageResponse;
import com.manjusah.wallet.dto.TransactionResponse;
import com.manjusah.wallet.dto.TransferRequest;
import com.manjusah.wallet.dto.TransferResponse;
import com.manjusah.wallet.entity.Account;
import com.manjusah.wallet.entity.TransactionType;
import com.manjusah.wallet.entity.WalletTransaction;
import com.manjusah.wallet.exception.AccountNotFoundException;
import com.manjusah.wallet.exception.DuplicateEmailException;
import com.manjusah.wallet.exception.InsufficientBalanceException;
import com.manjusah.wallet.exception.InvalidTransferException;
import com.manjusah.wallet.repository.AccountRepository;
import com.manjusah.wallet.repository.WalletTransactionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * All money movement goes through this class.
 *
 * <p>Every method that changes a balance runs inside one database transaction and reads the
 * account with a row lock first. So either every step of an operation is saved, or none is,
 * and two requests on the same account always run one after the other.
 */
@Service
public class WalletService {

    private static final String ACCOUNT_PREFIX = "WAL";
    private static final int MAX_PAGE_SIZE = 50;

    private final AccountRepository accounts;
    private final WalletTransactionRepository transactions;
    private final SecureRandom random = new SecureRandom();

    public WalletService(AccountRepository accounts, WalletTransactionRepository transactions) {
        this.accounts = accounts;
        this.transactions = transactions;
    }

    // ---------------------------------------------------------------- accounts

    @Transactional
    public AccountResponse createAccount(CreateAccountRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (accounts.existsByEmailIgnoreCase(email)) {
            throw new DuplicateEmailException(email);
        }

        Account account = new Account(newAccountNumber(), request.holderName().trim(), email);
        try {
            account = accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            // Two requests with the same email raced past the check above; the unique index caught it.
            throw new DuplicateEmailException(email);
        }

        if (request.initialDeposit() != null && request.initialDeposit().signum() > 0) {
            BigDecimal initial = money(request.initialDeposit());
            account.credit(initial);
            record(account, TransactionType.DEPOSIT, initial, null, newReference(), "Opening deposit");
        }
        return AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> listAccounts() {
        return accounts.findAll().stream().map(AccountResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(String accountNumber) {
        return AccountResponse.from(find(accountNumber));
    }

    // ---------------------------------------------------------------- money movement

    @Transactional
    public AccountResponse deposit(String accountNumber, BigDecimal requested, String description) {
        BigDecimal amount = money(requested);
        Account account = lock(accountNumber);
        account.credit(amount);
        record(account, TransactionType.DEPOSIT, amount, null, newReference(), orDefault(description, "Deposit"));
        return AccountResponse.from(account);
    }

    @Transactional
    public AccountResponse withdraw(String accountNumber, BigDecimal requested, String description) {
        BigDecimal amount = money(requested);
        Account account = lock(accountNumber);
        if (!account.hasAtLeast(amount)) {
            throw new InsufficientBalanceException(accountNumber, account.getBalance(), amount);
        }
        account.debit(amount);
        record(account, TransactionType.WITHDRAWAL, amount, null, newReference(), orDefault(description, "Withdrawal"));
        return AccountResponse.from(account);
    }

    /**
     * Moves money between two accounts atomically.
     *
     * <p>Deadlock avoidance: if one request transfers A to B while another transfers B to A, and each
     * locked its own source first, they would wait on each other forever. Locking the two rows in
     * a fixed order (smaller account number first) means both requests queue on the same row.
     */
    @Transactional
    public TransferResponse transfer(TransferRequest request) {
        String fromNo = request.fromAccount().trim();
        String toNo = request.toAccount().trim();
        BigDecimal amount = money(request.amount());
        if (fromNo.equalsIgnoreCase(toNo)) {
            throw new InvalidTransferException("Cannot transfer to the same account");
        }

        boolean fromFirst = fromNo.compareTo(toNo) < 0;
        Account first = lock(fromFirst ? fromNo : toNo);
        Account second = lock(fromFirst ? toNo : fromNo);
        Account from = fromFirst ? first : second;
        Account to = fromFirst ? second : first;

        if (!from.hasAtLeast(amount)) {
            throw new InsufficientBalanceException(fromNo, from.getBalance(), amount);
        }

        String reference = newReference();
        String note = request.description();
        from.debit(amount);
        record(from, TransactionType.TRANSFER_OUT, amount, to.getAccountNumber(), reference,
                orDefault(note, "Transfer to " + to.getAccountNumber()));
        to.credit(amount);
        record(to, TransactionType.TRANSFER_IN, amount, from.getAccountNumber(), reference,
                orDefault(note, "Transfer from " + from.getAccountNumber()));

        return new TransferResponse(reference, from.getAccountNumber(), to.getAccountNumber(), amount,
                from.getBalance(), to.getBalance(), LocalDateTime.now());
    }

    // ---------------------------------------------------------------- history

    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> history(String accountNumber, int page, int size) {
        Account account = find(accountNumber);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageResponse.from(
                transactions.findByAccountIdOrderByCreatedAtDescIdDesc(account.getId(), PageRequest.of(safePage, safeSize)),
                TransactionResponse::from);
    }

    // ---------------------------------------------------------------- helpers

    private Account find(String accountNumber) {
        return accounts.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }

    private Account lock(String accountNumber) {
        return accounts.findByAccountNumberForUpdate(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }

    private void record(Account account, TransactionType type, BigDecimal amount,
                        String counterparty, String reference, String description) {
        transactions.save(new WalletTransaction(account, type, amount, counterparty, reference, description));
    }

    /** Rejects zero or negative amounts and fixes the scale to 2 decimals (validation already allows at most 2). */
    private static BigDecimal money(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Amount can have at most 2 decimal places");
        }
    }

    private static String orDefault(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static String newReference() {
        return UUID.randomUUID().toString();
    }

    /** WAL + 9 random digits, e.g. WAL482910375. Retries on the rare clash. */
    private String newAccountNumber() {
        String candidate;
        do {
            candidate = ACCOUNT_PREFIX + (100_000_000 + random.nextInt(900_000_000));
        } while (accounts.existsByAccountNumber(candidate));
        return candidate;
    }
}
