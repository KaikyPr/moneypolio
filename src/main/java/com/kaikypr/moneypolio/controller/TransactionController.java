package com.kaikypr.moneypolio.controller;

import com.kaikypr.moneypolio.dto.TransactionFilterRequest;
import com.kaikypr.moneypolio.dto.TransactionRequest;
import com.kaikypr.moneypolio.dto.TransactionResponse;
import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.service.TransactionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping
    public ResponseEntity<TransactionResponse> create(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                                      @Valid @RequestBody TransactionRequest request) {
        Transaction transaction = transactionService.create(userId, request.toCommand());

        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(transaction.getId())
                .toUri();

        return ResponseEntity.created(location).body(TransactionResponse.from(transaction));
    }

    @GetMapping
    public List<TransactionResponse> list(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                          @Valid @ModelAttribute TransactionFilterRequest filter) {
        return transactionService.list(userId, filter.toFilter()).stream()
                .map(TransactionResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public TransactionResponse get(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                   @PathVariable Long id) {
        return TransactionResponse.from(transactionService.get(userId, id));
    }

    @PutMapping("/{id}")
    public TransactionResponse update(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                      @PathVariable Long id,
                                      @Valid @RequestBody TransactionRequest request) {
        return TransactionResponse.from(transactionService.update(userId, id, request.toCommand()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@RequestHeader(ApiHeaders.USER_ID) Long userId,
                                       @PathVariable Long id) {
        transactionService.delete(userId, id);
        return ResponseEntity.noContent().build();
    }
}
