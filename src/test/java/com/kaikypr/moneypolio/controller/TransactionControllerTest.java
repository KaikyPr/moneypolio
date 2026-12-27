package com.kaikypr.moneypolio.controller;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.ResourceNotFoundException;
import com.kaikypr.moneypolio.exception.TransactionTypeMismatchException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.service.TransactionCommand;
import com.kaikypr.moneypolio.service.TransactionFilter;
import com.kaikypr.moneypolio.service.TransactionService;
import com.kaikypr.moneypolio.service.TransactionSort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web slice test for TransactionController: no database, no JPA.
 *
 * @WebMvcTest loads only the MVC layer (the controller and the GlobalExceptionHandler).
 * The TransactionService is a Mockito mock: each test decides what it returns or throws, and
 * checks the HTTP contract: status, Content-Type and body.
 * JSON bodies are plain strings, so the test also proves the exact JSON format the API accepts.
 */
@WebMvcTest(TransactionController.class)
class TransactionControllerTest {

    private static final String BASE_URL = "/api/transactions";
    private static final String USER_ID = "1";
    private static final Long TRANSACTION_ID = 30L;
    private static final Long CATEGORY_ID = 20L;

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);

    private static final String VALID_JSON = """
            {"description": "Lunch", "amount": 25.50, "type": "EXPENSE",
             "date": "2026-12-01", "categoryId": 20}
            """;

    private static final TransactionCommand VALID_COMMAND = new TransactionCommand(
            "Lunch", new BigDecimal("25.50"), TransactionType.EXPENSE, LocalDate.of(2026, 12, 1), CATEGORY_ID);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TransactionService transactionService;

    // ---------- POST ----------

    @Test
    void createReturns201WithLocationAndBody() throws Exception {
        when(transactionService.create(1L, VALID_COMMAND)).thenReturn(transaction(TRANSACTION_ID, VALID_COMMAND));

        postJson(VALID_JSON)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/transactions/" + TRANSACTION_ID)))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(TRANSACTION_ID))
                .andExpect(jsonPath("$.description").value("Lunch"))
                .andExpect(jsonPath("$.type").value("EXPENSE"))
                .andExpect(jsonPath("$.date").value("2026-12-01"))
                .andExpect(jsonPath("$.categoryId").value(CATEGORY_ID))
                // The raw body proves the amount keeps 2 decimals (jsonPath would read 25.5 as a double)
                .andExpect(content().string(containsString("\"amount\":25.50")))
                .andExpect(jsonPath("$.createdAt").doesNotExist())
                .andExpect(jsonPath("$.categoryName").doesNotExist())
                .andExpect(jsonPath("$.category").doesNotExist())
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.userId").doesNotExist());

        verify(transactionService).create(1L, VALID_COMMAND);
    }

    @Test
    void createAnswersAnAmountWithOneDecimalWithTwoDecimals() throws Exception {
        TransactionCommand command = new TransactionCommand(
                "Lunch", new BigDecimal("10.5"), TransactionType.EXPENSE, LocalDate.of(2026, 12, 1), CATEGORY_ID);
        // The mock echoes the scale the client sent, like the real entity does right after the INSERT
        when(transactionService.create(1L, command)).thenReturn(transaction(TRANSACTION_ID, command));

        postJson("""
                {"description": "Lunch", "amount": 10.5, "type": "EXPENSE",
                 "date": "2026-12-01", "categoryId": 20}
                """)
                .andExpect(status().isCreated())
                .andExpect(content().string(containsString("\"amount\":10.50")));
    }

    @Test
    void createAccepts255CharactersInDescription() throws Exception {
        String description255 = "a".repeat(255);
        TransactionCommand command = new TransactionCommand(description255, new BigDecimal("25.50"),
                TransactionType.EXPENSE, LocalDate.of(2026, 12, 1), CATEGORY_ID);
        when(transactionService.create(1L, command)).thenReturn(transaction(TRANSACTION_ID, command));

        postJson(json(description255, "25.50", "\"EXPENSE\"", "\"2026-12-01\"", "20"))
                .andExpect(status().isCreated());
    }

    @Test
    void createReturns400WhenDescriptionIsEmpty() throws Exception {
        expectSingleFieldError(postJson(json("", "25.50", "\"EXPENSE\"", "\"2026-12-01\"", "20")), "description");
    }

    @Test
    void createReturns400WhenDescriptionIsBlank() throws Exception {
        expectSingleFieldError(postJson(json("   ", "25.50", "\"EXPENSE\"", "\"2026-12-01\"", "20")), "description");
    }

    @Test
    void createReturns400WhenDescriptionHas256Characters() throws Exception {
        expectSingleFieldError(
                postJson(json("a".repeat(256), "25.50", "\"EXPENSE\"", "\"2026-12-01\"", "20")), "description");
    }

    @Test
    void createReturns400WhenAmountIsZero() throws Exception {
        expectSingleFieldError(postJson(json("Lunch", "0", "\"EXPENSE\"", "\"2026-12-01\"", "20")), "amount");
    }

    @Test
    void createReturns400WhenAmountIsNegative() throws Exception {
        expectSingleFieldError(postJson(json("Lunch", "-10.00", "\"EXPENSE\"", "\"2026-12-01\"", "20")), "amount");
    }

    @Test
    void createReturns400WhenAmountHasThreeDecimals() throws Exception {
        expectSingleFieldError(postJson(json("Lunch", "10.005", "\"EXPENSE\"", "\"2026-12-01\"", "20")), "amount");
    }

    @Test
    void createReturns400WhenAmountHasMoreThanTenIntegerDigits() throws Exception {
        // NUMERIC(12,2) holds at most 10 integer digits
        expectSingleFieldError(
                postJson(json("Lunch", "12345678901.00", "\"EXPENSE\"", "\"2026-12-01\"", "20")), "amount");
    }

    @Test
    void createReturns400WhenAmountIsMissing() throws Exception {
        expectSingleFieldError(postJson("""
                {"description": "Lunch", "type": "EXPENSE", "date": "2026-12-01", "categoryId": 20}
                """), "amount");
    }

    @Test
    void createReturns400WhenTypeIsMissing() throws Exception {
        expectSingleFieldError(postJson("""
                {"description": "Lunch", "amount": 25.50, "date": "2026-12-01", "categoryId": 20}
                """), "type");
    }

    @Test
    void createReturns400WhenDateIsMissing() throws Exception {
        expectSingleFieldError(postJson("""
                {"description": "Lunch", "amount": 25.50, "type": "EXPENSE", "categoryId": 20}
                """), "date");
    }

    @Test
    void createReturns400WhenCategoryIdIsMissing() throws Exception {
        expectSingleFieldError(postJson("""
                {"description": "Lunch", "amount": 25.50, "type": "EXPENSE", "date": "2026-12-01"}
                """), "categoryId");
    }

    @Test
    void createReturns400ListingEveryInvalidFieldInAFixedOrder() throws Exception {
        // The handler sorts errors by field name, so the order is deterministic
        expectValidationProblem(postJson("{}"))
                .andExpect(jsonPath("$.errors", hasSize(5)))
                .andExpect(jsonPath("$.errors[0].field").value("amount"))
                .andExpect(jsonPath("$.errors[1].field").value("categoryId"))
                .andExpect(jsonPath("$.errors[2].field").value("date"))
                .andExpect(jsonPath("$.errors[3].field").value("description"))
                .andExpect(jsonPath("$.errors[4].field").value("type"));

        verifyNoInteractions(transactionService);
    }

    @Test
    void createReturns400WithoutTheUserIdHeader() throws Exception {
        expectProblem(mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_JSON)),
                400);

        verifyNoInteractions(transactionService);
    }

    @Test
    void createReturns400ForAnInvalidDate() throws Exception {
        expectProblem(postJson(json("Lunch", "25.50", "\"EXPENSE\"", "\"2026-02-30\"", "20")), 400);

        verifyNoInteractions(transactionService);
    }

    @Test
    void createReturns400ForADateInAnotherFormat() throws Exception {
        expectProblem(postJson(json("Lunch", "25.50", "\"EXPENSE\"", "\"01/12/2026\"", "20")), 400);

        verifyNoInteractions(transactionService);
    }

    @Test
    void createReturns400ForAnUnknownType() throws Exception {
        expectProblem(postJson(json("Lunch", "25.50", "\"OTHER\"", "\"2026-12-01\"", "20")), 400);

        verifyNoInteractions(transactionService);
    }

    @Test
    void createReturns400ForMalformedJson() throws Exception {
        expectProblem(postJson("{\"description\": \"Lunch\", "), 400);

        verifyNoInteractions(transactionService);
    }

    @Test
    void createReturns404WhenTheCategoryIsNotFound() throws Exception {
        when(transactionService.create(1L, VALID_COMMAND))
                .thenThrow(new ResourceNotFoundException("Category", CATEGORY_ID));

        expectProblem(postJson(VALID_JSON), 404)
                .andExpect(jsonPath("$.detail").value("Category 20 not found"))
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void createReturns404WhenTheUserDoesNotExist() throws Exception {
        when(transactionService.create(1L, VALID_COMMAND)).thenThrow(new UserNotFoundException(1L));

        expectProblem(postJson(VALID_JSON), 404)
                .andExpect(jsonPath("$.detail").value("User 1 not found"));
    }

    @Test
    void createReturns422WhenTheTypeDoesNotMatchTheCategory() throws Exception {
        when(transactionService.create(1L, VALID_COMMAND)).thenThrow(new TransactionTypeMismatchException(
                TransactionType.EXPENSE, CATEGORY_ID, TransactionType.INCOME));

        expectProblem(postJson(VALID_JSON), 422)
                .andExpect(jsonPath("$.detail")
                        .value("Transaction type EXPENSE does not match type INCOME of category 20"));
    }

    // ---------- GET list ----------

    @Test
    void listReturns200WithTheTransactionsInTheServiceOrder() throws Exception {
        when(transactionService.list(1L, TransactionFilter.unfiltered())).thenReturn(List.of(
                transaction(2L, new TransactionCommand("Salary", new BigDecimal("1000.00"),
                        TransactionType.INCOME, LocalDate.of(2026, 12, 5), 21L)),
                transaction(1L, VALID_COMMAND)));

        mockMvc.perform(get(BASE_URL).header(ApiHeaders.USER_ID, USER_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(2))
                .andExpect(jsonPath("$[0].description").value("Salary"))
                .andExpect(jsonPath("$[0].type").value("INCOME"))
                .andExpect(jsonPath("$[0].date").value("2026-12-05"))
                .andExpect(jsonPath("$[0].categoryId").value(21))
                .andExpect(jsonPath("$[1].id").value(1))
                .andExpect(jsonPath("$[1].categoryId").value(CATEGORY_ID))
                .andExpect(content().string(containsString("\"amount\":1000.00")))
                .andExpect(jsonPath("$[0].createdAt").doesNotExist())
                .andExpect(jsonPath("$[0].categoryName").doesNotExist())
                .andExpect(jsonPath("$[0].user").doesNotExist());
    }

    @Test
    void listReturns200WithAnEmptyArray() throws Exception {
        when(transactionService.list(1L, TransactionFilter.unfiltered())).thenReturn(List.of());

        mockMvc.perform(get(BASE_URL).header(ApiHeaders.USER_ID, USER_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void listReturns400WithoutTheUserIdHeader() throws Exception {
        expectProblem(mockMvc.perform(get(BASE_URL)), 400);

        verifyNoInteractions(transactionService);
    }

    @Test
    void listReturns400ForAnUnknownTypeWithoutExposingJavaClassNames() throws Exception {
        expectSingleFieldError(getList("type=OTHER"), "type")
                .andExpect(jsonPath("$.errors[0].message").value("invalid value"))
                .andExpect(content().string(not(containsString("com.kaikypr"))))
                .andExpect(content().string(not(containsString("java."))));
    }

    @ParameterizedTest
    @MethodSource("validQueriesAndFilters")
    void listPassesTheConvertedParametersToTheService(String query, TransactionFilter expected) throws Exception {
        when(transactionService.list(1L, expected)).thenReturn(List.of(transaction(TRANSACTION_ID, VALID_COMMAND)));

        getList(query)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(TRANSACTION_ID));

        verify(transactionService).list(1L, expected);
    }

    private static Stream<Arguments> validQueriesAndFilters() {
        return Stream.of(
                // Every parameter
                Arguments.of("startDate=2026-12-01&endDate=2026-12-31&categoryId=20&type=EXPENSE&sort=AMOUNT&limit=5",
                        new TransactionFilter(DEC_1, DEC_31, 20L, TransactionType.EXPENSE, TransactionSort.AMOUNT, 5)),
                // Each parameter alone (a single date is an open interval)
                Arguments.of("startDate=2026-12-01", new TransactionFilter(DEC_1, null, null, null, null, null)),
                Arguments.of("endDate=2026-12-31", new TransactionFilter(null, DEC_31, null, null, null, null)),
                Arguments.of("categoryId=20", new TransactionFilter(null, null, 20L, null, null, null)),
                Arguments.of("type=INCOME", new TransactionFilter(null, null, null, TransactionType.INCOME, null, null)),
                Arguments.of("sort=DATE", new TransactionFilter(null, null, null, null, TransactionSort.DATE, null)),
                // Limit boundaries
                Arguments.of("limit=1", new TransactionFilter(null, null, null, null, null, 1)),
                Arguments.of("limit=100", new TransactionFilter(null, null, null, null, null, 100)),
                // Same start and end date
                Arguments.of("startDate=2026-12-01&endDate=2026-12-01",
                        new TransactionFilter(DEC_1, DEC_1, null, null, null, null)),
                // Empty values count as absent, and unknown parameters (lowercase "i") are ignored
                Arguments.of("type=&limit=&startDate=", TransactionFilter.unfiltered()),
                Arguments.of("categoryid=5", TransactionFilter.unfiltered()));
    }

    @ParameterizedTest
    @CsvSource({
            "startDate=2026-02-30, startDate",
            "startDate=01/12/2026, startDate",
            "startDate=12/01/26, startDate",
            "endDate=2026-13-01, endDate",
            "endDate=12/01/26, endDate",
            "categoryId=abc, categoryId",
            "type=expense, type",
            "sort=VALUE, sort",
            "sort=amount, sort",
            "limit=abc, limit",
            "limit=99999999999, limit"
    })
    void listReturns400WhenAParameterCannotBeConverted(String query, String field) throws Exception {
        expectSingleFieldError(getList(query), field)
                .andExpect(jsonPath("$.errors[0].message").value("invalid value"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 101})
    void listReturns400WhenTheLimitIsOutOfRange(int limit) throws Exception {
        // Not the fixed conversion text: this message comes from Bean Validation
        expectSingleFieldError(getList("limit=" + limit), "limit")
                .andExpect(jsonPath("$.errors[0].message").value(not("invalid value")));
    }

    @Test
    void listReturns400WhenThePeriodIsInverted() throws Exception {
        expectSingleFieldError(getList("startDate=2026-12-31&endDate=2026-12-01"), "periodValid")
                .andExpect(jsonPath("$.errors[0].message").value("startDate must not be after endDate"));
    }

    @Test
    void listReportsEveryConversionErrorSortedByField() throws Exception {
        expectValidationProblem(getList("type=OTHER&limit=abc"))
                .andExpect(jsonPath("$.errors[*].field", contains("limit", "type")))
                .andExpect(jsonPath("$.errors[*].message", contains("invalid value", "invalid value")));

        verifyNoInteractions(transactionService);
    }

    @Test
    void listWithFiltersReturns400WithoutTheUserIdHeader() throws Exception {
        expectProblem(mockMvc.perform(get(BASE_URL + "?type=EXPENSE")), 400);

        verifyNoInteractions(transactionService);
    }

    // ---------- GET by id ----------

    @Test
    void getReturns200WithTheTransaction() throws Exception {
        when(transactionService.get(1L, TRANSACTION_ID)).thenReturn(transaction(TRANSACTION_ID, VALID_COMMAND));

        mockMvc.perform(get(BASE_URL + "/{id}", TRANSACTION_ID).header(ApiHeaders.USER_ID, USER_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(TRANSACTION_ID))
                .andExpect(jsonPath("$.description").value("Lunch"))
                .andExpect(jsonPath("$.type").value("EXPENSE"))
                .andExpect(jsonPath("$.date").value("2026-12-01"))
                .andExpect(jsonPath("$.categoryId").value(CATEGORY_ID))
                .andExpect(content().string(containsString("\"amount\":25.50")));
    }

    @Test
    void getReturns404WhenTheServiceThrowsNotFound() throws Exception {
        when(transactionService.get(1L, TRANSACTION_ID))
                .thenThrow(new ResourceNotFoundException("Transaction", TRANSACTION_ID));

        expectProblem(mockMvc.perform(get(BASE_URL + "/{id}", TRANSACTION_ID).header(ApiHeaders.USER_ID, USER_ID)),
                404)
                .andExpect(jsonPath("$.detail").value("Transaction 30 not found"));
    }

    @Test
    void getReturns400WhenTheIdIsNotNumeric() throws Exception {
        expectProblem(mockMvc.perform(get(BASE_URL + "/abc").header(ApiHeaders.USER_ID, USER_ID)), 400);

        verifyNoInteractions(transactionService);
    }

    // ---------- PUT ----------

    @Test
    void updateReturns200WithTheNewValues() throws Exception {
        TransactionCommand command = new TransactionCommand("Bonus", new BigDecimal("500.00"),
                TransactionType.INCOME, LocalDate.of(2026, 12, 10), 21L);
        when(transactionService.update(1L, TRANSACTION_ID, command)).thenReturn(transaction(TRANSACTION_ID, command));

        putJson(json("Bonus", "500.00", "\"INCOME\"", "\"2026-12-10\"", "21"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(TRANSACTION_ID))
                .andExpect(jsonPath("$.description").value("Bonus"))
                .andExpect(jsonPath("$.type").value("INCOME"))
                .andExpect(jsonPath("$.date").value("2026-12-10"))
                .andExpect(jsonPath("$.categoryId").value(21))
                .andExpect(content().string(containsString("\"amount\":500.00")))
                .andExpect(jsonPath("$.createdAt").doesNotExist());

        verify(transactionService).update(1L, TRANSACTION_ID, command);
    }

    @Test
    void updateReturns400WhenAmountIsNegative() throws Exception {
        expectSingleFieldError(putJson(json("Lunch", "-1", "\"EXPENSE\"", "\"2026-12-01\"", "20")), "amount");
    }

    @Test
    void updateReturns400WhenDescriptionIsEmpty() throws Exception {
        expectSingleFieldError(putJson(json("", "25.50", "\"EXPENSE\"", "\"2026-12-01\"", "20")), "description");
    }

    @Test
    void updateReturns400ListingEveryMissingField() throws Exception {
        // PUT replaces the whole resource: a partial body is rejected
        expectValidationProblem(putJson("""
                {"description": "Lunch"}
                """))
                .andExpect(jsonPath("$.errors", hasSize(4)))
                .andExpect(jsonPath("$.errors[*].field", contains("amount", "categoryId", "date", "type")));

        verifyNoInteractions(transactionService);
    }

    @Test
    void updateReturns404WhenTheServiceThrowsNotFound() throws Exception {
        when(transactionService.update(1L, TRANSACTION_ID, VALID_COMMAND))
                .thenThrow(new ResourceNotFoundException("Transaction", TRANSACTION_ID));

        expectProblem(putJson(VALID_JSON), 404)
                .andExpect(jsonPath("$.detail").value("Transaction 30 not found"));
    }

    @Test
    void updateReturns422WhenTheTypeDoesNotMatchTheCategory() throws Exception {
        when(transactionService.update(1L, TRANSACTION_ID, VALID_COMMAND))
                .thenThrow(new TransactionTypeMismatchException(
                        TransactionType.EXPENSE, CATEGORY_ID, TransactionType.INCOME));

        expectProblem(putJson(VALID_JSON), 422)
                .andExpect(jsonPath("$.detail")
                        .value("Transaction type EXPENSE does not match type INCOME of category 20"));
    }

    // ---------- DELETE ----------

    @Test
    void deleteReturns204WithoutBody() throws Exception {
        mockMvc.perform(delete(BASE_URL + "/{id}", TRANSACTION_ID).header(ApiHeaders.USER_ID, USER_ID))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(transactionService).delete(1L, TRANSACTION_ID);
    }

    @Test
    void deleteReturns404WhenTheServiceThrowsNotFound() throws Exception {
        doThrow(new ResourceNotFoundException("Transaction", TRANSACTION_ID))
                .when(transactionService).delete(1L, TRANSACTION_ID);

        expectProblem(mockMvc.perform(delete(BASE_URL + "/{id}", TRANSACTION_ID).header(ApiHeaders.USER_ID, USER_ID)),
                404)
                .andExpect(jsonPath("$.detail").value("Transaction 30 not found"));
    }

    // ---------- unexpected error ----------

    @Test
    void unexpectedErrorReturns500AndHidesTheOriginalMessage() throws Exception {
        when(transactionService.create(anyLong(), any()))
                .thenThrow(new IllegalStateException("SELECT * FROM transactions -- secret internals"));

        expectProblem(postJson(VALID_JSON), 500)
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"))
                .andExpect(content().string(not(containsString("secret internals"))));
    }

    // ---------- helpers ----------

    /** Accept-Language is fixed because the Bean Validation messages follow the client's language. */
    private ResultActions getList(String query) throws Exception {
        return mockMvc.perform(get(BASE_URL + "?" + query)
                .header(ApiHeaders.USER_ID, USER_ID)
                .header("Accept-Language", "en"));
    }

    private ResultActions postJson(String json) throws Exception {
        return mockMvc.perform(post(BASE_URL)
                .header(ApiHeaders.USER_ID, USER_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions putJson(String json) throws Exception {
        return mockMvc.perform(put(BASE_URL + "/{id}", TRANSACTION_ID)
                .header(ApiHeaders.USER_ID, USER_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    /** Builds a body with every field; type and date are passed already quoted, so they can be invalid JSON values. */
    private static String json(String description, String amount, String type, String date, String categoryId) {
        return """
                {"description": "%s", "amount": %s, "type": %s, "date": %s, "categoryId": %s}
                """.formatted(description, amount, type, date, categoryId);
    }

    private ResultActions expectSingleFieldError(ResultActions actions, String field) throws Exception {
        ResultActions result = expectValidationProblem(actions)
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
        verifyNoInteractions(transactionService);
        return result;
    }

    /** Every error must be a ProblemDetail (RFC 9457) with the given status. */
    private static ResultActions expectProblem(ResultActions actions, int status) throws Exception {
        return actions
                .andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.title").isNotEmpty());
    }

    private static ResultActions expectValidationProblem(ResultActions actions) throws Exception {
        return expectProblem(actions, 400)
                .andExpect(jsonPath("$.detail").value("Validation failed for one or more fields"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    /** Transaction and Category have no setter for id (the database generates it), so the test sets it by reflection. */
    private static Transaction transaction(Long id, TransactionCommand command) {
        User owner = new User("User A", "a@test.moneypolio.local", "hashed-password");
        Category category = new Category("Some category", command.type(), owner);
        ReflectionTestUtils.setField(category, "id", command.categoryId());
        Transaction transaction = new Transaction(command.description(), command.amount(), command.type(),
                command.date(), category, owner);
        ReflectionTestUtils.setField(transaction, "id", id);
        return transaction;
    }
}
