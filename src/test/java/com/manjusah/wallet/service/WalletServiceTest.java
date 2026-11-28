package com.manjusah.wallet.service;

import com.manjusah.wallet.dto.AccountResponse;
import com.manjusah.wallet.dto.CreateAccountRequest;
import com.manjusah.wallet.dto.PageResponse;
import com.manjusah.wallet.dto.TransactionResponse;
import com.manjusah.wallet.dto.TransferRequest;
import com.manjusah.wallet.dto.TransferResponse;
import com.manjusah.wallet.entity.TransactionType;
import com.manjusah.wallet.exception.DuplicateEmailException;
import com.manjusah.wallet.exception.InsufficientBalanceException;
import com.manjusah.wallet.exception.InvalidTransferException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "wallet.demo-data=false")
class WalletServiceTest {

    @Autowired
    private WalletService walletService;

    @Test
    void openingDepositIsRecordedAsFirstTransaction() {
        AccountResponse account = newAccount("500");

        assertThat(account.accountNumber()).matches("WAL\\d{9}");
        assertThat(account.balance()).isEqualByComparingTo("500");

        PageResponse<TransactionResponse> history = walletService.history(account.accountNumber(), 0, 10);
        assertThat(history.content()).singleElement().satisfies(txn -> {
            assertThat(txn.type()).isEqualTo(TransactionType.DEPOSIT);
            assertThat(txn.balanceAfter()).isEqualByComparingTo("500");
        });
    }

    @Test
    void depositAndWithdrawUpdateBalance() {
        AccountResponse account = newAccount("100");

        walletService.deposit(account.accountNumber(), new BigDecimal("50.25"), null);
        AccountResponse after = walletService.withdraw(account.accountNumber(), new BigDecimal("20.25"), "Snacks");

        assertThat(after.balance()).isEqualByComparingTo("130.00");
    }

    @Test
    void withdrawingMoreThanBalanceFailsAndChangesNothing() {
        AccountResponse account = newAccount("100");

        assertThatThrownBy(() -> walletService.withdraw(account.accountNumber(), new BigDecimal("100.01"), null))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(balanceOf(account)).isEqualByComparingTo("100");
        assertThat(walletService.history(account.accountNumber(), 0, 10).totalElements()).isEqualTo(1);
    }

    @Test
    void transferMovesMoneyAndWritesTwoLinkedRows() {
        AccountResponse from = newAccount("500");
        AccountResponse to = newAccount("100");

        TransferResponse result = walletService.transfer(
                new TransferRequest(from.accountNumber(), to.accountNumber(), new BigDecimal("200"), null));

        assertThat(result.fromBalanceAfter()).isEqualByComparingTo("300");
        assertThat(result.toBalanceAfter()).isEqualByComparingTo("300");

        TransactionResponse out = walletService.history(from.accountNumber(), 0, 1).content().get(0);
        TransactionResponse in = walletService.history(to.accountNumber(), 0, 1).content().get(0);
        assertThat(out.type()).isEqualTo(TransactionType.TRANSFER_OUT);
        assertThat(in.type()).isEqualTo(TransactionType.TRANSFER_IN);
        assertThat(out.reference()).isEqualTo(in.reference()).isEqualTo(result.reference());
        assertThat(out.counterparty()).isEqualTo(to.accountNumber());
        assertThat(in.counterparty()).isEqualTo(from.accountNumber());
    }

    @Test
    void failedTransferRollsBackBothSides() {
        AccountResponse from = newAccount("500");
        AccountResponse to = newAccount("100");

        assertThatThrownBy(() -> walletService.transfer(
                new TransferRequest(from.accountNumber(), to.accountNumber(), new BigDecimal("900"), null)))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(balanceOf(from)).isEqualByComparingTo("500");
        assertThat(balanceOf(to)).isEqualByComparingTo("100");
        assertThat(walletService.history(from.accountNumber(), 0, 10).totalElements()).isEqualTo(1);
        assertThat(walletService.history(to.accountNumber(), 0, 10).totalElements()).isEqualTo(1);
    }

    @Test
    void transferToSameAccountIsRejected() {
        AccountResponse account = newAccount("500");

        assertThatThrownBy(() -> walletService.transfer(
                new TransferRequest(account.accountNumber(), account.accountNumber(), BigDecimal.TEN, null)))
                .isInstanceOf(InvalidTransferException.class);
    }

    @Test
    void emailMustBeUniqueIgnoringCase() {
        String email = UUID.randomUUID() + "@example.com";
        walletService.createAccount(new CreateAccountRequest("First Person", email, null));

        assertThatThrownBy(() -> walletService.createAccount(
                new CreateAccountRequest("Second Person", email.toUpperCase(), null)))
                .isInstanceOf(DuplicateEmailException.class);
    }

    @Test
    void historyIsNewestFirstAndPaged() {
        AccountResponse account = newAccount("0");
        for (int i = 1; i <= 5; i++) {
            walletService.deposit(account.accountNumber(), new BigDecimal(i), "Deposit " + i);
        }

        PageResponse<TransactionResponse> firstPage = walletService.history(account.accountNumber(), 0, 2);
        PageResponse<TransactionResponse> lastPage = walletService.history(account.accountNumber(), 2, 2);

        assertThat(firstPage.totalElements()).isEqualTo(5);
        assertThat(firstPage.totalPages()).isEqualTo(3);
        assertThat(firstPage.content()).extracting(TransactionResponse::description)
                .containsExactly("Deposit 5", "Deposit 4");
        assertThat(lastPage.content()).extracting(TransactionResponse::description)
                .containsExactly("Deposit 1");
        assertThat(lastPage.last()).isTrue();
    }

    private AccountResponse newAccount(String initialDeposit) {
        return walletService.createAccount(new CreateAccountRequest(
                "Test User", UUID.randomUUID() + "@example.com", new BigDecimal(initialDeposit)));
    }

    private BigDecimal balanceOf(AccountResponse account) {
        return walletService.getAccount(account.accountNumber()).balance();
    }
}
