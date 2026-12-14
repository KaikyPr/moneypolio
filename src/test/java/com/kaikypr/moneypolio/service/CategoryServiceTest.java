package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.DuplicateCategoryException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.repository.CategoryRepository;
import com.kaikypr.moneypolio.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test for CategoryService: no Spring context, no database.
 *
 * The repositories are Mockito mocks and the service is created with new.
 * Each test checks the result and also which repository calls happened (or did not happen).
 * MockitoExtension uses strict stubs: an unused stub makes the test fail.
 */
@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    private static final Long USER_ID = 1L;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private UserRepository userRepository;

    private CategoryService categoryService;

    @BeforeEach
    void setUp() {
        categoryService = new CategoryService(categoryRepository, userRepository);
    }

    @Test
    void createSavesCategoryWithNameTypeAndOwner() {
        User user = new User("User A", "a@test.moneypolio.local", "hashed-password");
        Category persisted = new Category("Food", TransactionType.EXPENSE, user);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(categoryRepository.existsByUserIdAndNameAndType(USER_ID, "Food", TransactionType.EXPENSE))
                .thenReturn(false);
        when(categoryRepository.save(any(Category.class))).thenReturn(persisted);

        Category result = categoryService.create(USER_ID, "Food", TransactionType.EXPENSE);

        // The service returns exactly what save returned (the managed entity, with id)
        assertThat(result).isSameAs(persisted);

        // The entity passed to save has the right name, type and owner
        ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
        verify(categoryRepository).save(captor.capture());
        Category toSave = captor.getValue();
        assertThat(toSave.getName()).isEqualTo("Food");
        assertThat(toSave.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(toSave.getUser()).isSameAs(user);

        // Order: user lookup -> duplicate check -> save
        InOrder order = inOrder(userRepository, categoryRepository);
        order.verify(userRepository).findById(USER_ID);
        order.verify(categoryRepository).existsByUserIdAndNameAndType(USER_ID, "Food", TransactionType.EXPENSE);
        order.verify(categoryRepository).save(any(Category.class));
    }

    @Test
    void createThrowsWhenCategoryAlreadyExistsAndDoesNotSave() {
        User user = new User("User A", "a@test.moneypolio.local", "hashed-password");
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(categoryRepository.existsByUserIdAndNameAndType(USER_ID, "Food", TransactionType.EXPENSE))
                .thenReturn(true);

        assertThatThrownBy(() -> categoryService.create(USER_ID, "Food", TransactionType.EXPENSE))
                .isInstanceOf(DuplicateCategoryException.class)
                .hasMessageContaining("Food")
                .hasMessageContaining("EXPENSE");

        verify(categoryRepository, never()).save(any());
    }

    @Test
    void createAllowsSameNameWithAnotherType() {
        User user = new User("User A", "a@test.moneypolio.local", "hashed-password");
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        // The user already has "Food"/EXPENSE, but the check is for INCOME: the stub answers per type
        when(categoryRepository.existsByUserIdAndNameAndType(USER_ID, "Food", TransactionType.INCOME))
                .thenReturn(false);
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        Category result = categoryService.create(USER_ID, "Food", TransactionType.INCOME);

        assertThat(result.getName()).isEqualTo("Food");
        assertThat(result.getType()).isEqualTo(TransactionType.INCOME);
        assertThat(result.getUser()).isSameAs(user);
        verify(categoryRepository).existsByUserIdAndNameAndType(USER_ID, "Food", TransactionType.INCOME);
    }

    @Test
    void createChecksDuplicatesOnlyForTheGivenUser() {
        // Isolation: whatever other users have, the duplicate check must use A's id
        Long userAId = 10L;
        User userA = new User("User A", "a@test.moneypolio.local", "hashed-password");
        when(userRepository.findById(userAId)).thenReturn(Optional.of(userA));
        when(categoryRepository.existsByUserIdAndNameAndType(userAId, "Food", TransactionType.EXPENSE))
                .thenReturn(false);
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        Category result = categoryService.create(userAId, "Food", TransactionType.EXPENSE);

        assertThat(result.getUser()).isSameAs(userA);
        verify(categoryRepository).existsByUserIdAndNameAndType(userAId, "Food", TransactionType.EXPENSE);
    }

    @Test
    void createThrowsWhenUserDoesNotExistAndTouchesNoCategory() {
        Long missingId = 999L;
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.create(missingId, "Food", TransactionType.EXPENSE))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining("999");

        verify(categoryRepository, never()).existsByUserIdAndNameAndType(anyLong(), anyString(), any());
        verify(categoryRepository, never()).save(any());
    }
}
