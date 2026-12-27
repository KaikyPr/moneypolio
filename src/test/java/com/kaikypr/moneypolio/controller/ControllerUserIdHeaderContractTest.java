package com.kaikypr.moneypolio.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract test (plain JUnit, no Spring context) for every controller in this package.
 *
 * Every public HTTP handler must take, as its first parameter, a Long annotated with
 * @RequestHeader(ApiHeaders.USER_ID). It blocks an endpoint that reads the user id from the body or
 * from the URL, or that forgets the user entirely. In Phase 5 the header becomes the JWT token and
 * this test changes with it.
 *
 * The classpath scanner only reads class files: it does not start Spring. Annotations are read with
 * MergedAnnotations, so the alias value/name of @RequestHeader is resolved either way it is written.
 */
class ControllerUserIdHeaderContractTest {

    private static final List<Class<? extends Annotation>> HANDLER_MAPPINGS =
            List.of(GetMapping.class, PostMapping.class, PutMapping.class, PatchMapping.class, DeleteMapping.class);

    @Test
    void everyHandlerTakesTheUserIdHeaderAsFirstParameter() throws Exception {
        List<Class<?>> controllers = findControllers();

        // Sanity check: the scan really sees the controllers, so the test cannot pass vacuously
        assertThat(controllers).contains(CategoryController.class, TransactionController.class,
                BalanceController.class, SummaryController.class);

        List<Method> handlers = controllers.stream()
                .flatMap(controller -> Arrays.stream(controller.getDeclaredMethods()))
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> !method.isSynthetic())
                .filter(ControllerUserIdHeaderContractTest::isHandler)
                .toList();

        assertThat(handlers).as("handler methods found in the controller package").isNotEmpty();
        // 5 category + 5 transaction + 1 balance + 1 summary endpoints today; the number only grows
        assertThat(handlers).hasSizeGreaterThanOrEqualTo(12);

        assertThat(handlers).allSatisfy(method -> {
            Parameter[] parameters = method.getParameters();
            assertThat(parameters).as("parameters of %s", method).isNotEmpty();

            Parameter first = parameters[0];
            assertThat(first.getType()).as("type of first parameter of %s", method).isEqualTo(Long.class);

            MergedAnnotation<RequestHeader> header = MergedAnnotations.from(first).get(RequestHeader.class);
            assertThat(header.isPresent()).as("@RequestHeader on first parameter of %s", method).isTrue();
            assertThat(header.getString("value")).as("header name of %s", method).isEqualTo(ApiHeaders.USER_ID);
            assertThat(header.getBoolean("required")).as("header of %s is required", method).isTrue();
        });
    }

    private static boolean isHandler(Method method) {
        return HANDLER_MAPPINGS.stream().anyMatch(method::isAnnotationPresent);
    }

    private static List<Class<?>> findControllers() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));

        List<Class<?>> controllers = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(ApiHeaders.class.getPackageName())) {
            controllers.add(Class.forName(definition.getBeanClassName()));
        }
        return controllers;
    }
}
