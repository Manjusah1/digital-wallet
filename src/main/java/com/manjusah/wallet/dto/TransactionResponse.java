package com.manjusah.wallet.dto;

import com.manjusah.wallet.entity.TransactionType;
import com.manjusah.wallet.entity.WalletTransaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransactionResponse(
        Long id,
        TransactionType type,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String counterparty,
        String reference,
        String description,
        LocalDateTime createdAt
) {
    public static TransactionResponse from(WalletTransaction txn) {
        return new TransactionResponse(
                txn.getId(),
                txn.getType(),
                txn.getAmount(),
                txn.getBalanceAfter(),
                txn.getCounterparty(),
                txn.getReference(),
                txn.getDescription(),
                txn.getCreatedAt());
    }
}
