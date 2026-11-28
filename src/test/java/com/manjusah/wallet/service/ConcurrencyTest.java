package com.manjusah.wallet.service;

import com.manjusah.wallet.dto.AccountResponse;
import com.manjusah.wallet.dto.CreateAccountRequest;
import com.manjusah.wallet.dto.TransferRequest;
import com.manjusah.wallet.exception.InsufficientBalanceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fires many requests at the same instant to prove the row locks work.
 * Without the locks, two threads could both read "balance = 10" and both withdraw, leaving -10.
 */
@SpringBootTest(properties = "wallet.demo-data=false")
class ConcurrencyTest {

    private static final int THREADS = 100;

    @Autowired
    private WalletService walletService;

    @Test
    void concurrentWithdrawalsNeverOverdraw() throws Exception {
        // 500 in the account, 100 threads each try to take 10: exactly 50 can succeed.
        String account = newAccount("500").accountNumber();
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();

        runAllAtOnce(THREADS, i -> {
            try {
                walletService.withdraw(account, BigDecimal.TEN, null);
                succeeded.incrementAndGet();
            } catch (InsufficientBalanceException ex) {
                rejected.incrementAndGet();
            }
        });

        assertThat(succeeded).hasValue(50);
        assertThat(rejected).hasValue(50);
        assertThat(walletService.getAccount(account).balance()).isEqualByComparingTo("0.00");
        // 1 opening deposit + 50 withdrawals
        assertThat(walletService.history(account, 0, 1).totalElements()).isEqualTo(51);
    }

    @Test
    void opposingTransfersDoNotDeadlockAndConserveMoney() throws Exception {
        // Half the threads send A -> B, half send B -> A, all at once. Locking in a fixed
        // order means no deadlock, and the total money in the system stays 2000.
        String a = newAccount("1000").accountNumber();
        String b = newAccount("1000").accountNumber();

        runAllAtOnce(THREADS, i -> {
            boolean aToB = i % 2 == 0;
            walletService.transfer(new TransferRequest(aToB ? a : b, aToB ? b : a, BigDecimal.TEN, null));
        });

        BigDecimal balanceA = walletService.getAccount(a).balance();
        BigDecimal balanceB = walletService.getAccount(b).balance();
        assertThat(balanceA.add(balanceB)).isEqualByComparingTo("2000.00");
        assertThat(balanceA).isEqualByComparingTo("1000.00");
        assertThat(balanceB).isEqualByComparingTo("1000.00");
    }

    /** Starts every task together using a latch, waits for all, and rethrows the first failure. */
    private void runAllAtOnce(int count, Task task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(32);
        CountDownLatch startGun = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int index = i;
            futures.add(pool.submit(() -> {
                startGun.await();
                task.run(index);
                return null;
            }));
        }
        startGun.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
    }

    @FunctionalInterface
    private interface Task {
        void run(int index) throws Exception;
    }

    private AccountResponse newAccount(String initialDeposit) {
        return walletService.createAccount(new CreateAccountRequest(
                "Load Test", UUID.randomUUID() + "@example.com", new BigDecimal(initialDeposit)));
    }
}
