package com.kaikypr.moneypolio.controller;

import com.kaikypr.moneypolio.dto.BalanceResponse;
import com.kaikypr.moneypolio.service.TransactionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BalanceController {

    private final TransactionService transactionService;

    public BalanceController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @GetMapping("/api/balance")
    public BalanceResponse get(@RequestHeader(ApiHeaders.USER_ID) Long userId) {
        return BalanceResponse.from(transactionService.getBalance(userId));
    }
}
