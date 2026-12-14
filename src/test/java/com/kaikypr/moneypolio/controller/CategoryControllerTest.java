package com.kaikypr.moneypolio.controller;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.CategoryInUseException;
import com.kaikypr.moneypolio.exception.DuplicateCategoryException;
import com.kaikypr.moneypolio.exception.ResourceNotFoundException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.service.CategoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web slice test for CategoryController: no database, no JPA.
 *
 * @WebMvcTest loads only the MVC layer (the controller and the @RestControllerAdvice GlobalExceptionHandler).
 * The CategoryService is a Mockito mock (@MockitoBean): each test decides what it returns or throws,
 * and checks the HTTP contract: status, Content-Type and body.
 * JSON bodies are plain strings, so the test also proves the exact JSON format the API accepts.
 */
@WebMvcTest(CategoryController.class)
class CategoryControllerTest {

    private static final String BASE_URL = "/api/categories";
    private static final String USER_ID = "1";
    private static final Long CATEGORY_ID = 20L;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CategoryService categoryService;

    // ---------- POST ----------

    @Test
    void createReturns201WithLocationAndBody() throws Exception {
        when(categoryService.create(1L, "Food", TransactionType.EXPENSE))
                .thenReturn(category(CATEGORY_ID, "Food", TransactionType.EXPENSE));

        mockMvc.perform(post(BASE_URL)
                        .header(ApiHeaders.USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Food", "type": "EXPENSE"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/categories/" + CATEGORY_ID)))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(CATEGORY_ID))
                .andExpect(jsonPath("$.name").value("Food"))
                .andExpect(jsonPath("$.type").value("EXPENSE"))
                // The response DTO exposes only id, name and type: no createdAt, no user data
                .andExpect(jsonPath("$.createdAt").doesNotExist())
                .andExpect(jsonPath("$.user").doesNotExist());

        verify(categoryService).create(1L, "Food", TransactionType.EXPENSE);
    }

    @Test
    void createReturns400WithErrorsWhenNameIsEmpty() throws Exception {
        expectValidationProblem(postJson("""
                {"name": "", "type": "EXPENSE"}
                """))
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());

        verifyNoInteractions(categoryService);
    }

    @Test
    void createReturns400WithErrorsWhenNameHas51Characters() throws Exception {
        String name51 = "a".repeat(51);

        expectValidationProblem(postJson("""
                {"name": "%s", "type": "EXPENSE"}
                """.formatted(name51)))
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value("name"));

        verifyNoInteractions(categoryService);
    }

    @Test
    void createAccepts50Characters() throws Exception {
        // Boundary: 50 is the column length (VARCHAR(50)) and must be accepted
        String name50 = "a".repeat(50);
        when(categoryService.create(1L, name50, TransactionType.EXPENSE))
                .thenReturn(category(CATEGORY_ID, name50, TransactionType.EXPENSE));

        postJson("""
                {"name": "%s", "type": "EXPENSE"}
                """.formatted(name50))
                .andExpect(status().isCreated());
    }

    @Test
    void createReturns400WithErrorsWhenTypeIsMissing() throws Exception {
        expectValidationProblem(postJson("""
                {"name": "Food"}
                """))
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value("type"));

        verifyNoInteractions(categoryService);
    }

    @Test
    void createReturns400ListingEveryInvalidField() throws Exception {
        expectValidationProblem(postJson("""
                {"name": "   "}
                """))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("name", "type")));

        verifyNoInteractions(categoryService);
    }

    @Test
    void createReturns400WithoutTheUserIdHeader() throws Exception {
        expectProblem(mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Food", "type": "EXPENSE"}
                                """)),
                400);

        verifyNoInteractions(categoryService);
    }

    @Test
    void createReturns400WhenTheUserIdHeaderIsNotNumeric() throws Exception {
        expectProblem(mockMvc.perform(post(BASE_URL)
                        .header(ApiHeaders.USER_ID, "abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Food", "type": "EXPENSE"}
                                """)),
                400);

        verifyNoInteractions(categoryService);
    }

    @Test
    void createReturns400ForMalformedJson() throws Exception {
        expectProblem(postJson("{\"name\": \"Food\", "), 400);

        verifyNoInteractions(categoryService);
    }

    @Test
    void createReturns400ForAnUnknownType() throws Exception {
        expectProblem(postJson("""
                {"name": "Food", "type": "OTHER"}
                """), 400);

        verifyNoInteractions(categoryService);
    }

    @Test
    void createReturns404WhenTheUserDoesNotExist() throws Exception {
        when(categoryService.create(1L, "Food", TransactionType.EXPENSE))
                .thenThrow(new UserNotFoundException(1L));

        expectProblem(postJson("""
                {"name": "Food", "type": "EXPENSE"}
                """), 404)
                .andExpect(jsonPath("$.detail").value("User 1 not found"));
    }

    @Test
    void createReturns409WhenTheCategoryAlreadyExists() throws Exception {
        when(categoryService.create(1L, "Food", TransactionType.EXPENSE))
                .thenThrow(new DuplicateCategoryException("Food", TransactionType.EXPENSE));

        expectProblem(postJson("""
                {"name": "Food", "type": "EXPENSE"}
                """), 409)
                .andExpect(jsonPath("$.detail").value("Category 'Food' (EXPENSE) already exists"));
    }

    // ---------- GET list ----------

    @Test
    void listReturns200WithTheCategoriesOfTheUser() throws Exception {
        when(categoryService.list(1L)).thenReturn(List.of(
                category(1L, "Food", TransactionType.EXPENSE),
                category(2L, "Salary", TransactionType.INCOME)));

        mockMvc.perform(get(BASE_URL).header(ApiHeaders.USER_ID, USER_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Food"))
                .andExpect(jsonPath("$[0].type").value("EXPENSE"))
                .andExpect(jsonPath("$[1].id").value(2))
                .andExpect(jsonPath("$[1].name").value("Salary"))
                .andExpect(jsonPath("$[1].type").value("INCOME"))
                .andExpect(jsonPath("$[0].createdAt").doesNotExist())
                .andExpect(jsonPath("$[0].user").doesNotExist());
    }

    @Test
    void listReturns200WithAnEmptyArray() throws Exception {
        when(categoryService.list(1L)).thenReturn(List.of());

        mockMvc.perform(get(BASE_URL).header(ApiHeaders.USER_ID, USER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    // ---------- GET by id ----------

    @Test
    void getReturns200WithTheCategory() throws Exception {
        when(categoryService.get(1L, CATEGORY_ID)).thenReturn(category(CATEGORY_ID, "Food", TransactionType.EXPENSE));

        mockMvc.perform(get(BASE_URL + "/{id}", CATEGORY_ID).header(ApiHeaders.USER_ID, USER_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(CATEGORY_ID))
                .andExpect(jsonPath("$.name").value("Food"))
                .andExpect(jsonPath("$.type").value("EXPENSE"));
    }

    @Test
    void getReturns404WhenTheServiceThrowsNotFound() throws Exception {
        when(categoryService.get(1L, CATEGORY_ID)).thenThrow(new ResourceNotFoundException("Category", CATEGORY_ID));

        expectProblem(mockMvc.perform(get(BASE_URL + "/{id}", CATEGORY_ID).header(ApiHeaders.USER_ID, USER_ID)), 404)
                .andExpect(jsonPath("$.detail").value("Category 20 not found"));
    }

    @Test
    void getReturns400WhenTheIdIsNotNumeric() throws Exception {
        expectProblem(mockMvc.perform(get(BASE_URL + "/abc").header(ApiHeaders.USER_ID, USER_ID)), 400);

        verifyNoInteractions(categoryService);
    }

    // ---------- PATCH ----------

    @Test
    void renameReturns200WithTheNewName() throws Exception {
        when(categoryService.rename(1L, CATEGORY_ID, "Groceries"))
                .thenReturn(category(CATEGORY_ID, "Groceries", TransactionType.EXPENSE));

        patchJson("""
                {"name": "Groceries"}
                """)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(CATEGORY_ID))
                .andExpect(jsonPath("$.name").value("Groceries"))
                .andExpect(jsonPath("$.type").value("EXPENSE"));
    }

    @Test
    void renameReturns400WhenNameIsEmpty() throws Exception {
        expectValidationProblem(patchJson("""
                {"name": ""}
                """))
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].field").value("name"));

        verifyNoInteractions(categoryService);
    }

    @Test
    void renameReturns400WhenNameHas51Characters() throws Exception {
        expectValidationProblem(patchJson("""
                {"name": "%s"}
                """.formatted("a".repeat(51))))
                .andExpect(jsonPath("$.errors[0].field").value("name"));

        verifyNoInteractions(categoryService);
    }

    @Test
    void renameReturns404WhenTheServiceThrowsNotFound() throws Exception {
        when(categoryService.rename(1L, CATEGORY_ID, "Groceries"))
                .thenThrow(new ResourceNotFoundException("Category", CATEGORY_ID));

        expectProblem(patchJson("""
                {"name": "Groceries"}
                """), 404);
    }

    @Test
    void renameReturns409WhenTheNameIsTaken() throws Exception {
        when(categoryService.rename(1L, CATEGORY_ID, "Rent"))
                .thenThrow(new DuplicateCategoryException("Rent", TransactionType.EXPENSE));

        expectProblem(patchJson("""
                {"name": "Rent"}
                """), 409);
    }

    // ---------- DELETE ----------

    @Test
    void deleteReturns204WithoutBody() throws Exception {
        mockMvc.perform(delete(BASE_URL + "/{id}", CATEGORY_ID).header(ApiHeaders.USER_ID, USER_ID))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(categoryService).delete(1L, CATEGORY_ID);
    }

    @Test
    void deleteReturns404WhenTheServiceThrowsNotFound() throws Exception {
        doThrow(new ResourceNotFoundException("Category", CATEGORY_ID))
                .when(categoryService).delete(1L, CATEGORY_ID);

        expectProblem(mockMvc.perform(delete(BASE_URL + "/{id}", CATEGORY_ID).header(ApiHeaders.USER_ID, USER_ID)),
                404);
    }

    @Test
    void deleteReturns409WhenTheCategoryIsInUse() throws Exception {
        doThrow(new CategoryInUseException(CATEGORY_ID)).when(categoryService).delete(1L, CATEGORY_ID);

        expectProblem(mockMvc.perform(delete(BASE_URL + "/{id}", CATEGORY_ID).header(ApiHeaders.USER_ID, USER_ID)),
                409)
                .andExpect(jsonPath("$.detail").value("Category 20 has transactions and cannot be deleted"));
    }

    // ---------- unexpected error ----------

    @Test
    void unexpectedErrorReturns500WithAGenericDetailAndHidesTheOriginalMessage() throws Exception {
        when(categoryService.list(anyLong()))
                .thenThrow(new RuntimeException("SELECT * FROM categories -- secret internals"));

        expectProblem(mockMvc.perform(get(BASE_URL).header(ApiHeaders.USER_ID, USER_ID)), 500)
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"))
                .andExpect(content().string(not(containsString("secret internals"))))
                .andExpect(content().string(not(containsString("SELECT"))));
    }

    @Test
    void unexpectedErrorOnCreateAlsoReturns500() throws Exception {
        when(categoryService.create(anyLong(), anyString(), any()))
                .thenThrow(new IllegalStateException("boom"));

        expectProblem(postJson("""
                {"name": "Food", "type": "EXPENSE"}
                """), 500)
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"))
                .andExpect(content().string(not(containsString("boom"))));
    }

    // ---------- helpers ----------

    private ResultActions postJson(String json) throws Exception {
        return mockMvc.perform(post(BASE_URL)
                .header(ApiHeaders.USER_ID, USER_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions patchJson(String json) throws Exception {
        return mockMvc.perform(patch(BASE_URL + "/{id}", CATEGORY_ID)
                .header(ApiHeaders.USER_ID, USER_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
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

    /** Category has no setter for id (the database generates it), so the test sets it by reflection. */
    private static Category category(Long id, String name, TransactionType type) {
        User owner = new User("User A", "a@test.moneypolio.local", "hashed-password");
        Category category = new Category(name, type, owner);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
