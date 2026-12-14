package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.CategoryInUseException;
import com.kaikypr.moneypolio.exception.DuplicateCategoryException;
import com.kaikypr.moneypolio.exception.ResourceNotFoundException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.repository.CategoryRepository;
import com.kaikypr.moneypolio.repository.TransactionRepository;
import com.kaikypr.moneypolio.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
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
    private static final Long CATEGORY_ID = 20L;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TransactionRepository transactionRepository;

    private CategoryService categoryService;

    @BeforeEach
    void setUp() {
        categoryService = new CategoryService(categoryRepository, userRepository, transactionRepository);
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

    @Test
    void createTranslatesAConstraintViolationOnSaveIntoDuplicateCategory() {
        // Safety net: a concurrent request passed the pre-check too, so UNIQUE (user_id, name, type) fails on save
        User user = new User("User A", "a@test.moneypolio.local", "hashed-password");
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(categoryRepository.existsByUserIdAndNameAndType(USER_ID, "Food", TransactionType.EXPENSE))
                .thenReturn(false);
        when(categoryRepository.save(any(Category.class)))
                .thenThrow(new DataIntegrityViolationException("uq_categories_user_id_name_type"));

        assertThatThrownBy(() -> categoryService.create(USER_ID, "Food", TransactionType.EXPENSE))
                .isInstanceOf(DuplicateCategoryException.class)
                .hasMessageContaining("Food")
                .hasMessageContaining("EXPENSE")
                // The SQL detail of the original exception must not leak into the message
                .hasMessageNotContaining("uq_categories_user_id_name_type");

        verify(categoryRepository).save(any(Category.class));
    }

    // ---------- list ----------

    @Test
    void listReturnsTheCategoriesOfTheGivenUser() {
        User user = new User("User A", "a@test.moneypolio.local", "hashed-password");
        List<Category> categories = List.of(
                new Category("Food", TransactionType.EXPENSE, user),
                new Category("Salary", TransactionType.INCOME, user));
        when(categoryRepository.findByUserIdOrderByNameAscTypeAsc(USER_ID)).thenReturn(categories);

        assertThat(categoryService.list(USER_ID)).isSameAs(categories);
        verify(categoryRepository).findByUserIdOrderByNameAscTypeAsc(USER_ID);
    }

    // ---------- get ----------

    @Test
    void getReturnsTheCategoryOwnedByTheUser() {
        Category food = newCategory("Food", TransactionType.EXPENSE);
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));

        assertThat(categoryService.get(USER_ID, CATEGORY_ID)).isSameAs(food);
    }

    @Test
    void getThrowsNotFoundWhenTheCategoryIsMissingOrBelongsToAnotherUser() {
        // The filtered query answers empty for both cases: the service cannot (and must not) tell them apart
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.get(USER_ID, CATEGORY_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(String.valueOf(CATEGORY_ID));
    }

    // ---------- rename ----------

    @Test
    void renameChangesTheNameByDirtyCheckingWithoutSave() {
        Category food = newCategory("Food", TransactionType.EXPENSE);
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));
        when(categoryRepository.existsByUserIdAndNameAndType(USER_ID, "Groceries", TransactionType.EXPENSE))
                .thenReturn(false);

        Category result = categoryService.rename(USER_ID, CATEGORY_ID, "Groceries");

        assertThat(result).isSameAs(food);
        assertThat(result.getName()).isEqualTo("Groceries");
        // Type is immutable: rename keeps it
        assertThat(result.getType()).isEqualTo(TransactionType.EXPENSE);
        verify(categoryRepository, never()).save(any());

        InOrder order = inOrder(categoryRepository);
        order.verify(categoryRepository).findByIdAndUserId(CATEGORY_ID, USER_ID);
        order.verify(categoryRepository)
                .existsByUserIdAndNameAndType(USER_ID, "Groceries", TransactionType.EXPENSE);
    }

    @Test
    void renameToTheCurrentNameDoesNotCheckDuplicatesAndDoesNotThrow() {
        Category food = newCategory("Food", TransactionType.EXPENSE);
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));

        Category result = categoryService.rename(USER_ID, CATEGORY_ID, "Food");

        assertThat(result.getName()).isEqualTo("Food");
        // The category would collide with itself, so the check is skipped
        verify(categoryRepository, never()).existsByUserIdAndNameAndType(anyLong(), anyString(), any());
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void renameThrowsDuplicateWhenTheUserAlreadyHasTheNameWithTheSameType() {
        Category food = newCategory("Food", TransactionType.EXPENSE);
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));
        when(categoryRepository.existsByUserIdAndNameAndType(USER_ID, "Rent", TransactionType.EXPENSE))
                .thenReturn(true);

        assertThatThrownBy(() -> categoryService.rename(USER_ID, CATEGORY_ID, "Rent"))
                .isInstanceOf(DuplicateCategoryException.class)
                .hasMessageContaining("Rent")
                .hasMessageContaining("EXPENSE");

        // The managed entity was not changed, so dirty checking has nothing to write
        assertThat(food.getName()).isEqualTo("Food");
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void renameFlushesSoTheUniqueConstraintFiresInsideTheService() {
        Category food = newCategory("Food", TransactionType.EXPENSE);
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));
        when(categoryRepository.existsByUserIdAndNameAndType(USER_ID, "Groceries", TransactionType.EXPENSE))
                .thenReturn(false);

        categoryService.rename(USER_ID, CATEGORY_ID, "Groceries");

        // Order: filtered lookup -> pre-check -> flush (the UPDATE is forced inside the try)
        InOrder order = inOrder(categoryRepository);
        order.verify(categoryRepository).findByIdAndUserId(CATEGORY_ID, USER_ID);
        order.verify(categoryRepository)
                .existsByUserIdAndNameAndType(USER_ID, "Groceries", TransactionType.EXPENSE);
        order.verify(categoryRepository).flush();
    }

    @Test
    void renameTranslatesAConstraintViolationOnFlushIntoDuplicateCategory() {
        // Safety net: a concurrent request took the name after the pre-check, so UNIQUE fails on flush
        Category food = newCategory("Food", TransactionType.EXPENSE);
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));
        when(categoryRepository.existsByUserIdAndNameAndType(USER_ID, "Groceries", TransactionType.EXPENSE))
                .thenReturn(false);
        doThrow(new DataIntegrityViolationException("uq_categories_user_id_name_type"))
                .when(categoryRepository).flush();

        assertThatThrownBy(() -> categoryService.rename(USER_ID, CATEGORY_ID, "Groceries"))
                .isInstanceOf(DuplicateCategoryException.class)
                .hasMessageContaining("Groceries")
                .hasMessageContaining("EXPENSE")
                .hasMessageNotContaining("uq_categories_user_id_name_type");

        verify(categoryRepository, never()).save(any());
    }

    @Test
    void renameThrowsNotFoundForCategoryOfAnotherUserAndChecksNothingElse() {
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.rename(USER_ID, CATEGORY_ID, "Groceries"))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(categoryRepository, never()).existsByUserIdAndNameAndType(anyLong(), anyString(), any());
        verify(categoryRepository, never()).save(any());
    }

    // ---------- delete ----------

    @Test
    void deleteRemovesAndFlushesACategoryWithoutTransactions() {
        Category food = newCategory("Food", TransactionType.EXPENSE);
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));
        when(transactionRepository.existsByUserIdAndCategoryId(USER_ID, CATEGORY_ID)).thenReturn(false);

        categoryService.delete(USER_ID, CATEGORY_ID);

        // Order: filtered lookup -> pre-check -> delete of the loaded entity -> flush
        InOrder order = inOrder(categoryRepository, transactionRepository);
        order.verify(categoryRepository).findByIdAndUserId(CATEGORY_ID, USER_ID);
        order.verify(transactionRepository).existsByUserIdAndCategoryId(USER_ID, CATEGORY_ID);
        order.verify(categoryRepository).delete(food);
        order.verify(categoryRepository).flush();
    }

    @Test
    void deleteThrowsInUseWhenThePreCheckFindsTransactionsAndDeletesNothing() {
        Category food = newCategory("Food", TransactionType.EXPENSE);
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));
        when(transactionRepository.existsByUserIdAndCategoryId(USER_ID, CATEGORY_ID)).thenReturn(true);

        assertThatThrownBy(() -> categoryService.delete(USER_ID, CATEGORY_ID))
                .isInstanceOf(CategoryInUseException.class)
                .hasMessageContaining(String.valueOf(CATEGORY_ID));

        verify(categoryRepository, never()).delete(any());
        verify(categoryRepository, never()).flush();
    }

    @Test
    void deleteTranslatesAConstraintViolationOnFlushIntoCategoryInUse() {
        // Safety net: a transaction inserted after the pre-check makes ON DELETE RESTRICT fail on flush
        Category food = newCategory("Food", TransactionType.EXPENSE);
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));
        when(transactionRepository.existsByUserIdAndCategoryId(USER_ID, CATEGORY_ID)).thenReturn(false);
        doThrow(new DataIntegrityViolationException("fk_transactions_category_id"))
                .when(categoryRepository).flush();

        assertThatThrownBy(() -> categoryService.delete(USER_ID, CATEGORY_ID))
                .isInstanceOf(CategoryInUseException.class)
                .hasMessageContaining(String.valueOf(CATEGORY_ID));

        verify(categoryRepository).delete(food);
    }

    @Test
    void deleteThrowsNotFoundForCategoryOfAnotherUserAndTouchesNothing() {
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.delete(USER_ID, CATEGORY_ID))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(transactionRepository, never()).existsByUserIdAndCategoryId(anyLong(), anyLong());
        verify(categoryRepository, never()).delete(any());
        verify(categoryRepository, never()).flush();
    }

    // ---------- helpers ----------

    private static Category newCategory(String name, TransactionType type) {
        User user = new User("User A", "a@test.moneypolio.local", "hashed-password");
        return new Category(name, type, user);
    }
}
