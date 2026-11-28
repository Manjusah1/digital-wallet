package com.manjusah.wallet.controller;

import com.manjusah.wallet.dto.AccountResponse;
import com.manjusah.wallet.dto.AmountRequest;
import com.manjusah.wallet.dto.CreateAccountRequest;
import com.manjusah.wallet.dto.PageResponse;
import com.manjusah.wallet.dto.TransactionResponse;
import com.manjusah.wallet.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final WalletService walletService;

    public AccountController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> create(@Valid @RequestBody CreateAccountRequest request) {
        AccountResponse created = walletService.createAccount(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{accountNumber}").buildAndExpand(created.accountNumber()).toUri();
        return ResponseEntity.status(HttpStatus.CREATED).location(location).body(created);
    }

    @GetMapping
    public List<AccountResponse> list() {
        return walletService.listAccounts();
    }

    @GetMapping("/{accountNumber}")
    public AccountResponse get(@PathVariable String accountNumber) {
        return walletService.getAccount(accountNumber);
    }

    @PostMapping("/{accountNumber}/deposit")
    public AccountResponse deposit(@PathVariable String accountNumber, @Valid @RequestBody AmountRequest request) {
        return walletService.deposit(accountNumber, request.amount(), request.description());
    }

    @PostMapping("/{accountNumber}/withdraw")
    public AccountResponse withdraw(@PathVariable String accountNumber, @Valid @RequestBody AmountRequest request) {
        return walletService.withdraw(accountNumber, request.amount(), request.description());
    }

    @GetMapping("/{accountNumber}/transactions")
    public PageResponse<TransactionResponse> transactions(@PathVariable String accountNumber,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "10") int size) {
        return walletService.history(accountNumber, page, size);
    }
}
