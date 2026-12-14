package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.TransactionType;

public record CategoryResponse(Long id, String name, TransactionType type) {

    public static CategoryResponse from(Category category) {
        return new CategoryResponse(category.getId(), category.getName(), category.getType());
    }
}