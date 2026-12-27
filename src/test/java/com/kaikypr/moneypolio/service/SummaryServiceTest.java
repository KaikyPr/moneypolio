package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.repository.CategoryTotal;
import com.kaikypr.moneypolio.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test for SummaryService: no Spring context, no database.
 * The repository is a Mockito mock (strict stubs).
 */
@ExtendWith(MockitoExtension.class)
class SummaryServiceTest {

    private static final Long USER_ID = 1L;
    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);

    @Mock
    private TransactionRepository transactionRepository;

    private SummaryService summaryService;

    @BeforeEach
    void setUp() {
        summaryService = new SummaryService(transactionRepository);
    }

    @Test
    void totalsByCategoryPassesTheUserAndTheDatesInOrderAndReturnsTheListUnchanged() {
        List<CategoryTotal> totals = List.of(
                new CategoryTotal(20L, "Food", TransactionType.EXPENSE, new BigDecimal("65.50")),
                new CategoryTotal(21L, "Salary", TransactionType.INCOME, new BigDecimal("1000.00")));
        when(transactionRepository.sumByCategoryByUserId(USER_ID, DEC_1, DEC_31)).thenReturn(totals);

        List<CategoryTotal> result = summaryService.totalsByCategory(USER_ID, new DatePeriod(DEC_1, DEC_31));

        assertThat(result).isSameAs(totals);
        verify(transactionRepository).sumByCategoryByUserId(USER_ID, DEC_1, DEC_31);
        verifyNoMoreInteractions(transactionRepository);
    }
}
