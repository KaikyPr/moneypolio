package com.kaikypr.moneypolio.repository;

import com.kaikypr.moneypolio.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Repository test for UserRepository against the real PostgreSQL database.
 *
 * Data is prepared with the TestEntityManager and the action under test is executed with the
 * UserRepository, so the test measures the repository and not the code that built the data.
 * flush() + clear() before each query forces a real SELECT instead of a first-level cache hit.
 * @DataJpaTest is transactional: every test is rolled back at the end.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
class UserRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private UserRepository userRepository;

    @Test
    void findByIdReturnsSavedUserWithAllFields() {
        String email = uniqueEmail();
        User user = new User("Test User", email, "hashed-password");
        Long id = entityManager.persistAndGetId(user, Long.class);
        entityManager.flush();
        entityManager.clear();

        Optional<User> result = userRepository.findById(id);

        assertThat(result).isPresent();
        User found = result.get();
        assertThat(found).isNotSameAs(user);
        assertThat(found.getId()).isEqualTo(id);
        assertThat(found.getName()).isEqualTo("Test User");
        assertThat(found.getEmail()).isEqualTo(email);
        assertThat(found.getPasswordHash()).isEqualTo("hashed-password");
        // Filled by the database (DEFAULT now()); only visible because the entity was reloaded
        assertThat(found.getCreatedAt()).isNotNull();
    }

    @Test
    void findByIdReturnsEmptyWhenIdDoesNotExist() {
        // Persist a user to get a real id, then look for an id that cannot exist yet:
        // IDENTITY values only grow, so (max id + 1_000_000) is never assigned inside this test.
        Long existingId = entityManager.persistAndGetId(
                new User("Test User", uniqueEmail(), "hashed-password"), Long.class);
        entityManager.flush();
        entityManager.clear();

        Optional<User> result = userRepository.findById(existingId + 1_000_000L);

        assertThat(result).isEmpty();
    }

    @Test
    void findByIdReturnsOnlyTheRequestedUser() {
        String emailA = uniqueEmail();
        String emailB = uniqueEmail();
        Long idA = entityManager.persistAndGetId(new User("User A", emailA, "hash-a"), Long.class);
        Long idB = entityManager.persistAndGetId(new User("User B", emailB, "hash-b"), Long.class);
        entityManager.flush();
        entityManager.clear();

        Optional<User> result = userRepository.findById(idA);

        assertThat(result).isPresent();
        User found = result.get();
        assertThat(found.getId()).isEqualTo(idA).isNotEqualTo(idB);
        assertThat(found.getName()).isEqualTo("User A");
        assertThat(found.getEmail()).isEqualTo(emailA).isNotEqualTo(emailB);
        assertThat(found.getPasswordHash()).isEqualTo("hash-a");
    }

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@test.moneypolio.local";
    }
}
