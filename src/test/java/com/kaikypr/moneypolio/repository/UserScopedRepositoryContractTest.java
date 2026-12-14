package com.kaikypr.moneypolio.repository;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.Repository;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract test (plain JUnit, no Spring context) for the repositories that hold financial data.
 *
 * It reads the interfaces by reflection and fails if someone adds a method that could read data
 * without filtering by the user, such as findById or findAll. It complements the database tests:
 * those prove the existing methods filter correctly; this one blocks unscoped methods from appearing.
 */
class UserScopedRepositoryContractTest {

    private static final Set<String> FORBIDDEN_NAMES =
            Set.of("findById", "findAll", "deleteById", "existsById", "count");

    private static final Set<String> ALLOWED_WITHOUT_USER_ID = Set.of("save", "delete", "flush");

    @ParameterizedTest
    @ValueSource(classes = {CategoryRepository.class, TransactionRepository.class})
    void extendsOnlyTheMarkerRepositoryInterface(Class<?> repository) {
        assertThat(Repository.class.isAssignableFrom(repository)).isTrue();
        // CrudRepository (and JpaRepository, which extends it) would bring findById, findAll, count...
        assertThat(CrudRepository.class.isAssignableFrom(repository)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(classes = {CategoryRepository.class, TransactionRepository.class})
    void hasNoUnscopedMethods(Class<?> repository) {
        List<String> names = methodsOf(repository).stream().map(Method::getName).toList();

        // Sanity check: the reflection really sees the methods, so the test is not vacuously green
        assertThat(names).contains("save", "delete");
        assertThat(names).doesNotContainAnyElementsOf(FORBIDDEN_NAMES);
    }

    @ParameterizedTest
    @ValueSource(classes = {CategoryRepository.class, TransactionRepository.class})
    void everyOtherMethodHasUserIdInNameAndALongParameter(Class<?> repository) {
        List<Method> scoped = methodsOf(repository).stream()
                .filter(m -> !ALLOWED_WITHOUT_USER_ID.contains(m.getName()))
                .toList();

        assertThat(scoped).isNotEmpty();
        assertThat(scoped).allSatisfy(method -> {
            assertThat(method.getName()).as("name of %s", method).contains("UserId");
            assertThat(Arrays.asList(method.getParameterTypes()))
                    .as("parameters of %s", method)
                    .contains(Long.class);
        });
    }

    private static List<Method> methodsOf(Class<?> repository) {
        // getMethods() includes methods inherited from parent interfaces, not only the declared ones
        return Arrays.stream(repository.getMethods())
                .filter(m -> !m.isSynthetic())
                .toList();
    }
}
