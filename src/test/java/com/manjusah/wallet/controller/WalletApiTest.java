package com.manjusah.wallet.controller;

import com.manjusah.wallet.dto.AccountResponse;
import com.manjusah.wallet.dto.CreateAccountRequest;
import com.manjusah.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.UUID;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Full HTTP round trips through MockMvc: JSON in, status code and JSON out. */
@SpringBootTest(properties = "wallet.demo-data=false")
@AutoConfigureMockMvc
class WalletApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private WalletService walletService;

    @Test
    void createAccountReturns201WithLocation() throws Exception {
        String body = """
                {"holderName": "Manju Sah", "email": "%s", "initialDeposit": 250.50}
                """.formatted(uniqueEmail());

        mvc.perform(post("/api/accounts").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", matchesPattern(".*/api/accounts/WAL\\d{9}")))
                .andExpect(jsonPath("$.holderName").value("Manju Sah"))
                .andExpect(jsonPath("$.balance").value(250.50));
    }

    @Test
    void invalidInputReturns400WithFieldErrors() throws Exception {
        String body = """
                {"holderName": "M", "email": "not-an-email"}
                """;

        mvc.perform(post("/api/accounts").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors.email").value("Email must be valid"))
                .andExpect(jsonPath("$.errors.holderName").exists());
    }

    @Test
    void unknownAccountReturns404() throws Exception {
        mvc.perform(get("/api/accounts/WAL000000000"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Account WAL000000000 not found"));
    }

    @Test
    void depositRejectsZeroAndThreeDecimalAmounts() throws Exception {
        String account = newAccount("10").accountNumber();

        mvc.perform(post("/api/accounts/{no}/deposit", account)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\": 0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/accounts/{no}/deposit", account)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\": 1.005}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").value("Amount can have at most 2 decimal places"));
    }

    @Test
    void transferWithoutFundsReturns422() throws Exception {
        String from = newAccount("50").accountNumber();
        String to = newAccount("0").accountNumber();
        String body = """
                {"fromAccount": "%s", "toAccount": "%s", "amount": 75}
                """.formatted(from, to);

        mvc.perform(post("/api/transfers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Insufficient balance"));
    }

    @Test
    void transferAndHistoryRoundTrip() throws Exception {
        String from = newAccount("1000").accountNumber();
        String to = newAccount("0").accountNumber();
        String body = """
                {"fromAccount": "%s", "toAccount": "%s", "amount": 400, "description": "Books"}
                """.formatted(from, to);

        mvc.perform(post("/api/transfers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fromBalanceAfter").value(600.00))
                .andExpect(jsonPath("$.toBalanceAfter").value(400.00));

        mvc.perform(get("/api/accounts/{no}/transactions", to).param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("TRANSFER_IN"))
                .andExpect(jsonPath("$.content[0].description").value("Books"))
                .andExpect(jsonPath("$.content[0].counterparty").value(from));
    }

    private AccountResponse newAccount(String initialDeposit) {
        return walletService.createAccount(
                new CreateAccountRequest("Test User", uniqueEmail(), new BigDecimal(initialDeposit)));
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.com";
    }
}
