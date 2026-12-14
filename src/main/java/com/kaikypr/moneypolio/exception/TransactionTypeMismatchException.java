package com.kaikypr.moneypolio.exception;

import com.kaikypr.moneypolio.entity.TransactionType;

public class TransactionTypeMismatchException extends RuntimeException {

    public TransactionTypeMismatchException(TransactionType transactionType, Long categoryId,
                                            TransactionType categoryType) {
        super("Transaction type " + transactionType + " does not match type " + categoryType
                + " of category " + categoryId);
    }
}
