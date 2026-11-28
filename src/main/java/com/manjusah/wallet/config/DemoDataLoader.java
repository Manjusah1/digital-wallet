package com.manjusah.wallet.config;

import com.manjusah.wallet.dto.AccountResponse;
import com.manjusah.wallet.dto.CreateAccountRequest;
import com.manjusah.wallet.dto.TransferRequest;
import com.manjusah.wallet.repository.AccountRepository;
import com.manjusah.wallet.service.WalletService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Creates three sample accounts on an empty database so the demo page has something to show. */
@Component
@ConditionalOnProperty(name = "wallet.demo-data", havingValue = "true")
public class DemoDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    private final WalletService walletService;
    private final AccountRepository accountRepository;

    public DemoDataLoader(WalletService walletService, AccountRepository accountRepository) {
        this.walletService = walletService;
        this.accountRepository = accountRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (accountRepository.count() > 0) {
            return;
        }
        AccountResponse asha = walletService.createAccount(
                new CreateAccountRequest("Asha Verma", "asha@example.com", new BigDecimal("5000.00")));
        AccountResponse ravi = walletService.createAccount(
                new CreateAccountRequest("Ravi Kumar", "ravi@example.com", new BigDecimal("1200.00")));
        walletService.createAccount(
                new CreateAccountRequest("Neha Singh", "neha@example.com", new BigDecimal("300.00")));

        walletService.transfer(new TransferRequest(asha.accountNumber(), ravi.accountNumber(),
                new BigDecimal("750.00"), "Rent share"));
        walletService.withdraw(ravi.accountNumber(), new BigDecimal("200.00"), "ATM withdrawal");

        log.info("Loaded demo accounts: {}, {} and one more", asha.accountNumber(), ravi.accountNumber());
    }
}
