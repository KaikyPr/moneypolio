package com.kaikypr.moneypolio.controller;

import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.repository.CategoryTotal;
import com.kaikypr.moneypolio.service.DatePeriod;
import com.kaikypr.moneypolio.service.SummaryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web slice test for SummaryController: no database, no JPA.
 *
 * The totals are checked against the raw body, not with jsonPath: jsonPath reads numbers as double,
 * so 1000 and 1000.00 would look the same. The raw string also proves the field order.
 */
@WebMvcTest(SummaryController.class)
class SummaryControllerTest {

    private static final String BY_CATEGORY_URL = "/api/summaries/by-category";
    private static final String DECEMBER_QUERY = "startDate=2026-12-01&endDate=2026-12-31";
    private static final DatePeriod DECEMBER =
            new DatePeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SummaryService summaryService;

    // ---------- GET by-category ----------

    @Test
    void byCategoryReturns200WithTheTotalsInTheServiceOrderAndTwoDecimals() throws Exception {
        // Scales 2, 1 and 0: every total must be answered with 2 decimals
        when(summaryService.totalsByCategory(1L, DECEMBER)).thenReturn(List.of(
                new CategoryTotal(20L, "Food", TransactionType.EXPENSE, new BigDecimal("65.50")),
                new CategoryTotal(22L, "Transport", TransactionType.EXPENSE, new BigDecimal("4.4")),
                new CategoryTotal(21L, "Salary", TransactionType.INCOME, new BigDecimal("1000"))));

        getByCategory(DECEMBER_QUERY)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("["
                        + "{\"categoryId\":20,\"categoryName\":\"Food\",\"type\":\"EXPENSE\",\"total\":65.50},"
                        + "{\"categoryId\":22,\"categoryName\":\"Transport\",\"type\":\"EXPENSE\",\"total\":4.40},"
                        + "{\"categoryId\":21,\"categoryName\":\"Salary\",\"type\":\"INCOME\",\"total\":1000.00}"
                        + "]"));

        verify(summaryService).totalsByCategory(1L, DECEMBER);
    }

    @Test
    void byCategoryReturns200WithAnEmptyArray() throws Exception {
        when(summaryService.totalsByCategory(1L, DECEMBER)).thenReturn(List.of());

        getByCategory(DECEMBER_QUERY)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("[]"));

        // Without this, a wrong user or period would also answer [] (the default of the mock)
        verify(summaryService).totalsByCategory(1L, DECEMBER);
    }

    @Test
    void byCategoryAcceptsAPeriodOf366Days() throws Exception {
        getByCategory("startDate=2026-01-01&endDate=2027-01-01").andExpect(status().isOk());

        verify(summaryService).totalsByCategory(1L,
                new DatePeriod(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)));
    }

    @Test
    void byCategoryReturns400ForAPeriodOf367Days() throws Exception {
        expectSingleFieldError(getByCategory("startDate=2026-01-01&endDate=2027-01-02"),
                "periodWithinLimit", "period must not exceed 366 days");
    }

    @Test
    void byCategoryAcceptsAPeriodOfASingleDay() throws Exception {
        getByCategory("startDate=2026-12-01&endDate=2026-12-01").andExpect(status().isOk());

        verify(summaryService).totalsByCategory(1L,
                new DatePeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1)));
    }

    @ParameterizedTest
    @CsvSource({
            // Inverted by one day, and by more than 366 days: only one error either way
            "startDate=2026-12-02&endDate=2026-12-01",
            "startDate=2028-12-31&endDate=2026-12-01"
    })
    void byCategoryReportsOnlyPeriodValidWhenThePeriodIsInverted(String query) throws Exception {
        expectSingleFieldError(getByCategory(query), "periodValid", "startDate must not be after endDate");
    }

    @ParameterizedTest
    @CsvSource({
            "endDate=2026-12-31, startDate",
            "startDate=2026-12-01, endDate",
            // An empty value counts as absent
            "startDate=&endDate=2026-12-31, startDate",
            "startDate=2026-12-01&endDate=, endDate"
    })
    void byCategoryReturns400WhenADateIsMissingOrEmpty(String query, String field) throws Exception {
        expectSingleFieldError(getByCategory(query), field, "must not be null");
    }

    @Test
    void byCategoryReturns400ReportingBothDatesWhenBothAreMissing() throws Exception {
        expectValidationProblem(getByCategory(""))
                .andExpect(jsonPath("$.errors[*].field", contains("endDate", "startDate")))
                .andExpect(jsonPath("$.errors[*].message", contains("must not be null", "must not be null")));

        verifyNoInteractions(summaryService);
    }

    @ParameterizedTest
    @CsvSource({
            "startDate=2026-02-30&endDate=2026-12-31, startDate",
            "startDate=01/12/2026&endDate=2026-12-31, startDate",
            "startDate=2026-12-01&endDate=abc, endDate",
            // Without @DateTimeFormat, Spring would accept this as the short English format (Accept-Language: en)
            "startDate=12/01/26&endDate=2026-12-31, startDate",
            "startDate=2026-12-01&endDate=12/01/26, endDate"
    })
    void byCategoryReturns400WhenADateCannotBeConverted(String query, String field) throws Exception {
        expectSingleFieldError(getByCategory(query), field, "invalid value");
    }

    @Test
    void byCategoryReturns400WithoutTheUserIdHeader() throws Exception {
        expectProblem(mockMvc.perform(get(BY_CATEGORY_URL + "?" + DECEMBER_QUERY)));

        verifyNoInteractions(summaryService);
    }

    @Test
    void byCategoryReturns400WhenTheUserIdHeaderIsNotNumeric() throws Exception {
        expectProblem(mockMvc.perform(get(BY_CATEGORY_URL + "?" + DECEMBER_QUERY).header(ApiHeaders.USER_ID, "abc")));

        verifyNoInteractions(summaryService);
    }

    // ---------- helpers ----------

    /** Accept-Language is fixed because the Bean Validation messages follow the client's language. */
    private ResultActions getByCategory(String query) throws Exception {
        return mockMvc.perform(get(BY_CATEGORY_URL + "?" + query)
                .header(ApiHeaders.USER_ID, "1")
                .header("Accept-Language", "en"));
    }

    private void expectSingleFieldError(ResultActions actions, String field, String message) throws Exception {
        expectValidationProblem(actions)
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].message").value(message));
        verifyNoInteractions(summaryService);
    }

    private static ResultActions expectValidationProblem(ResultActions actions) throws Exception {
        return expectProblem(actions)
                .andExpect(jsonPath("$.detail").value("Validation failed for one or more fields"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    /** Every error in this class must be a 400 ProblemDetail (RFC 9457). */
    private static ResultActions expectProblem(ResultActions actions) throws Exception {
        return actions
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").isNotEmpty());
    }
}
