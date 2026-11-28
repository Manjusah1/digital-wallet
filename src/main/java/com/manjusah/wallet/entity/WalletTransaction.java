package com.manjusah.wallet.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One line in an account's statement. Rows are append-only: they are never updated or deleted.
 * A transfer writes two rows (TRANSFER_OUT and TRANSFER_IN) that share the same reference.
 */
@Entity
@Table(name = "wallet_transactions", indexes = {
        // The history screen asks "rows for this account, newest first", so index exactly that.
        @Index(name = "idx_txn_account_created", columnList = "account_id, created_at"),
        @Index(name = "idx_txn_reference", columnList = "reference")
})
public class WalletTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionType type;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, precision = 15, scale = 2)
    private BigDecimal balanceAfter;

    /** The other account in a transfer; null for deposits and withdrawals. */
    @Column(name = "counterparty", length = 12)
    private String counterparty;

    @Column(nullable = false, length = 36)
    private String reference;

    @Column(length = 140)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected WalletTransaction() {
        // required by JPA
    }

    public WalletTransaction(Account account, TransactionType type, BigDecimal amount,
                             String counterparty, String reference, String description) {
        this.account = account;
        this.type = type;
        this.amount = amount;
        this.balanceAfter = account.getBalance();
        this.counterparty = counterparty;
        this.reference = reference;
        this.description = description;
    }

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Account getAccount() { return account; }
    public TransactionType getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
    public String getCounterparty() { return counterparty; }
    public String getReference() { return reference; }
    public String getDescription() { return description; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
