package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.service.DatePeriod;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

// The fields come from the query string. Both dates are required and inclusive
public record DatePeriodRequest(
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {

    private static final int MAX_DAYS = 366;

    // Both rules accept a null date, because @NotNull already reports it.
    // Primitive boolean: Bean Validation only treats "is" methods as getters when they return boolean
    @AssertTrue(message = "startDate must not be after endDate")
    public boolean isPeriodValid() {
        return startDate == null || endDate == null || !startDate.isAfter(endDate);
    }

    // An inverted period is accepted here, because isPeriodValid already reports it
    @AssertTrue(message = "period must not exceed " + MAX_DAYS + " days")
    public boolean isPeriodWithinLimit() {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            return true;
        }
        // DAYS.between leaves out the end date; + 1 counts both ends
        return ChronoUnit.DAYS.between(startDate, endDate) + 1 <= MAX_DAYS;
    }

    public DatePeriod toPeriod() {
        return new DatePeriod(startDate, endDate);
    }
}
