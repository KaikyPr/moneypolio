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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end test of the category API: full Spring context, real PostgreSQL, real HTTP stack via MockMvc.
 *
 * On purpose this class is NOT @Transactional: each request runs in its own service transaction, exactly
 * like in production (open-in-view is false). If the conversion to DTO touched a LAZY relationship
 * (Category.user) after the transaction ended, these tests would fail with LazyInitializationException.
 *
 * Since nothing is rolled back, every row created here is deleted in @AfterEach by id.
 * Users are inserted with JdbcTemplate (UserRepository has no save, and there is no user endpoint yet).
 */
@SpringBootTest
@AutoConfigureMockMvc
class CategoryApiIntegrationTest {

    private static final String BASE_URL = "/api/categories";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        // Categories first: fk_categories_user_id is ON DELETE RESTRICT
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM categories WHERE user_id = ?", userId);
        }
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdUserIds.clear();
    }

    @Test
    void fullCategoryLifecycle() throws Exception {
        Long userId = insertUser("User A");

        // POST
        MvcResult created = mockMvc.perform(post(BASE_URL)
                        .header(ApiHeaders.USER_ID, userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Food", "type": "EXPENSE"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Food"))
                .andExpect(jsonPath("$.type").value("EXPENSE"))
                .andReturn();
        Long categoryId = idOf(created);
        assertThat(created.getResponse().getHeader("Location")).endsWith("/api/categories/" + categoryId);

        // The row really is in the database, owned by the user of the header
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT name, type, user_id FROM categories WHERE id = ?", categoryId);
        assertThat(row).containsEntry("name", "Food").containsEntry("type", "EXPENSE");
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(userId);

        // GET list
        mockMvc.perform(get(BASE_URL).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(categoryId))
                .andExpect(jsonPath("$[0].name").value("Food"));

        // GET by id
        mockMvc.perform(get(BASE_URL + "/{id}", categoryId).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(categoryId))
                .andExpect(jsonPath("$.name").value("Food"))
                .andExpect(jsonPath("$.type").value("EXPENSE"));

        // PATCH
        mockMvc.perform(patch(BASE_URL + "/{id}", categoryId)
                        .header(ApiHeaders.USER_ID, userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Groceries"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(categoryId))
                .andExpect(jsonPath("$.name").value("Groceries"))
                .andExpect(jsonPath("$.type").value("EXPENSE"));
        assertThat(nameInDatabase(categoryId)).isEqualTo("Groceries");

        // DELETE
        mockMvc.perform(delete(BASE_URL + "/{id}", categoryId).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        assertThat(countCategory(categoryId)).isZero();

        // After the DELETE, the category is gone for the API too
        mockMvc.perform(get(BASE_URL + "/{id}", categoryId).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void duplicateCategoryReturns409AgainstTheRealDatabase() throws Exception {
        Long userId = insertUser("User A");
        String body = """
                {"name": "Food", "type": "EXPENSE"}
                """;

        mockMvc.perform(post(BASE_URL).header(ApiHeaders.USER_ID, userId)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post(BASE_URL).header(ApiHeaders.USER_ID, userId)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM categories WHERE user_id = ?", Long.class, userId)).isEqualTo(1L);
    }

    @Test
    void anotherUserGets404AndCannotChangeOrDeleteTheCategory() throws Exception {
        Long userA = insertUser("User A");
        Long userB = insertUser("User B");
        Long categoryOfA = createCategory(userA, "Food", "EXPENSE");

        // B cannot read it
        mockMvc.perform(get(BASE_URL + "/{id}", categoryOfA).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Category " + categoryOfA + " not found"));

        // B cannot rename it
        mockMvc.perform(patch(BASE_URL + "/{id}", categoryOfA)
                        .header(ApiHeaders.USER_ID, userB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Hacked"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        // B cannot delete it
        mockMvc.perform(delete(BASE_URL + "/{id}", categoryOfA).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        // B's list does not show it
        mockMvc.perform(get(BASE_URL).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // A's category is intact: same name, same type, same owner
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT name, type, user_id FROM categories WHERE id = ?", categoryOfA);
        assertThat(row).containsEntry("name", "Food").containsEntry("type", "EXPENSE");
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(userA);

        mockMvc.perform(get(BASE_URL + "/{id}", categoryOfA).header(ApiHeaders.USER_ID, userA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Food"));
    }

    @Test
    void notFoundForAnotherUserAndForAMissingIdLookTheSame() throws Exception {
        Long userA = insertUser("User A");
        Long userB = insertUser("User B");
        Long categoryOfA = createCategory(userA, "Food", "EXPENSE");
        // IDENTITY values only grow, so this id is not assigned while the test runs
        Long missingId = categoryOfA + 1_000_000L;

        String otherUsers = mockMvc.perform(get(BASE_URL + "/{id}", categoryOfA).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String missing = mockMvc.perform(get(BASE_URL + "/{id}", missingId).header(ApiHeaders.USER_ID, userB))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        // Only the id differs: the body does not reveal that A's category exists
        assertThat(otherUsers.replace(String.valueOf(categoryOfA), "{id}"))
                .isEqualTo(missing.replace(String.valueOf(missingId), "{id}"));
    }

    @Test
    void responsesContainNeitherCreatedAtNorUserData() throws Exception {
        String email = uniqueEmail();
        Long userId = insertUser("User A", email);

        mockMvc.perform(post(BASE_URL)
                        .header(ApiHeaders.USER_ID, userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Salary", "type": "INCOME"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdAt").doesNotExist())
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(content().string(not(containsString(email))))
                .andExpect(content().string(not(containsString("passwordHash"))))
                .andExpect(content().string(not(containsString("hashed-password"))));

        mockMvc.perform(get(BASE_URL).header(ApiHeaders.USER_ID, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].createdAt").doesNotExist())
                .andExpect(jsonPath("$[0].user").doesNotExist())
                .andExpect(jsonPath("$[0].userId").doesNotExist())
                .andExpect(content().string(not(containsString(email))));
    }

    @Test
    void createForAMissingUserReturns404AndInsertsNothing() throws Exception {
        Long existing = insertUser("User A");
        Long missingUser = existing + 1_000_000L;

        mockMvc.perform(post(BASE_URL)
                        .header(ApiHeaders.USER_ID, missingUser)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Food", "type": "EXPENSE"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().doesNotExist("Location"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM categories WHERE user_id = ?", Long.class, missingUser)).isZero();
    }

    // ---------- helpers ----------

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
        MvcResult result = mockMvc.perform(post(BASE_URL)
                        .header(ApiHeaders.USER_ID, userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s", "type": "%s"}
                                """.formatted(name, type)))
                .andExpect(status().isCreated())
                .andReturn();
        return idOf(result);
    }

    private static Long idOf(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private String nameInDatabase(Long categoryId) {
        return jdbcTemplate.queryForObject("SELECT name FROM categories WHERE id = ?", String.class, categoryId);
    }

    private long countCategory(Long categoryId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM categories WHERE id = ?", Long.class, categoryId);
    }
}
