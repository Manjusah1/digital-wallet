package com.manjusah.wallet.exception;

import java.math.BigDecimal;

public class InsufficientBalanceException extends RuntimeException {
    public InsufficientBalanceException(String accountNumber, BigDecimal balance, BigDecimal requested) {
        super("Insufficient balance in " + accountNumber + ": available " + balance.toPlainString()
                + ", requested " + requested.toPlainString());
    }
}
