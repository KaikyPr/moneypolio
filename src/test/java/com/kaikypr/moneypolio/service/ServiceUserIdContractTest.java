package com.kaikypr.moneypolio.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract test (plain JUnit, no Spring context) for the services that handle financial data.
 *
 * It reads the classes by reflection and fails if a public method does not take the authenticated
 * user's id as its first parameter (Long userId). It blocks, for example, a get(Long id) that would
 * read a category or transaction without knowing who is asking.
 *
 * Parameter names are only visible because spring-boot-starter-parent compiles with -parameters;
 * the test checks that too, so it never passes with names like "arg0".
 */
class ServiceUserIdContractTest {

    @ParameterizedTest
    @ValueSource(classes = {CategoryService.class, TransactionService.class})
    void everyPublicMethodTakesLongUserIdAsFirstParameter(Class<?> service) {
        List<Method> publicMethods = Arrays.stream(service.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .filter(m -> !m.isSynthetic())
                .toList();

        // Sanity check: the reflection really sees the methods, so the test is not vacuously green
        assertThat(publicMethods).extracting(Method::getName).contains("get", "list", "delete");

        assertThat(publicMethods).allSatisfy(method -> {
            Parameter[] parameters = method.getParameters();
            assertThat(parameters).as("parameters of %s", method).isNotEmpty();
            assertThat(parameters[0].getType()).as("type of first parameter of %s", method).isEqualTo(Long.class);
            assertThat(parameters[0].isNamePresent()).as("compiled with -parameters").isTrue();
            assertThat(parameters[0].getName()).as("name of first parameter of %s", method).isEqualTo("userId");
        });
    }
}
