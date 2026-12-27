package com.kaikypr.moneypolio.service;

import com.kaikypr.moneypolio.entity.Category;
import com.kaikypr.moneypolio.entity.Transaction;
import com.kaikypr.moneypolio.entity.TransactionType;
import com.kaikypr.moneypolio.entity.User;
import com.kaikypr.moneypolio.exception.ResourceNotFoundException;
import com.kaikypr.moneypolio.exception.TransactionTypeMismatchException;
import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.repository.CategoryRepository;
import com.kaikypr.moneypolio.repository.TransactionRepository;
import com.kaikypr.moneypolio.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test for TransactionService: no Spring context, no database.
 *
 * "Transaction" is com.kaikypr.moneypolio.entity.Transaction (explicit import above).
 * The repositories are Mockito mocks (strict stubs). Besides the result, each test checks which
 * repository calls happened: on every error path, save and delete must never be called.
 */
@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long CATEGORY_ID = 20L;
    private static final Long OTHER_CATEGORY_ID = 21L;
    private static final Long TRANSACTION_ID = 300L;
    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DAY_5 = LocalDate.of(2026, 12, 5);

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private UserRepository userRepository;

    private TransactionService transactionService;

    private User user;

    @BeforeEach
    void setUp() {
        transactionService = new TransactionService(transactionRepository, categoryRepository, userRepository);
        user = new User("User A", "a@test.moneypolio.local", "hashed-password");
    }

    // ---------- create ----------

    @Test
    void createSavesTransactionWithOwnCategoryAndOwner() {
        Category food = new Category("Food", TransactionType.EXPENSE, user);
        TransactionCommand command = expense("Supermarket", "10.50", CATEGORY_ID);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        Transaction result = transactionService.create(USER_ID, command);

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(captor.capture());
        Transaction saved = captor.getValue();
        assertThat(result).isSameAs(saved);
        assertThat(saved.getDescription()).isEqualTo("Supermarket");
        assertThat(saved.getAmount()).isEqualByComparingTo("10.50");
        assertThat(saved.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(saved.getDate()).isEqualTo(DAY_1);
        assertThat(saved.getCategory()).isSameAs(food);
        assertThat(saved.getUser()).isSameAs(user);

        // Order: owner lookup -> filtered category lookup -> save
        InOrder order = inOrder(userRepository, categoryRepository, transactionRepository);
        order.verify(userRepository).findById(USER_ID);
        order.verify(categoryRepository).findByIdAndUserId(CATEGORY_ID, USER_ID);
        order.verify(transactionRepository).save(any(Transaction.class));
    }

    @Test
    void createThrowsUserNotFoundAndTouchesNothingElse() {
        Long missingId = 999L;
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.create(missingId, expense("Supermarket", "10.50", CATEGORY_ID)))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining("999");

        verify(categoryRepository, never()).findByIdAndUserId(anyLong(), anyLong());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void createThrowsNotFoundWhenTheCategoryIsMissingOrOfAnotherUserAndSavesNothing() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        // The query is filtered by A: B's category and a missing id both come back empty
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.create(USER_ID, expense("Supermarket", "10.50", CATEGORY_ID)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Category")
                .hasMessageContaining(String.valueOf(CATEGORY_ID));

        verify(transactionRepository, never()).save(any());
    }

    @Test
    void createThrowsTypeMismatchAndSavesNothing() {
        Category salary = new Category("Salary", TransactionType.INCOME, user);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(salary));

        assertThatThrownBy(() -> transactionService.create(USER_ID, expense("Supermarket", "10.50", CATEGORY_ID)))
                .isInstanceOf(TransactionTypeMismatchException.class)
                .hasMessageContaining("EXPENSE")
                .hasMessageContaining("INCOME");

        verify(transactionRepository, never()).save(any());
    }

    // ---------- list / get ----------

    // The stubs use exact arguments. With strict stubs, a call with any other argument fails with
    // PotentialStubbingProblem, which prints the expected and the actual arguments side by side.
    // The expected Sort is written out in full, so a mistake in the service constants is detected.

    @Test
    void listWithoutFiltersPassesOnlyTheUserSortedByDateWithoutLimit() {
        List<Transaction> transactions = List.of(newExpense());
        when(transactionRepository.findFilteredByUserId(USER_ID, null, null, null, null,
                Sort.by(Sort.Order.desc("date"), Sort.Order.desc("id")), Limit.unlimited()))
                .thenReturn(transactions);

        assertThat(transactionService.list(USER_ID, TransactionFilter.unfiltered())).isSameAs(transactions);
    }

    @Test
    void listPassesTheFiltersUnchanged() {
        List<Transaction> transactions = List.of(newExpense());
        when(transactionRepository.findFilteredByUserId(USER_ID, DAY_1, DAY_5, CATEGORY_ID, TransactionType.EXPENSE,
                Sort.by(Sort.Order.desc("date"), Sort.Order.desc("id")), Limit.unlimited()))
                .thenReturn(transactions);

        assertThat(transactionService.list(USER_ID, new TransactionFilter(
                DAY_1, DAY_5, CATEGORY_ID, TransactionType.EXPENSE, null, null))).isSameAs(transactions);
    }

    @ParameterizedTest
    @MethodSource("sortsAndExpectedOrders")
    void listConvertsTheSort(TransactionSort sort, Sort expected) {
        List<Transaction> transactions = List.of(newExpense());
        when(transactionRepository.findFilteredByUserId(USER_ID, null, null, null, null,
                expected, Limit.unlimited())).thenReturn(transactions);

        assertThat(transactionService.list(USER_ID, new TransactionFilter(
                null, null, null, null, sort, null))).isSameAs(transactions);
    }

    private static Stream<Arguments> sortsAndExpectedOrders() {
        return Stream.of(
                Arguments.of(null, Sort.by(Sort.Order.desc("date"), Sort.Order.desc("id"))),
                Arguments.of(TransactionSort.DATE, Sort.by(Sort.Order.desc("date"), Sort.Order.desc("id"))),
                Arguments.of(TransactionSort.AMOUNT, Sort.by(
                        Sort.Order.desc("amount"), Sort.Order.desc("date"), Sort.Order.desc("id"))));
    }

    @ParameterizedTest
    @MethodSource("limitsAndExpectedLimits")
    void listConvertsTheLimit(Integer limit, Limit expected) {
        List<Transaction> transactions = List.of(newExpense());
        when(transactionRepository.findFilteredByUserId(USER_ID, null, null, null, null,
                Sort.by(Sort.Order.desc("date"), Sort.Order.desc("id")), expected)).thenReturn(transactions);

        assertThat(transactionService.list(USER_ID, new TransactionFilter(
                null, null, null, null, null, limit))).isSameAs(transactions);
    }

    private static Stream<Arguments> limitsAndExpectedLimits() {
        return Stream.of(
                Arguments.of(null, Limit.unlimited()),
                Arguments.of(5, Limit.of(5)));
    }

    @Test
    void listDoesNotQueryUsersOrCategories() {
        transactionService.list(USER_ID, new TransactionFilter(
                DAY_1, DAY_5, CATEGORY_ID, TransactionType.EXPENSE, TransactionSort.AMOUNT, 5));

        verifyNoInteractions(userRepository, categoryRepository);
    }

    @Test
    void getReturnsTheOwnTransaction() {
        Transaction transaction = newExpense();
        when(transactionRepository.findByIdAndUserId(TRANSACTION_ID, USER_ID)).thenReturn(Optional.of(transaction));

        assertThat(transactionService.get(USER_ID, TRANSACTION_ID)).isSameAs(transaction);
    }

    @Test
    void getThrowsNotFoundWhenTheTransactionIsMissingOrOfAnotherUser() {
        when(transactionRepository.findByIdAndUserId(TRANSACTION_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.get(USER_ID, TRANSACTION_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Transaction")
                .hasMessageContaining(String.valueOf(TRANSACTION_ID));
    }

    // ---------- update ----------

    @Test
    void updateChangesAllFieldsByDirtyCheckingWithoutSave() {
        // EXPENSE in "Food" becomes INCOME in "Salary" (an INCOME category of the same user)
        Transaction transaction = newExpense();
        Category salary = new Category("Salary", TransactionType.INCOME, user);
        TransactionCommand command = new TransactionCommand("Payday", new BigDecimal("2500.00"),
                TransactionType.INCOME, DAY_5, OTHER_CATEGORY_ID);
        when(transactionRepository.findByIdAndUserId(TRANSACTION_ID, USER_ID)).thenReturn(Optional.of(transaction));
        when(categoryRepository.findByIdAndUserId(OTHER_CATEGORY_ID, USER_ID)).thenReturn(Optional.of(salary));

        Transaction result = transactionService.update(USER_ID, TRANSACTION_ID, command);

        assertThat(result).isSameAs(transaction);
        assertThat(result.getDescription()).isEqualTo("Payday");
        assertThat(result.getAmount()).isEqualByComparingTo("2500.00");
        assertThat(result.getType()).isEqualTo(TransactionType.INCOME);
        assertThat(result.getDate()).isEqualTo(DAY_5);
        assertThat(result.getCategory()).isSameAs(salary);
        // The owner never changes
        assertThat(result.getUser()).isSameAs(user);
        verify(transactionRepository, never()).save(any());

        InOrder order = inOrder(transactionRepository, categoryRepository);
        order.verify(transactionRepository).findByIdAndUserId(TRANSACTION_ID, USER_ID);
        order.verify(categoryRepository).findByIdAndUserId(OTHER_CATEGORY_ID, USER_ID);
    }

    @Test
    void updateThrowsNotFoundForTransactionOfAnotherUserAndChecksNothingElse() {
        when(transactionRepository.findByIdAndUserId(TRANSACTION_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.update(USER_ID, TRANSACTION_ID,
                expense("Hacked", "1.00", CATEGORY_ID)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Transaction");

        verify(categoryRepository, never()).findByIdAndUserId(anyLong(), anyLong());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void updateThrowsNotFoundForCategoryOfAnotherUserAndLeavesTheTransactionUnchanged() {
        Transaction transaction = newExpense();
        Category food = transaction.getCategory();
        when(transactionRepository.findByIdAndUserId(TRANSACTION_ID, USER_ID)).thenReturn(Optional.of(transaction));
        when(categoryRepository.findByIdAndUserId(OTHER_CATEGORY_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.update(USER_ID, TRANSACTION_ID,
                expense("Changed", "99.00", OTHER_CATEGORY_ID)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Category");

        assertUnchanged(transaction, food);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void updateThrowsTypeMismatchAndLeavesTheTransactionUnchanged() {
        // Switching the type to INCOME while keeping an EXPENSE category
        Transaction transaction = newExpense();
        Category food = transaction.getCategory();
        TransactionCommand command = new TransactionCommand("Changed", new BigDecimal("99.00"),
                TransactionType.INCOME, DAY_5, CATEGORY_ID);
        when(transactionRepository.findByIdAndUserId(TRANSACTION_ID, USER_ID)).thenReturn(Optional.of(transaction));
        when(categoryRepository.findByIdAndUserId(CATEGORY_ID, USER_ID)).thenReturn(Optional.of(food));

        assertThatThrownBy(() -> transactionService.update(USER_ID, TRANSACTION_ID, command))
                .isInstanceOf(TransactionTypeMismatchException.class);

        assertUnchanged(transaction, food);
        verify(transactionRepository, never()).save(any());
    }

    // ---------- delete ----------

    @Test
    void deleteRemovesTheTransactionLoadedByTheFilteredQuery() {
        Transaction transaction = newExpense();
        when(transactionRepository.findByIdAndUserId(TRANSACTION_ID, USER_ID)).thenReturn(Optional.of(transaction));

        transactionService.delete(USER_ID, TRANSACTION_ID);

        verify(transactionRepository).delete(transaction);
    }

    @Test
    void deleteThrowsNotFoundForTransactionOfAnotherUserAndDeletesNothing() {
        when(transactionRepository.findByIdAndUserId(TRANSACTION_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactionService.delete(USER_ID, TRANSACTION_ID))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(transactionRepository, never()).delete(any());
    }

    // ---------- getBalance ----------

    @Test
    void getBalanceReturnsTheValueCalculatedForTheGivenUser() {
        when(transactionRepository.calculateBalanceByUserId(USER_ID)).thenReturn(new BigDecimal("-12.34"));

        assertThat(transactionService.getBalance(USER_ID)).isEqualByComparingTo("-12.34");
        verify(transactionRepository).calculateBalanceByUserId(USER_ID);
    }

    // ---------- helpers ----------

    private static TransactionCommand expense(String description, String amount, Long categoryId) {
        return new TransactionCommand(description, new BigDecimal(amount), TransactionType.EXPENSE, DAY_1, categoryId);
    }

    private Transaction newExpense() {
        Category food = new Category("Food", TransactionType.EXPENSE, user);
        return new Transaction("Supermarket", new BigDecimal("10.50"), TransactionType.EXPENSE, DAY_1, food, user);
    }

    private static void assertUnchanged(Transaction transaction, Category originalCategory) {
        assertThat(transaction.getDescription()).isEqualTo("Supermarket");
        assertThat(transaction.getAmount()).isEqualByComparingTo("10.50");
        assertThat(transaction.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(transaction.getDate()).isEqualTo(DAY_1);
        assertThat(transaction.getCategory()).isSameAs(originalCategory);
    }
}
