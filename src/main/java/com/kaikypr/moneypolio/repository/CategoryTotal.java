package com.kaikypr.moneypolio.repository;

import com.kaikypr.moneypolio.entity.TransactionType;

import java.math.BigDecimal;

/**
 * Result row of TransactionRepository.sumByCategoryByUserId, filled by a JPQL constructor expression.
 * The query passes the values by position, so the component order must match its SELECT.
 * The total is always positive: the type says whether it is income or expense.
 */
public record CategoryTotal(Long categoryId, String categoryName, TransactionType type, BigDecimal total) {
}
