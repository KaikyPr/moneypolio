package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.service.MonthPeriod;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

import java.time.YearMonth;
import java.time.temporal.ChronoUnit;

// The fields come from the query string. Both months are required and inclusive.
// No @DateTimeFormat: unlike LocalDate, Spring's default for YearMonth is already the ISO format (2026-12)
// and does not follow the client's language
public record MonthPeriodRequest(
        @NotNull YearMonth startMonth,
        @NotNull YearMonth endMonth) {

    private static final int MAX_MONTHS = 24;

    // Both rules accept a null month, because @NotNull already reports it.
    // Primitive boolean: Bean Validation only treats "is" methods as getters when they return boolean
    @AssertTrue(message = "startMonth must not be after endMonth")
    public boolean isPeriodValid() {
        return startMonth == null || endMonth == null || !startMonth.isAfter(endMonth);
    }

    // An inverted period is accepted here, because isPeriodValid already reports it
    @AssertTrue(message = "period must not exceed " + MAX_MONTHS + " months")
    public boolean isPeriodWithinLimit() {
        if (startMonth == null || endMonth == null || startMonth.isAfter(endMonth)) {
            return true;
        }
        // MONTHS.between leaves out the end month; + 1 counts both ends
        return ChronoUnit.MONTHS.between(startMonth, endMonth) + 1 <= MAX_MONTHS;
    }

    public MonthPeriod toPeriod() {
        return new MonthPeriod(startMonth, endMonth);
    }
}
