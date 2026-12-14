package com.kaikypr.moneypolio.dto;

import java.math.BigDecimal;

public record BalanceResponse(BigDecimal balance) {

    // The COALESCE of a user without transactions returns 0 (scale 0); always answer with 2 decimals
    public static BalanceResponse from(BigDecimal balance) {
        return new BalanceResponse(balance.setScale(2));
    }
}
