package com.kaikypr.moneypolio.controller;

import com.kaikypr.moneypolio.exception.UserNotFoundException;
import com.kaikypr.moneypolio.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web slice test for BalanceController: no database, no JPA.
 *
 * The balance is checked against the raw body, not with jsonPath: jsonPath reads numbers as double,
 * so 0.00 and 0 would look the same. The raw string proves the API always answers with 2 decimals.
 */
@WebMvcTest(BalanceController.class)
class BalanceControllerTest {

    private static final String URL = "/api/balance";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TransactionService transactionService;

    @Test
    void returns000WhenTheServiceReturnsZeroWithoutDecimals() throws Exception {
        // COALESCE(SUM(...), 0) of a user without transactions comes back as BigDecimal.ZERO (scale 0)
        when(transactionService.getBalance(1L)).thenReturn(BigDecimal.ZERO);

        getBalance()
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string("{\"balance\":0.00}"));
    }

    @Test
    void returnsAPositiveBalanceWithTwoDecimals() throws Exception {
        when(transactionService.getBalance(1L)).thenReturn(new BigDecimal("1234.5"));

        getBalance()
                .andExpect(status().isOk())
                .andExpect(content().string("{\"balance\":1234.50}"));
    }

    @Test
    void returnsANegativeBalanceWithTwoDecimals() throws Exception {
        when(transactionService.getBalance(1L)).thenReturn(new BigDecimal("-75.30"));

        getBalance()
                .andExpect(status().isOk())
                .andExpect(content().string("{\"balance\":-75.30}"));
    }

    @Test
    void doesNotUseScientificNotationForRoundValues() throws Exception {
        // new BigDecimal("1E+3") has scale -3; setScale(2) must turn it into 1000.00
        when(transactionService.getBalance(1L)).thenReturn(new BigDecimal("1E+3"));

        getBalance()
                .andExpect(status().isOk())
                .andExpect(content().string("{\"balance\":1000.00}"));
    }

    @Test
    void returns400WithoutTheUserIdHeader() throws Exception {
        expectProblem(mockMvc.perform(get(URL)), 400);

        verifyNoInteractions(transactionService);
    }

    @Test
    void returns400WhenTheUserIdHeaderIsNotNumeric() throws Exception {
        expectProblem(mockMvc.perform(get(URL).header(ApiHeaders.USER_ID, "abc")), 400);

        verifyNoInteractions(transactionService);
    }

    @Test
    void returns404WhenTheServiceThrowsUserNotFound() throws Exception {
        when(transactionService.getBalance(1L)).thenThrow(new UserNotFoundException(1L));

        expectProblem(getBalance(), 404)
                .andExpect(jsonPath("$.detail").value("User 1 not found"));
    }

    @Test
    void unexpectedErrorReturns500AndHidesTheOriginalMessage() throws Exception {
        when(transactionService.getBalance(anyLong())).thenThrow(new IllegalStateException("secret internals"));

        expectProblem(getBalance(), 500)
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"))
                .andExpect(content().string(not(containsString("secret internals"))));
    }

    private ResultActions getBalance() throws Exception {
        return mockMvc.perform(get(URL).header(ApiHeaders.USER_ID, "1"));
    }

    private static ResultActions expectProblem(ResultActions actions, int status) throws Exception {
        return actions
                .andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.title").isNotEmpty());
    }
}
