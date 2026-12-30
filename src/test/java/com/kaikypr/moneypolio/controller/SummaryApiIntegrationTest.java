package com.kaikypr.moneypolio.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end test of the summary API: full Spring context, real PostgreSQL, HTTP layer via MockMvc.
 *
 * On purpose this class is NOT @Transactional: each request runs and commits in its own service
 * transaction, exactly like in production. So a summary only sees what the previous requests really
 * wrote to the database, never entities still pending in a session shared with the test.
 *
 * Most bodies are compared as raw text against values calculated by hand: that checks the 2 decimals,
 * the order, the number of items and the exact fields at once.
 *
 * Since nothing is rolled back, every row created here is deleted in @AfterEach, children first.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SummaryApiIntegrationTest {

    private static final String TRANSACTIONS = "/api/transactions";
    private static final String CATEGORIES = "/api/categories";
    private static final String BALANCE = "/api/balance";
    private static final String BY_CATEGORY = "/api/summaries/by-category";
    private static final String BY_MONTH = "/api/summaries/by-month";
    private static final String BY_DAY = "/api/summaries/by-day";

    // Exclusive text, so that finding it in a summary can only mean a leak
    private static final String DESCRIPTION = "private-note";
    private static final String ONLY_IN_B = "Zoo";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        // Children first: both foreign keys are ON DELETE RESTRICT
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM transactions WHERE user_id = ?", userId);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM categories WHERE user_id = ?", userId);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdUserIds.clear();
    }

    // ---------- correct answers ----------

    @Test
    void theThreeSummariesAnswerTheExpectedValuesWithTwoDecimals() throws Exception {
        Long userId = insertUser("User A");
        CategoryIds categories = createReferenceScenario(userId);

        assertSummaries(userId, referenceSummaries(categories));
        assertThat(body(userId, BALANCE)).isEqualTo("{\"balance\":2144.60}");
    }

    // ---------- consistency between the endpoints ----------

    @ParameterizedTest
    @CsvSource({
            // month, income, expense, net, balance on the eve, balance on the last day
            "2026-11, 500.00, 0.00, 500.00, 0.00, 500.00",
            "2026-12, 2000.00, 55.40, 1944.60, 500.00, 2444.60",
            "2027-01, 0.00, 300.00, -300.00, 2444.60, 2144.60"
    })
    void monthDaysAndCategoriesAgreeWithEachOther(YearMonth month, BigDecimal income, BigDecimal expense,
                                                  BigDecimal net, BigDecimal eveBalance,
                                                  BigDecimal lastBalance) throws Exception {
        Long userId = insertUser("User A");
        createReferenceScenario(userId);
        LocalDate firstDay = month.atDay(1);
        LocalDate lastDay = month.atEndOfMonth();
        LocalDate eve = firstDay.minusDays(1);

        List<Map<String, Object>> months = items(byMonth(userId, month.toString(), month.toString()));
        List<Map<String, Object>> days = items(byDay(userId, firstDay.toString(), lastDay.toString()));
        List<Map<String, Object>> categories = items(byCategory(userId, firstDay.toString(), lastDay.toString()));
        List<Map<String, Object>> eveDays = items(byDay(userId, eve.toString(), eve.toString()));

        assertThat(months).hasSize(1);
        assertThat(days).hasSize(month.lengthOfMonth());
        assertThat(eveDays).hasSize(1);
        BigDecimal monthIncome = decimal(months.getFirst(), "income");
        BigDecimal monthExpense = decimal(months.getFirst(), "expense");
        BigDecimal monthNet = decimal(months.getFirst(), "net");
        BigDecimal balanceOnTheEve = decimal(eveDays.getFirst(), "balance");
        BigDecimal balanceOnTheLastDay = decimal(days.getLast(), "balance");

        // Fixed values first: two endpoints could agree on a wrong value
        assertThat(monthIncome).isEqualByComparingTo(income);
        assertThat(monthExpense).isEqualByComparingTo(expense);
        assertThat(monthNet).isEqualByComparingTo(net);
        assertThat(balanceOnTheEve).isEqualByComparingTo(eveBalance);
        assertThat(balanceOnTheLastDay).isEqualByComparingTo(lastBalance);

        // Month and days
        assertThat(sum(days, "income")).isEqualByComparingTo(monthIncome);
        assertThat(sum(days, "expense")).isEqualByComparingTo(monthExpense);

        // Month and categories
        assertThat(sum(ofType(categories, "INCOME"), "total")).isEqualByComparingTo(monthIncome);
        assertThat(sum(ofType(categories, "EXPENSE"), "total")).isEqualByComparingTo(monthExpense);

        // The balance grows exactly by the net of the month
        assertThat(balanceOnTheLastDay).isEqualByComparingTo(balanceOnTheEve.add(monthNet));
    }

    @Test
    void lastDailyBalanceMatchesTheTotalBalanceOnlyWhenThePeriodReachesTheLastTransaction() throws Exception {
        Long userId = insertUser("User A");
        createReferenceScenario(userId);

        Map<String, Object> balanceBody = JsonPath.read(body(userId, BALANCE), "$");
        BigDecimal totalBalance = decimal(balanceBody, "balance");
        BigDecimal untilLastTransaction =
                decimal(items(byDay(userId, "2026-12-01", "2027-01-01")).getLast(), "balance");
        BigDecimal untilDecember = decimal(items(byDay(userId, "2026-12-01", "2026-12-31")).getLast(), "balance");

        assertThat(totalBalance).isEqualByComparingTo("2144.60");
        assertThat(untilLastTransaction).isEqualByComparingTo(totalBalance);

        // The expense of January 1st is the whole difference
        assertThat(untilDecember).isEqualByComparingTo("2444.60");
        assertThat(untilDecember.subtract(totalBalance)).isEqualByComparingTo("300.00");
    }

    // ---------- summaries follow the transactions ----------

    @Test
    void summariesFollowATransactionFromCreationToDeletion() throws Exception {
        Long userId = insertUser("User A");
        CategoryIds ids = createReferenceScenario(userId);
        Summaries before = summariesOf(userId);
        assertThat(before).usingRecursiveComparison().isEqualTo(referenceSummaries(ids));

        // Create: 10.10 more of expense on December 10th
        Long transactionId = createTransaction(userId, "10.10", "EXPENSE", "2026-12-10", ids.food());
        assertSummaries(userId, new Summaries(
                json(category(ids.food(), "Food", "EXPENSE", "61.10"),
                        category(ids.transport(), "Transport", "EXPENSE", "4.40"),
                        category(ids.salary(), "Salary", "INCOME", "2000.00")),
                json(category(ids.food(), "Food", "EXPENSE", "300.00")),
                "[]",
                json(month("2026-11", "500.00", "0.00", "500.00"),
                        month("2026-12", "2000.00", "65.50", "1934.50"),
                        month("2027-01", "0.00", "300.00", "-300.00"),
                        month("2027-02", "0.00", "0.00", "0.00")),
                json(day("2026-12-01", "0.00", "51.00", "449.00"),
                        emptyDays("2026-12-02", "2026-12-04", "449.00"),
                        day("2026-12-05", "2000.00", "0.00", "2449.00"),
                        emptyDays("2026-12-06", "2026-12-09", "2449.00"),
                        day("2026-12-10", "0.00", "10.10", "2438.90"),
                        emptyDays("2026-12-11", "2026-12-30", "2438.90"),
                        day("2026-12-31", "0.00", "4.40", "2434.50"),
                        day("2027-01-01", "0.00", "300.00", "2134.50"),
                        emptyDays("2027-01-02", "2027-02-28", "2134.50"))));

        // Edit the amount: 10.10 becomes 20.25
        updateTransaction(userId, transactionId, "20.25", "EXPENSE", "2026-12-10", ids.food());
        assertSummaries(userId, new Summaries(
                json(category(ids.food(), "Food", "EXPENSE", "71.25"),
                        category(ids.transport(), "Transport", "EXPENSE", "4.40"),
                        category(ids.salary(), "Salary", "INCOME", "2000.00")),
                json(category(ids.food(), "Food", "EXPENSE", "300.00")),
                "[]",
                json(month("2026-11", "500.00", "0.00", "500.00"),
                        month("2026-12", "2000.00", "75.65", "1924.35"),
                        month("2027-01", "0.00", "300.00", "-300.00"),
                        month("2027-02", "0.00", "0.00", "0.00")),
                json(day("2026-12-01", "0.00", "51.00", "449.00"),
                        emptyDays("2026-12-02", "2026-12-04", "449.00"),
                        day("2026-12-05", "2000.00", "0.00", "2449.00"),
                        emptyDays("2026-12-06", "2026-12-09", "2449.00"),
                        day("2026-12-10", "0.00", "20.25", "2428.75"),
                        emptyDays("2026-12-11", "2026-12-30", "2428.75"),
                        day("2026-12-31", "0.00", "4.40", "2424.35"),
                        day("2027-01-01", "0.00", "300.00", "2124.35"),
                        emptyDays("2027-01-02", "2027-02-28", "2124.35"))));

        // Edit the date: the 20.25 leaves December and enters January
        updateTransaction(userId, transactionId, "20.25", "EXPENSE", "2027-01-15", ids.food());
        assertSummaries(userId, new Summaries(
                json(category(ids.food(), "Food", "EXPENSE", "51.00"),
                        category(ids.transport(), "Transport", "EXPENSE", "4.40"),
                        category(ids.salary(), "Salary", "INCOME", "2000.00")),
                json(category(ids.food(), "Food", "EXPENSE", "320.25")),
                "[]",
                json(month("2026-11", "500.00", "0.00", "500.00"),
                        month("2026-12", "2000.00", "55.40", "1944.60"),
                        month("2027-01", "0.00", "320.25", "-320.25"),
                        month("2027-02", "0.00", "0.00", "0.00")),
                json(day("2026-12-01", "0.00", "51.00", "449.00"),
                        emptyDays("2026-12-02", "2026-12-04", "449.00"),
                        day("2026-12-05", "2000.00", "0.00", "2449.00"),
                        emptyDays("2026-12-06", "2026-12-30", "2449.00"),
                        day("2026-12-31", "0.00", "4.40", "2444.60"),
                        day("2027-01-01", "0.00", "300.00", "2144.60"),
                        emptyDays("2027-01-02", "2027-01-14", "2144.60"),
                        day("2027-01-15", "0.00", "20.25", "2124.35"),
                        emptyDays("2027-01-16", "2027-02-28", "2124.35"))));

        // Edit to a category of the other type: the 20.25 goes from expense to income
        updateTransaction(userId, transactionId, "20.25", "INCOME", "2027-01-15", ids.salary());
        assertSummaries(userId, new Summaries(
                json(category(ids.food(), "Food", "EXPENSE", "51.00"),
                        category(ids.transport(), "Transport", "EXPENSE", "4.40"),
                        category(ids.salary(), "Salary", "INCOME", "2000.00")),
                json(category(ids.food(), "Food", "EXPENSE", "300.00"),
                        category(ids.salary(), "Salary", "INCOME", "20.25")),
                "[]",
                json(month("2026-11", "500.00", "0.00", "500.00"),
                        month("2026-12", "2000.00", "55.40", "1944.60"),
                        month("2027-01", "20.25", "300.00", "-279.75"),
                        month("2027-02", "0.00", "0.00", "0.00")),
                json(day("2026-12-01", "0.00", "51.00", "449.00"),
                        emptyDays("2026-12-02", "2026-12-04", "449.00"),
                        day("2026-12-05", "2000.00", "0.00", "2449.00"),
                        emptyDays("2026-12-06", "2026-12-30", "2449.00"),
                        day("2026-12-31", "0.00", "4.40", "2444.60"),
                        day("2027-01-01", "0.00", "300.00", "2144.60"),
                        emptyDays("2027-01-02", "2027-01-14", "2144.60"),
                        day("2027-01-15", "20.25", "0.00", "2164.85"),
                        emptyDays("2027-01-16", "2027-02-28", "2164.85"))));

        // Delete: the same bodies as before the creation
        deleteTransaction(userId, transactionId);
        assertSummaries(userId, before);
    }

    // ---------- isolation ----------

    @Test
    void eachUserSeesOnlyTheOwnTotalsAndTheOwnHistory() throws Exception {
        Long userA = insertUser("User A");
        Long userB = insertUser("User B");
        CategoryIds idsA = createReferenceScenario(userA);
        CategoryIds idsB = createScenarioOfB(userB);

        // On December 20th and in February only B has transactions: A gets zeros and repeats the own balance
        assertSummaries(userA, referenceSummaries(idsA));

        // On December 31st and in January only A has transactions: B gets zeros and repeats the own balance
        assertSummaries(userB, new Summaries(
                json(category(idsB.transport(), ONLY_IN_B, "EXPENSE", "40.00"),
                        category(idsB.food(), "Food", "EXPENSE", "14.00"),
                        category(idsB.salary(), "Salary", "INCOME", "300.00")),
                "[]",
                json(category(idsB.salary(), "Salary", "INCOME", "90.00")),
                json(month("2026-11", "70.00", "0.00", "70.00"),
                        month("2026-12", "300.00", "54.00", "246.00"),
                        month("2027-01", "0.00", "0.00", "0.00"),
                        month("2027-02", "90.00", "0.00", "90.00")),
                json(day("2026-12-01", "0.00", "14.00", "56.00"),
                        emptyDays("2026-12-02", "2026-12-04", "56.00"),
                        day("2026-12-05", "300.00", "0.00", "356.00"),
                        emptyDays("2026-12-06", "2026-12-19", "356.00"),
                        day("2026-12-20", "0.00", "40.00", "316.00"),
                        emptyDays("2026-12-21", "2027-02-09", "316.00"),
                        day("2027-02-10", "90.00", "0.00", "406.00"),
                        emptyDays("2027-02-11", "2027-02-28", "406.00"))));
    }

    @Test
    void changesInTheTransactionsOfBDoNotChangeTheSummariesOfA() throws Exception {
        Long userA = insertUser("User A");
        Long userB = insertUser("User B");
        createReferenceScenario(userA);
        CategoryIds idsB = createScenarioOfB(userB);
        Summaries beforeA = summariesOf(userA);
        Summaries previousB = summariesOf(userB);

        // In the history before the daily period, then inside it, then as the other type.
        // Each step must change B: otherwise "A did not change" would prove nothing
        Long transactionId = createTransaction(userB, "33.33", "EXPENSE", "2026-11-10", idsB.food());
        assertSummaries(userA, beforeA);
        previousB = assertChanged(userB, previousB);

        updateTransaction(userB, transactionId, "44.44", "EXPENSE", "2026-12-05", idsB.food());
        assertSummaries(userA, beforeA);
        previousB = assertChanged(userB, previousB);

        updateTransaction(userB, transactionId, "44.44", "INCOME", "2026-12-05", idsB.salary());
        assertSummaries(userA, beforeA);
        previousB = assertChanged(userB, previousB);

        deleteTransaction(userB, transactionId);
        assertSummaries(userA, beforeA);
        assertChanged(userB, previousB);
    }

    @Test
    void aMissingUserGets200WithNoCategoriesAndZerosEverywhere() throws Exception {
        Long existing = insertUser("User A");
        createReferenceScenario(existing);
        // IDENTITY values only grow, so this id is not assigned while the test runs
        Long missingUser = existing + 1_000_000L;

        assertSummaries(missingUser, new Summaries(
                "[]",
                "[]",
                "[]",
                json(month("2026-11", "0.00", "0.00", "0.00"),
                        month("2026-12", "0.00", "0.00", "0.00"),
                        month("2027-01", "0.00", "0.00", "0.00"),
                        month("2027-02", "0.00", "0.00", "0.00")),
                json(emptyDays("2026-12-01", "2027-02-28", "0.00"))));
    }

    // ---------- shape and privacy ----------

    @Test
    void responsesHaveOnlyTheDocumentedFieldsAndNoPrivateData() throws Exception {
        String emailA = uniqueEmail();
        String emailB = uniqueEmail();
        Long userA = insertUser("User A", emailA);
        Long userB = insertUser("User B", emailB);
        createReferenceScenario(userA);
        CategoryIds idsB = createScenarioOfB(userB);

        String categories = byCategory(userA, "2026-11-01", "2027-02-28");
        String months = byMonth(userA, "2026-11", "2027-02");
        String days = byDay(userA, "2026-11-01", "2027-02-28");

        assertThat(items(categories)).hasSize(3)
                .allSatisfy(item -> assertThat(item)
                        .containsOnlyKeys("categoryId", "categoryName", "type", "total"));
        assertThat(items(months)).hasSize(4)
                .allSatisfy(item -> assertThat(item).containsOnlyKeys("month", "income", "expense", "net"));
        assertThat(items(days)).hasSize(120)
                .allSatisfy(item -> assertThat(item).containsOnlyKeys("date", "income", "expense", "balance"));

        assertThat(List.of(categories, months, days)).allSatisfy(json -> assertThat(json)
                .doesNotContain(emailA, emailB, "hashed-password", "passwordHash", "userId", "User A", "User B",
                        "description", DESCRIPTION, ONLY_IN_B));

        // The ids are compared as values: as text, id 12 would be "found" inside 120
        List<Long> categoryIds = items(categories).stream()
                .map(item -> ((Number) item.get("categoryId")).longValue())
                .toList();
        assertThat(categoryIds).doesNotContain(idsB.salary(), idsB.transport(), idsB.food());

        // The exclusive name does reach the API for its owner, so its absence above means isolation
        assertThat(byCategory(userB, "2026-11-01", "2027-02-28")).contains("\"" + ONLY_IN_B + "\"");
    }

    // ---------- errors ----------

    @ParameterizedTest
    @CsvSource({
            BY_CATEGORY + ", startDate=2026-12-31&endDate=2026-12-01",
            BY_MONTH + ", startMonth=2026-12&endMonth=2026-11",
            BY_DAY + ", startDate=2026-12-31&endDate=2026-12-01"
    })
    void anInvertedPeriodReturns400WithoutInternalNames(String url, String query) throws Exception {
        Long userId = insertUser("User A");

        mockMvc.perform(get(url + "?" + query).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Validation failed for one or more fields"))
                .andExpect(jsonPath("$.errors[*].field", contains("periodValid")))
                .andExpect(content().string(not(containsString("com.kaikypr"))))
                .andExpect(content().string(not(containsString("java."))));
    }

    // ---------- scenarios ----------

    /** For B, "transport" holds the category that only B has. */
    private record CategoryIds(Long salary, Long transport, Long food) {
    }

    /**
     * The ids go in the opposite direction of the expected order (Food, Transport, Salary),
     * so ordering by id alone would fail. Income and expense both have a repeated amount on the same day.
     */
    private CategoryIds createReferenceScenario(Long userId) throws Exception {
        CategoryIds ids = new CategoryIds(
                createCategory(userId, "Salary", "INCOME"),
                createCategory(userId, "Transport", "EXPENSE"),
                createCategory(userId, "Food", "EXPENSE"));
        createTransaction(userId, "500.00", "INCOME", "2026-11-10", ids.salary());
        createTransaction(userId, "25.50", "EXPENSE", "2026-12-01", ids.food());
        createTransaction(userId, "25.50", "EXPENSE", "2026-12-01", ids.food());
        createTransaction(userId, "1000.00", "INCOME", "2026-12-05", ids.salary());
        createTransaction(userId, "1000.00", "INCOME", "2026-12-05", ids.salary());
        createTransaction(userId, "4.40", "EXPENSE", "2026-12-31", ids.transport());
        createTransaction(userId, "300.00", "EXPENSE", "2027-01-01", ids.food());
        return ids;
    }

    private static Summaries referenceSummaries(CategoryIds ids) {
        return new Summaries(
                json(category(ids.food(), "Food", "EXPENSE", "51.00"),
                        category(ids.transport(), "Transport", "EXPENSE", "4.40"),
                        category(ids.salary(), "Salary", "INCOME", "2000.00")),
                json(category(ids.food(), "Food", "EXPENSE", "300.00")),
                "[]",
                json(month("2026-11", "500.00", "0.00", "500.00"),
                        month("2026-12", "2000.00", "55.40", "1944.60"),
                        month("2027-01", "0.00", "300.00", "-300.00"),
                        month("2027-02", "0.00", "0.00", "0.00")),
                json(day("2026-12-01", "0.00", "51.00", "449.00"),
                        emptyDays("2026-12-02", "2026-12-04", "449.00"),
                        day("2026-12-05", "2000.00", "0.00", "2449.00"),
                        emptyDays("2026-12-06", "2026-12-30", "2449.00"),
                        day("2026-12-31", "0.00", "4.40", "2444.60"),
                        day("2027-01-01", "0.00", "300.00", "2144.60"),
                        emptyDays("2027-01-02", "2027-02-28", "2144.60")));
    }

    /** Same names and dates as A with other amounts, plus a day (December 20th) and a month (February) only of B. */
    private CategoryIds createScenarioOfB(Long userId) throws Exception {
        CategoryIds ids = new CategoryIds(
                createCategory(userId, "Salary", "INCOME"),
                createCategory(userId, ONLY_IN_B, "EXPENSE"),
                createCategory(userId, "Food", "EXPENSE"));
        createTransaction(userId, "70.00", "INCOME", "2026-11-10", ids.salary());
        createTransaction(userId, "7.00", "EXPENSE", "2026-12-01", ids.food());
        createTransaction(userId, "7.00", "EXPENSE", "2026-12-01", ids.food());
        createTransaction(userId, "300.00", "INCOME", "2026-12-05", ids.salary());
        createTransaction(userId, "40.00", "EXPENSE", "2026-12-20", ids.transport());
        createTransaction(userId, "90.00", "INCOME", "2027-02-10", ids.salary());
        return ids;
    }

    // ---------- summaries: actual and expected ----------

    /** Raw bodies. byMonth goes from 2026-11 to 2027-02 and byDay from 2026-12-01 to 2027-02-28. */
    private record Summaries(String decemberCategories, String januaryCategories, String februaryCategories,
                             String byMonth, String byDay) {
    }

    private Summaries summariesOf(Long userId) throws Exception {
        return new Summaries(
                byCategory(userId, "2026-12-01", "2026-12-31"),
                byCategory(userId, "2027-01-01", "2027-01-31"),
                byCategory(userId, "2027-02-01", "2027-02-28"),
                byMonth(userId, "2026-11", "2027-02"),
                byDay(userId, "2026-12-01", "2027-02-28"));
    }

    private void assertSummaries(Long userId, Summaries expected) throws Exception {
        // Field by field, so that a failure names the endpoint
        assertThat(summariesOf(userId)).usingRecursiveComparison().isEqualTo(expected);
    }

    private Summaries assertChanged(Long userId, Summaries previous) throws Exception {
        Summaries current = summariesOf(userId);
        assertThat(current.byMonth()).isNotEqualTo(previous.byMonth());
        assertThat(current.byDay()).isNotEqualTo(previous.byDay());
        return current;
    }

    private static String json(String... items) {
        return "[" + String.join(",", items) + "]";
    }

    private static String category(Long id, String name, String type, String total) {
        return "{\"categoryId\":%d,\"categoryName\":\"%s\",\"type\":\"%s\",\"total\":%s}"
                .formatted(id, name, type, total);
    }

    private static String month(String month, String income, String expense, String net) {
        return "{\"month\":\"%s\",\"income\":%s,\"expense\":%s,\"net\":%s}".formatted(month, income, expense, net);
    }

    private static String day(String date, String income, String expense, String balance) {
        return "{\"date\":\"%s\",\"income\":%s,\"expense\":%s,\"balance\":%s}"
                .formatted(date, income, expense, balance);
    }

    /** One item per day, both ends included, all with zeros and the same balance. */
    private static String emptyDays(String from, String to, String balance) {
        return LocalDate.parse(from).datesUntil(LocalDate.parse(to).plusDays(1))
                .map(date -> day(date.toString(), "0.00", "0.00", balance))
                .collect(Collectors.joining(","));
    }

    // ---------- reading numbers ----------

    private static List<Map<String, Object>> items(String json) {
        return JsonPath.read(json, "$");
    }

    /** JsonPath reads decimals as double: the conversion goes through the text, and no double is ever added. */
    private static BigDecimal decimal(Map<String, Object> item, String field) {
        return new BigDecimal(item.get(field).toString());
    }

    private static BigDecimal sum(List<Map<String, Object>> items, String field) {
        return items.stream().map(item -> decimal(item, field)).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static List<Map<String, Object>> ofType(List<Map<String, Object>> categories, String type) {
        return categories.stream().filter(item -> type.equals(item.get("type"))).toList();
    }

    // ---------- requests ----------

    private String byCategory(Long userId, String startDate, String endDate) throws Exception {
        return body(userId, BY_CATEGORY + "?startDate=" + startDate + "&endDate=" + endDate);
    }

    private String byMonth(Long userId, String startMonth, String endMonth) throws Exception {
        return body(userId, BY_MONTH + "?startMonth=" + startMonth + "&endMonth=" + endMonth);
    }

    private String byDay(Long userId, String startDate, String endDate) throws Exception {
        return body(userId, BY_DAY + "?startDate=" + startDate + "&endDate=" + endDate);
    }

    /** Raw body of a GET that must answer 200 with JSON. */
    private String body(Long userId, String url) throws Exception {
        return mockMvc.perform(get(url).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn().getResponse().getContentAsString();
    }

    private Long insertUser(String name) {
        return insertUser(name, uniqueEmail());
    }

    private Long insertUser(String name, String email) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (name, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Long.class, name, email, "hashed-password");
        createdUserIds.add(id);
        return id;
    }

    private static String uniqueEmail() {
        // email is UNIQUE and the test runs on the dev database: a UUID avoids collisions.
        // The prefix identifies the users of this class
        return "summary-api-" + UUID.randomUUID() + "@test.moneypolio.local";
    }

    private Long createCategory(Long userId, String name, String type) throws Exception {
        MvcResult result = mockMvc.perform(post(CATEGORIES)
                        .header(ApiHeaders.USER_ID, userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s", "type": "%s"}
                                """.formatted(name, type)))
                .andExpect(status().isCreated())
                .andReturn();
        return idOf(result);
    }

    private Long createTransaction(Long userId, String amount, String type, String date, Long categoryId)
            throws Exception {
        ResultActions result = mockMvc.perform(post(TRANSACTIONS)
                .header(ApiHeaders.USER_ID, userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(transactionJson(amount, type, date, categoryId)));
        return idOf(result.andExpect(status().isCreated()).andReturn());
    }

    private void updateTransaction(Long userId, Long transactionId, String amount, String type, String date,
                                   Long categoryId) throws Exception {
        mockMvc.perform(put(TRANSACTIONS + "/{id}", transactionId)
                        .header(ApiHeaders.USER_ID, userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transactionJson(amount, type, date, categoryId)))
                .andExpect(status().isOk());
    }

    private void deleteTransaction(Long userId, Long transactionId) throws Exception {
        mockMvc.perform(delete(TRANSACTIONS + "/{id}", transactionId).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isNoContent());
    }

    private static String transactionJson(String amount, String type, String date, Long categoryId) {
        return """
                {"description": "%s", "amount": %s, "type": "%s", "date": "%s", "categoryId": %d}
                """.formatted(DESCRIPTION, amount, type, date, categoryId);
    }

    private static Long idOf(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }
}
