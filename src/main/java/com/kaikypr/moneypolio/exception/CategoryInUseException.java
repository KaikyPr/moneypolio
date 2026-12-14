package com.kaikypr.moneypolio.exception;

public class CategoryInUseException extends RuntimeException {

    public CategoryInUseException(Long categoryId) {
        super("Category " + categoryId + " has transactions and cannot be deleted");
    }
}
