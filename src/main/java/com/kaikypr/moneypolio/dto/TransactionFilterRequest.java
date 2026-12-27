package com.kaikypr.moneypolio.dto;

import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.service.TransactionFilter;
import com.kaikypr.moneypolio.service.TransactionSort;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

// The fields come from the query string. Null means "no filter"; the defaults are applied by the service
public record TransactionFilterRequest(
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
        Long categoryId,
        TransactionType type,
        TransactionSort sort,
        @Min(1) @Max(100) Integer limit) {

    // Primitive boolean: Bean Validation only treats "is" methods as getters when they return boolean
    @AssertTrue(message = "startDate must not be after endDate")
    public boolean isPeriodValid() {
        return startDate == null || endDate == null || !startDate.isAfter(endDate);
    }

    public TransactionFilter toFilter() {
        return new TransactionFilter(startDate, endDate, categoryId, type, sort, limit);
    }
}
