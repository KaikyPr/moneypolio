package com.kaikypr.moneypolio.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end test of the transaction and balance APIs: full Spring context, real PostgreSQL,
 * real HTTP stack via MockMvc.
 *
 * On purpose this class is NOT @Transactional: each request runs in its own service transaction,
 * exactly like in production (open-in-view is false). Transaction.category is LAZY, so after the
 * service returns, the category is an uninitialized proxy; TransactionResponse.from may only call
 * getId() on it. If it touched any other field, these tests would fail with LazyInitializationException.
 *
 * Since nothing is rolled back, every row created here is deleted in @AfterEach, children first.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TransactionApiIntegrationTest {

    private static final String TRANSACTIONS = "/api/transactions";
    private static final String CATEGORIES = "/api/categories";
    private static final String BALANCE = "/api/balance";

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

    // ---------- full lifecycle ----------

    @Test
    void fullTransactionLifecycle() throws Exception {
        Long userId = insertUser("User A");
        Long food = createCategory(userId, "Food", "EXPENSE");
        Long salary = createCategory(userId, "Salary", "INCOME");

        // POST
        MvcResult created = postTransaction(userId, body("Lunch", "25.50", "EXPENSE", "2026-01-10", food))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.description").value("Lunch"))
                .andExpect(jsonPath("$.type").value("EXPENSE"))
                .andExpect(jsonPath("$.date").value("2026-01-10"))
                .andExpect(jsonPath("$.categoryId").value(food))
                .andExpect(content().string(containsString("\"amount\":25.50")))
                .andReturn();
        Long lunch = idOf(created);
        assertThat(created.getResponse().getHeader("Location")).endsWith("/api/transactions/" + lunch);

        // The row really is in the database, owned by the user of the header
        Map<String, Object> row = transactionRow(lunch);
        assertThat(row).containsEntry("description", "Lunch").containsEntry("type", "EXPENSE");
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("25.50");
        assertThat(((Number) row.get("category_id")).longValue()).isEqualTo(food);
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(userId);

        Long dinner = createTransaction(userId, "Dinner", "40.00", "EXPENSE", "2026-01-15", food);
        Long snack = createTransaction(userId, "Snack", "5.00", "EXPENSE", "2026-01-10", food);

        // GET list: date desc, then id desc (snack and lunch share the date; snack has the higher id)
        mockMvc.perform(get(TRANSACTIONS).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[*].id", contains(dinner.intValue(), snack.intValue(), lunch.intValue())))
                // LAZY proof for the list: every categoryId comes from an uninitialized proxy
                .andExpect(jsonPath("$[*].categoryId", contains(food.intValue(), food.intValue(), food.intValue())));

        // GET by id (LAZY proof: no @Transactional here, and the categoryId is right)
        mockMvc.perform(get(TRANSACTIONS + "/{id}", lunch).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(lunch))
                .andExpect(jsonPath("$.description").value("Lunch"))
                .andExpect(jsonPath("$.categoryId").value(food))
                .andExpect(content().string(containsString("\"amount\":25.50")));

        // PUT: every field changes, including the switch to an INCOME category with type INCOME
        putTransaction(userId, lunch, body("Bonus", "500", "INCOME", "2026-01-20", salary))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(lunch))
                .andExpect(jsonPath("$.description").value("Bonus"))
                .andExpect(jsonPath("$.type").value("INCOME"))
                .andExpect(jsonPath("$.date").value("2026-01-20"))
                .andExpect(jsonPath("$.categoryId").value(salary))
                .andExpect(content().string(containsString("\"amount\":500.00")));

        Map<String, Object> updated = transactionRow(lunch);
        assertThat(updated).containsEntry("description", "Bonus").containsEntry("type", "INCOME");
        assertThat((BigDecimal) updated.get("amount")).isEqualByComparingTo("500.00");
        assertThat(((Date) updated.get("date")).toLocalDate()).isEqualTo(LocalDate.of(2026, 1, 20));
        assertThat(((Number) updated.get("category_id")).longValue()).isEqualTo(salary);
        assertThat(((Number) updated.get("user_id")).longValue()).isEqualTo(userId);

        // The new date moves it to the top of the list
        mockMvc.perform(get(TRANSACTIONS).header(ApiHeaders.USER_ID, userId))
                .andExpect(jsonPath("$[*].id", contains(lunch.intValue(), dinner.intValue(), snack.intValue())))
                .andExpect(jsonPath("$[0].categoryId").value(salary));

        // DELETE
        mockMvc.perform(delete(TRANSACTIONS + "/{id}", lunch).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        assertThat(countTransaction(lunch)).isZero();

        mockMvc.perform(get(TRANSACTIONS + "/{id}", lunch).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Transaction " + lunch + " not found"));

        // The other transactions were not touched
        mockMvc.perform(get(TRANSACTIONS).header(ApiHeaders.USER_ID, userId))
                .andExpect(jsonPath("$[*].id", contains(dinner.intValue(), snack.intValue())));
    }

    // ---------- balance ----------

    @Test
    void balanceOfAUserWithoutTransactionsIsZeroWithTwoDecimals() throws Exception {
        Long userId = insertUser("User A");

        mockMvc.perform(get(BALANCE).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("{\"balance\":0.00}"));
    }

    @Test
    void balanceIsIncomeMinusExpenseAndIgnoresOtherUsers() throws Exception {
        Long userA = insertUser("User A");
        Long userB = insertUser("User B");
        Long salaryA = createCategory(userA, "Salary", "INCOME");
        Long foodA = createCategory(userA, "Food", "EXPENSE");
        Long salaryB = createCategory(userB, "Salary", "INCOME");
        Long foodB = createCategory(userB, "Food", "EXPENSE");

        // Values that a double could not add exactly: 1000.00 + 250.50 - 300.25 - 0.10 = 950.15
        createTransaction(userA, "Salary", "1000.00", "INCOME", "2026-01-05", salaryA);
        createTransaction(userA, "Freelance", "250.50", "INCOME", "2026-01-06", salaryA);
        createTransaction(userA, "Market", "300.25", "EXPENSE", "2026-01-07", foodA);
        createTransaction(userA, "Candy", "0.10", "EXPENSE", "2026-01-08", foodA);

        mockMvc.perform(get(BALANCE).header(ApiHeaders.USER_ID, userA))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"balance\":950.15}"));

        // B's transactions do not change A's balance
        createTransaction(userB, "Salary", "5000.00", "INCOME", "2026-01-05", salaryB);
        createTransaction(userB, "Rent", "7000.00", "EXPENSE", "2026-01-06", foodB);

        mockMvc.perform(get(BALANCE).header(ApiHeaders.USER_ID, userA))
                .andExpect(content().string("{\"balance\":950.15}"));
        mockMvc.perform(get(BALANCE).header(ApiHeaders.USER_ID, userB))
                .andExpect(content().string("{\"balance\":-2000.00}"));
    }

    // ---------- isolation ----------

    @Test
    void anotherUserGets404AndCannotChangeOrDeleteTheTransaction() throws Exception {
        Long userA = insertUser("User A");
        Long userB = insertUser("User B");
        Long foodA = createCategory(userA, "Food", "EXPENSE");
        Long foodB = createCategory(userB, "Food", "EXPENSE");
        Long lunchA = createTransaction(userA, "Lunch", "25.50", "EXPENSE", "2026-01-10", foodA);

        // B cannot read it
        mockMvc.perform(get(TRANSACTIONS + "/{id}", lunchA).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Transaction " + lunchA + " not found"));

        // B cannot update it, not even pointing to B's own category
        putTransaction(userB, lunchA, body("Hacked", "1.00", "EXPENSE", "2026-01-01", foodB))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        // B cannot delete it
        mockMvc.perform(delete(TRANSACTIONS + "/{id}", lunchA).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        // B cannot create a transaction in A's category
        postTransaction(userB, body("Sneaky", "10.00", "EXPENSE", "2026-01-11", foodA))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Category " + foodA + " not found"))
                .andExpect(header().doesNotExist("Location"));

        // B's list does not show it, and B has nothing recorded
        mockMvc.perform(get(TRANSACTIONS).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        assertThat(countTransactionsOfUser(userB)).isZero();

        // A's data is intact: the same single transaction, with the original values
        assertThat(countTransactionsOfUser(userA)).isEqualTo(1);
        Map<String, Object> row = transactionRow(lunchA);
        assertThat(row).containsEntry("description", "Lunch").containsEntry("type", "EXPENSE");
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("25.50");
        assertThat(((Number) row.get("category_id")).longValue()).isEqualTo(foodA);
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(userA);

        mockMvc.perform(get(TRANSACTIONS + "/{id}", lunchA).header(ApiHeaders.USER_ID, userA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Lunch"));
    }

    @Test
    void anotherUsersTransactionAndAMissingIdLookTheSame() throws Exception {
        Long userA = insertUser("User A");
        Long userB = insertUser("User B");
        Long foodA = createCategory(userA, "Food", "EXPENSE");
        Long lunchA = createTransaction(userA, "Lunch", "25.50", "EXPENSE", "2026-01-10", foodA);
        // IDENTITY values only grow, so this id is not assigned while the test runs
        Long missingId = lunchA + 1_000_000L;

        String otherUsers = mockMvc.perform(get(TRANSACTIONS + "/{id}", lunchA).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String missing = mockMvc.perform(get(TRANSACTIONS + "/{id}", missingId).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(otherUsers.replace(String.valueOf(lunchA), "{id}"))
                .isEqualTo(missing.replace(String.valueOf(missingId), "{id}"));
    }

    // ---------- 422 and 409 against the real database ----------

    @Test
    void incomeInAnExpenseCategoryReturns422AndRecordsNothing() throws Exception {
        Long userId = insertUser("User A");
        Long food = createCategory(userId, "Food", "EXPENSE");

        postTransaction(userId, body("Salary", "1000.00", "INCOME", "2026-01-05", food))
                .andExpect(status().is(422))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail")
                        .value("Transaction type INCOME does not match type EXPENSE of category " + food))
                .andExpect(header().doesNotExist("Location"));

        assertThat(countTransactionsOfUser(userId)).isZero();
    }

    @Test
    void updateWithAMismatchedTypeReturns422AndChangesNothing() throws Exception {
        Long userId = insertUser("User A");
        Long food = createCategory(userId, "Food", "EXPENSE");
        Long lunch = createTransaction(userId, "Lunch", "25.50", "EXPENSE", "2026-01-10", food);

        putTransaction(userId, lunch, body("Lunch", "99.99", "INCOME", "2026-01-10", food))
                .andExpect(status().is(422))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        Map<String, Object> row = transactionRow(lunch);
        assertThat(row).containsEntry("type", "EXPENSE");
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("25.50");
    }

    @Test
    void deletingACategoryWithTransactionsReturns409AndKeepsBoth() throws Exception {
        Long userId = insertUser("User A");
        Long food = createCategory(userId, "Food", "EXPENSE");
        Long lunch = createTransaction(userId, "Lunch", "25.50", "EXPENSE", "2026-01-10", food);

        mockMvc.perform(delete(CATEGORIES + "/{id}", food).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Category " + food + " has transactions and cannot be deleted"));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM categories WHERE id = ?", Long.class, food))
                .isEqualTo(1L);
        assertThat(countTransaction(lunch)).isEqualTo(1L);
    }

    // ---------- response shape ----------

    @Test
    void responsesContainNeitherCreatedAtNorCategoryNameNorUserData() throws Exception {
        String email = uniqueEmail();
        Long userId = insertUser("User A", email);
        Long food = createCategory(userId, "Food", "EXPENSE");

        MvcResult created = postTransaction(userId, body("Lunch", "25.50", "EXPENSE", "2026-01-10", food))
                .andExpect(status().isCreated())
                .andReturn();
        Long lunch = idOf(created);
        assertResponseShape(created.getResponse().getContentAsString(), email);

        assertResponseShape(mockMvc.perform(get(TRANSACTIONS + "/{id}", lunch).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), email);

        String list = mockMvc.perform(get(TRANSACTIONS).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].createdAt").doesNotExist())
                .andExpect(jsonPath("$[0].categoryName").doesNotExist())
                .andExpect(jsonPath("$[0].user").doesNotExist())
                .andExpect(jsonPath("$[0].userId").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertThat(list).doesNotContain(email, "\"Food\"", "hashed-password");
    }

    @Test
    void createForAMissingUserReturns404AndRecordsNothing() throws Exception {
        Long existing = insertUser("User A");
        Long food = createCategory(existing, "Food", "EXPENSE");
        Long missingUser = existing + 1_000_000L;

        postTransaction(missingUser, body("Lunch", "25.50", "EXPENSE", "2026-01-10", food))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("User " + missingUser + " not found"));

        assertThat(countTransactionsOfUser(missingUser)).isZero();
        assertThat(countTransactionsOfUser(existing)).isZero();
    }

    // ---------- helpers ----------

    private void assertResponseShape(String json, String email) {
        Map<String, Object> fields = JsonPath.read(json, "$");
        assertThat(fields).containsOnlyKeys("id", "description", "amount", "type", "date", "categoryId");
        assertThat(json).doesNotContain(email, "\"Food\"", "hashed-password", "passwordHash");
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
        // email is UNIQUE and the test runs on the dev database: a UUID avoids collisions
        return "user-" + UUID.randomUUID() + "@test.moneypolio.local";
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

    private Long createTransaction(Long userId, String description, String amount, String type, String date,
                                   Long categoryId) throws Exception {
        MvcResult result = postTransaction(userId, body(description, amount, type, date, categoryId))
                .andExpect(status().isCreated())
                .andReturn();
        return idOf(result);
    }

    private ResultActions postTransaction(Long userId, String json) throws Exception {
        return mockMvc.perform(post(TRANSACTIONS)
                .header(ApiHeaders.USER_ID, userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions putTransaction(Long userId, Long transactionId, String json) throws Exception {
        return mockMvc.perform(put(TRANSACTIONS + "/{id}", transactionId)
                .header(ApiHeaders.USER_ID, userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static String body(String description, String amount, String type, String date, Long categoryId) {
        return """
                {"description": "%s", "amount": %s, "type": "%s", "date": "%s", "categoryId": %d}
                """.formatted(description, amount, type, date, categoryId);
    }

    private static Long idOf(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private Map<String, Object> transactionRow(Long transactionId) {
        return jdbcTemplate.queryForMap(
                "SELECT description, amount, type, date, category_id, user_id FROM transactions WHERE id = ?",
                transactionId);
    }

    private long countTransaction(Long transactionId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM transactions WHERE id = ?", Long.class, transactionId);
    }

    private long countTransactionsOfUser(Long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM transactions WHERE user_id = ?", Long.class, userId);
    }
}
