package com.kaikypr.moneypolio.exception;

import com.kaikypr.moneypolio.entity.TransactionType;

public class DuplicateCategoryException extends RuntimeException {

    public DuplicateCategoryException(String name, TransactionType type) {
        super("Category '" + name + "' (" + type + ") already exists");
    }
}