package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.DuplicateCategoryException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.repository.CategoryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Integration test for CategoryService against the real PostgreSQL database.
 *
 * @DataJpaTest loads only the JPA layer; @Import adds the service on top of the real repositories.
 * Data is prepared with the TestEntityManager; the action under test is the service call.
 * flush() + clear() before checking forces a real SELECT instead of a first-level cache hit.
 * @DataJpaTest is transactional: every test is rolled back at the end.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(CategoryService.class)
class CategoryServiceIntegrationTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Test
    void createPersistsCategoryWithNameTypeAndOwner() {
        User userA = persistUser("User A");
        flushAndClear();

        Category created = categoryService.create(userA.getId(), "Food", TransactionType.EXPENSE);
        flushAndClear();

        assertThat(created.getId()).isNotNull();
        Category reloaded = entityManager.find(Category.class, created.getId());
        assertThat(reloaded).isNotNull();
        assertThat(reloaded.getName()).isEqualTo("Food");
        assertThat(reloaded.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(reloaded.getUser().getId()).isEqualTo(userA.getId());
    }

    @Test
    void createThrowsForDuplicateAndDoesNotInsert() {
        User userA = persistUser("User A");
        persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();

        assertThatThrownBy(() -> categoryService.create(userA.getId(), "Food", TransactionType.EXPENSE))
                .isInstanceOf(DuplicateCategoryException.class);
        flushAndClear();

        // Still only one "Food"/EXPENSE for A
        assertThat(categoryRepository.findByUserIdOrderByNameAscTypeAsc(userA.getId()))
                .extracting(Category::getName, Category::getType)
                .containsExactly(tuple("Food", TransactionType.EXPENSE));
    }

    @Test
    void createAllowsSameNameWithAnotherType() {
        User userA = persistUser("User A");
        persistCategory("Food", TransactionType.EXPENSE, userA);
        flushAndClear();

        Category created = categoryService.create(userA.getId(), "Food", TransactionType.INCOME);
        flushAndClear();

        assertThat(created.getId()).isNotNull();
        assertThat(categoryRepository.findByUserIdOrderByNameAscTypeAsc(userA.getId()))
                .extracting(Category::getName, Category::getType)
                .containsExactly(
                        tuple("Food", TransactionType.EXPENSE),
                        tuple("Food", TransactionType.INCOME));
    }

    @Test
    void createIgnoresCategoriesOfAnotherUser() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category categoryB = persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        Category created = categoryService.create(userA.getId(), "Food", TransactionType.EXPENSE);
        flushAndClear();

        Category reloaded = entityManager.find(Category.class, created.getId());
        assertThat(reloaded.getUser().getId()).isEqualTo(userA.getId());
        // B's category is untouched and still belongs to B
        List<Category> categoriesOfB = categoryRepository.findByUserIdOrderByNameAscTypeAsc(userB.getId());
        assertThat(categoriesOfB).extracting(Category::getId).containsExactly(categoryB.getId());
    }

    @Test
    void createThrowsWhenUserDoesNotExist() {
        User userA = persistUser("User A");
        flushAndClear();
        // IDENTITY values only grow, so (existing id + 1_000_000) is never assigned inside this test
        Long missingId = userA.getId() + 1_000_000L;

        assertThatThrownBy(() -> categoryService.create(missingId, "Food", TransactionType.EXPENSE))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(String.valueOf(missingId));
        flushAndClear();

        assertThat(categoryRepository.findByUserIdOrderByNameAscTypeAsc(missingId)).isEmpty();
    }

    // ---------- helpers ----------

    private User persistUser(String name) {
        // email has a UNIQUE constraint and the test runs on the dev database: use a unique value
        User user = new User(name, "user-" + UUID.randomUUID() + "@test.moneypolio.local", "hashed-password");
        entityManager.persist(user);
        return user;
    }

    private Category persistCategory(String name, TransactionType type, User user) {
        Category category = new Category(name, type, user);
        entityManager.persist(category);
        return category;
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
