package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.repository.CategoryTotal;

import java.math.BigDecimal;

public record CategoryTotalResponse(Long categoryId, String categoryName, TransactionType type, BigDecimal total) {

    // Always answer with 2 decimals, whatever scale the total comes with
    public static CategoryTotalResponse from(CategoryTotal categoryTotal) {
        return new CategoryTotalResponse(categoryTotal.categoryId(), categoryTotal.categoryName(),
                categoryTotal.type(), categoryTotal.total().setScale(2));
    }
}
