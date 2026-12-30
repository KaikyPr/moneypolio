package com.kaikypr.moneypolio.controller;

import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.repository.CategoryTotal;
import com.kaikypr.moneypolio.repository.MonthlyTotal;
import com.kaikypr.moneypolio.service.DailySummary;
import com.kaikypr.moneypolio.service.DatePeriod;
import com.kaikypr.moneypolio.service.MonthPeriod;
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
import java.time.YearMonth;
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

    private static final String BY_MONTH_URL = "/api/summaries/by-month";
    private static final String NOV_TO_DEC_QUERY = "startMonth=2026-11&endMonth=2026-12";
    private static final MonthPeriod NOV_TO_DEC = new MonthPeriod(YearMonth.of(2026, 11), YearMonth.of(2026, 12));

    private static final String BY_DAY_URL = "/api/summaries/by-day";
    private static final String THREE_DAYS_QUERY = "startDate=2026-12-01&endDate=2026-12-03";
    private static final DatePeriod THREE_DAYS =
            new DatePeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3));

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

    // ---------- GET by-month ----------

    @Test
    void byMonthReturns200WithTheMonthsInTheServiceOrderAndTwoDecimals() throws Exception {
        // Scales 0, 1 and 2: every value must be answered with 2 decimals
        when(summaryService.totalsByMonth(1L, NOV_TO_DEC)).thenReturn(List.of(
                new MonthlyTotal(YearMonth.of(2026, 11), BigDecimal.ZERO, new BigDecimal("4.4")),
                new MonthlyTotal(YearMonth.of(2026, 12), new BigDecimal("1000"), new BigDecimal("69.90"))));

        getByMonth(NOV_TO_DEC_QUERY)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("["
                        + "{\"month\":\"2026-11\",\"income\":0.00,\"expense\":4.40,\"net\":-4.40},"
                        + "{\"month\":\"2026-12\",\"income\":1000.00,\"expense\":69.90,\"net\":930.10}"
                        + "]"));

        verify(summaryService).totalsByMonth(1L, NOV_TO_DEC);
    }

    @Test
    void byMonthAcceptsAPeriodOf24Months() throws Exception {
        getByMonth("startMonth=2025-01&endMonth=2026-12").andExpect(status().isOk());

        verify(summaryService).totalsByMonth(1L, new MonthPeriod(YearMonth.of(2025, 1), YearMonth.of(2026, 12)));
    }

    @Test
    void byMonthReturns400ForAPeriodOf25Months() throws Exception {
        expectSingleFieldError(getByMonth("startMonth=2025-01&endMonth=2027-01"),
                "periodWithinLimit", "period must not exceed 24 months");
    }

    @Test
    void byMonthAcceptsAPeriodOfASingleMonth() throws Exception {
        getByMonth("startMonth=2026-12&endMonth=2026-12").andExpect(status().isOk());

        verify(summaryService).totalsByMonth(1L, new MonthPeriod(YearMonth.of(2026, 12), YearMonth.of(2026, 12)));
    }

    @ParameterizedTest
    @CsvSource({
            // Inverted by one month, and by more than 24 months: only one error either way
            "startMonth=2026-12&endMonth=2026-11",
            "startMonth=2029-12&endMonth=2026-11"
    })
    void byMonthReportsOnlyPeriodValidWhenThePeriodIsInverted(String query) throws Exception {
        expectSingleFieldError(getByMonth(query), "periodValid", "startMonth must not be after endMonth");
    }

    @ParameterizedTest
    @CsvSource({
            "endMonth=2026-12, startMonth",
            "startMonth=2026-11, endMonth",
            // An empty value counts as absent
            "startMonth=&endMonth=2026-12, startMonth",
            "startMonth=2026-11&endMonth=, endMonth"
    })
    void byMonthReturns400WhenAMonthIsMissingOrEmpty(String query, String field) throws Exception {
        expectSingleFieldError(getByMonth(query), field, "must not be null");
    }

    @Test
    void byMonthReturns400ReportingBothMonthsWhenBothAreMissing() throws Exception {
        expectValidationProblem(getByMonth(""))
                .andExpect(jsonPath("$.errors[*].field", contains("endMonth", "startMonth")))
                .andExpect(jsonPath("$.errors[*].message", contains("must not be null", "must not be null")));

        verifyNoInteractions(summaryService);
    }

    @ParameterizedTest
    @CsvSource({
            // Short English formats (Accept-Language: en): only yyyy-MM is accepted
            "startMonth=12/01/26&endMonth=2026-12, startMonth",
            "startMonth=2026-11&endMonth=12/01/26, endMonth",
            "startMonth=12/26&endMonth=2026-12, startMonth",
            "startMonth=2026-11&endMonth=12/26, endMonth",
            "startMonth=12/2026&endMonth=2026-12, startMonth",
            "startMonth=2026-11&endMonth=12/2026, endMonth",
            // A full date
            "startMonth=2026-12-01&endMonth=2026-12, startMonth",
            "startMonth=2026-11&endMonth=2026-12-01, endMonth",
            "startMonth=2026-13&endMonth=2026-12, startMonth",
            "startMonth=2026-1&endMonth=2026-12, startMonth",
            "startMonth=2026-11&endMonth=abc, endMonth"
    })
    void byMonthReturns400WhenAMonthCannotBeConverted(String query, String field) throws Exception {
        expectSingleFieldError(getByMonth(query), field, "invalid value");
    }

    @Test
    void byMonthReturns400WithoutTheUserIdHeader() throws Exception {
        expectProblem(mockMvc.perform(get(BY_MONTH_URL + "?" + NOV_TO_DEC_QUERY)));

        verifyNoInteractions(summaryService);
    }

    @Test
    void byMonthReturns400WhenTheUserIdHeaderIsNotNumeric() throws Exception {
        expectProblem(mockMvc.perform(get(BY_MONTH_URL + "?" + NOV_TO_DEC_QUERY).header(ApiHeaders.USER_ID, "abc")));

        verifyNoInteractions(summaryService);
    }

    // ---------- GET by-day ----------

    @Test
    void byDayReturns200WithTheDaysInTheServiceOrderAndTwoDecimals() throws Exception {
        // Scales 0, 1 and 2: every value must be answered with 2 decimals
        when(summaryService.totalsByDay(1L, THREE_DAYS)).thenReturn(List.of(
                new DailySummary(LocalDate.of(2026, 12, 1), BigDecimal.ZERO, new BigDecimal("25.5"),
                        new BigDecimal("-25.5")),
                new DailySummary(LocalDate.of(2026, 12, 2), new BigDecimal("0.0"), BigDecimal.ZERO,
                        new BigDecimal("-25.50")),
                new DailySummary(LocalDate.of(2026, 12, 3), new BigDecimal("1025.50"), new BigDecimal("0.00"),
                        new BigDecimal("1000"))));

        getByDay(THREE_DAYS_QUERY)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("["
                        + "{\"date\":\"2026-12-01\",\"income\":0.00,\"expense\":25.50,\"balance\":-25.50},"
                        + "{\"date\":\"2026-12-02\",\"income\":0.00,\"expense\":0.00,\"balance\":-25.50},"
                        + "{\"date\":\"2026-12-03\",\"income\":1025.50,\"expense\":0.00,\"balance\":1000.00}"
                        + "]"));

        verify(summaryService).totalsByDay(1L, THREE_DAYS);
    }

    @Test
    void byDayAcceptsAPeriodOf366Days() throws Exception {
        getByDay("startDate=2026-01-01&endDate=2027-01-01").andExpect(status().isOk());

        verify(summaryService).totalsByDay(1L,
                new DatePeriod(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)));
    }

    @Test
    void byDayReturns400ForAPeriodOf367Days() throws Exception {
        expectSingleFieldError(getByDay("startDate=2026-01-01&endDate=2027-01-02"),
                "periodWithinLimit", "period must not exceed 366 days");
    }

    @Test
    void byDayAcceptsAPeriodOfASingleDay() throws Exception {
        getByDay("startDate=2026-12-01&endDate=2026-12-01").andExpect(status().isOk());

        verify(summaryService).totalsByDay(1L,
                new DatePeriod(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1)));
    }

    @ParameterizedTest
    @CsvSource({
            // Inverted by one day, and by more than 366 days: only one error either way
            "startDate=2026-12-02&endDate=2026-12-01",
            "startDate=2028-12-31&endDate=2026-12-01"
    })
    void byDayReportsOnlyPeriodValidWhenThePeriodIsInverted(String query) throws Exception {
        expectSingleFieldError(getByDay(query), "periodValid", "startDate must not be after endDate");
    }

    @ParameterizedTest
    @CsvSource({
            "endDate=2026-12-31, startDate",
            "startDate=2026-12-01, endDate",
            // An empty value counts as absent
            "startDate=&endDate=2026-12-31, startDate",
            "startDate=2026-12-01&endDate=, endDate"
    })
    void byDayReturns400WhenADateIsMissingOrEmpty(String query, String field) throws Exception {
        expectSingleFieldError(getByDay(query), field, "must not be null");
    }

    @Test
    void byDayReturns400ReportingBothDatesWhenBothAreMissing() throws Exception {
        expectValidationProblem(getByDay(""))
                .andExpect(jsonPath("$.errors[*].field", contains("endDate", "startDate")))
                .andExpect(jsonPath("$.errors[*].message", contains("must not be null", "must not be null")));

        verifyNoInteractions(summaryService);
    }

    @ParameterizedTest
    @CsvSource({
            // Short English format (Accept-Language: en): only yyyy-MM-dd is accepted
            "startDate=12/01/26&endDate=2026-12-31, startDate",
            "startDate=2026-12-01&endDate=12/01/26, endDate",
            "startDate=01/12/2026&endDate=2026-12-31, startDate",
            // A month without the day, as in by-month
            "startDate=2026-12&endDate=2026-12-31, startDate",
            "startDate=2026-02-30&endDate=2026-12-31, startDate",
            "startDate=2026-12-01&endDate=abc, endDate"
    })
    void byDayReturns400WhenADateCannotBeConverted(String query, String field) throws Exception {
        expectSingleFieldError(getByDay(query), field, "invalid value");
    }

    @Test
    void byDayReturns400WithoutTheUserIdHeader() throws Exception {
        expectProblem(mockMvc.perform(get(BY_DAY_URL + "?" + THREE_DAYS_QUERY)));

        verifyNoInteractions(summaryService);
    }

    @Test
    void byDayReturns400WhenTheUserIdHeaderIsNotNumeric() throws Exception {
        expectProblem(mockMvc.perform(get(BY_DAY_URL + "?" + THREE_DAYS_QUERY).header(ApiHeaders.USER_ID, "abc")));

        verifyNoInteractions(summaryService);
    }

    // ---------- helpers ----------

    private ResultActions getByCategory(String query) throws Exception {
        return getAsUser1(BY_CATEGORY_URL, query);
    }

    private ResultActions getByMonth(String query) throws Exception {
        return getAsUser1(BY_MONTH_URL, query);
    }

    private ResultActions getByDay(String query) throws Exception {
        return getAsUser1(BY_DAY_URL, query);
    }

    /** Accept-Language is fixed because the Bean Validation messages follow the client's language. */
    private ResultActions getAsUser1(String url, String query) throws Exception {
        return mockMvc.perform(get(url + "?" + query)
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
