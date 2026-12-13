package com.kaikypr.moneypolio.repository;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Repository test for CategoryRepository against the real PostgreSQL database.
 *
 * Every query test creates data for two users (A and B) and checks that A never sees B's data.
 * Data is prepared with the TestEntityManager; the action under test uses the repository.
 * flush() + clear() before each query forces a real SELECT instead of a first-level cache hit.
 * @DataJpaTest is transactional: every test is rolled back at the end.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
class CategoryRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private CategoryRepository categoryRepository;

    // ---------- findByIdAndUserId ----------

    @Test
    void findByIdAndUserIdReturnsCategoryForItsOwner() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category categoryA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        Optional<Category> result = categoryRepository.findByIdAndUserId(categoryA.getId(), userA.getId());

        assertThat(result).isPresent();
        Category found = result.get();
        assertThat(found).isNotSameAs(categoryA);
        assertThat(found.getId()).isEqualTo(categoryA.getId());
        assertThat(found.getName()).isEqualTo("Food");
        assertThat(found.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(found.getUser().getId()).isEqualTo(userA.getId());
    }

    @Test
    void findByIdAndUserIdReturnsEmptyForAnotherUser() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category categoryB = persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        // A tries to read B's category by id: the user filter must hide it
        Optional<Category> result = categoryRepository.findByIdAndUserId(categoryB.getId(), userA.getId());

        assertThat(result).isEmpty();
    }

    @Test
    void findByIdAndUserIdReturnsEmptyWhenIdDoesNotExist() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category categoryA = persistCategory("Food", TransactionType.EXPENSE, userA);
        persistCategory("Rent", TransactionType.EXPENSE, userB);
        flushAndClear();

        // IDENTITY values only grow, so (existing id + 1_000_000) is never assigned inside this test
        Optional<Category> result = categoryRepository.findByIdAndUserId(
                categoryA.getId() + 1_000_000L, userA.getId());

        assertThat(result).isEmpty();
    }

    // ---------- findByUserIdOrderByNameAscTypeAsc ----------

    @Test
    void listReturnsOnlyTheUsersCategoriesOrderedByNameThenType() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        // Inserted out of order on purpose; "Bonus" exists with both types to test the tie-break
        persistCategory("Salary", TransactionType.INCOME, userA);
        persistCategory("Food", TransactionType.EXPENSE, userA);
        persistCategory("Bonus", TransactionType.INCOME, userA);
        persistCategory("Bonus", TransactionType.EXPENSE, userA);
        persistCategory("Aaa B only", TransactionType.EXPENSE, userB);
        persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        List<Category> result = categoryRepository.findByUserIdOrderByNameAscTypeAsc(userA.getId());

        // type is stored as text, so the order is alphabetical: EXPENSE before INCOME
        assertThat(result)
                .extracting(Category::getName, Category::getType)
                .containsExactly(
                        tuple("Bonus", TransactionType.EXPENSE),
                        tuple("Bonus", TransactionType.INCOME),
                        tuple("Food", TransactionType.EXPENSE),
                        tuple("Salary", TransactionType.INCOME));
        assertThat(result).allSatisfy(c -> assertThat(c.getUser().getId()).isEqualTo(userA.getId()));
    }

    @Test
    void listReturnsEmptyForUserWithoutCategories() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        List<Category> result = categoryRepository.findByUserIdOrderByNameAscTypeAsc(userA.getId());

        assertThat(result).isNotNull().isEmpty();
    }

    // ---------- existsByUserIdAndNameAndType ----------

    @Test
    void existsReturnsTrueForOwnCategory() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        persistCategory("Food", TransactionType.EXPENSE, userA);
        persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        boolean exists = categoryRepository.existsByUserIdAndNameAndType(
                userA.getId(), "Food", TransactionType.EXPENSE);

        assertThat(exists).isTrue();
    }

    @Test
    void existsReturnsFalseWhenOnlyAnotherUserHasTheCategory() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        persistCategory("Travel", TransactionType.EXPENSE, userB);
        flushAndClear();

        boolean exists = categoryRepository.existsByUserIdAndNameAndType(
                userA.getId(), "Travel", TransactionType.EXPENSE);

        assertThat(exists).isFalse();
    }

    @Test
    void existsReturnsFalseForSameNameWithAnotherType() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        persistCategory("Investments", TransactionType.EXPENSE, userA);
        // B has the exact combination A is looking for: it must not leak into A's answer
        persistCategory("Investments", TransactionType.INCOME, userB);
        flushAndClear();

        boolean exists = categoryRepository.existsByUserIdAndNameAndType(
                userA.getId(), "Investments", TransactionType.INCOME);

        assertThat(exists).isFalse();
    }

    // ---------- save / delete ----------

    @Test
    void saveInsertsCategoryForTheGivenUser() {
        User userA = persistUser("User A");
        flushAndClear();
        User ownerRef = entityManager.getEntityManager().getReference(User.class, userA.getId());

        Category saved = categoryRepository.save(new Category("Health", TransactionType.EXPENSE, ownerRef));
        flushAndClear();

        assertThat(saved.getId()).isNotNull();
        Category reloaded = entityManager.find(Category.class, saved.getId());
        assertThat(reloaded).isNotNull();
        assertThat(reloaded.getName()).isEqualTo("Health");
        assertThat(reloaded.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(reloaded.getUser().getId()).isEqualTo(userA.getId());
    }

    @Test
    void deleteRemovesCategoryLoadedByTheFilteredQuery() {
        User userA = persistUser("User A");
        User userB = persistUser("User B");
        Category categoryA = persistCategory("Food", TransactionType.EXPENSE, userA);
        Category categoryB = persistCategory("Food", TransactionType.EXPENSE, userB);
        flushAndClear();

        // The category to delete is always loaded through the user-scoped query
        Category toDelete = categoryRepository.findByIdAndUserId(categoryA.getId(), userA.getId())
                .orElseThrow();
        categoryRepository.delete(toDelete);
        flushAndClear();

        assertThat(entityManager.find(Category.class, categoryA.getId())).isNull();
        assertThat(categoryRepository.findByIdAndUserId(categoryA.getId(), userA.getId())).isEmpty();
        // B's category with the same name and type is untouched
        assertThat(entityManager.find(Category.class, categoryB.getId())).isNotNull();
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
