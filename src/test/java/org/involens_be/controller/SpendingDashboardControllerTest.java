package org.involens_be.controller;

import lombok.extern.slf4j.Slf4j;
import org.involens_be.exception.GlobalExceptionHandler;
import org.involens_be.repository.SpendingDashboardRepository;
import org.involens_be.service.SpendingDashboardService;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.time.LocalDate;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Slf4j
class SpendingDashboardControllerTest {
    private final SpendingDashboardRepository repository = mock(SpendingDashboardRepository.class);
    private MockMvc mvc;

    /** Sets up HTTP validation and a manager principal to verify personal-only scope. */
    @BeforeEach
    void setUp() {
        log.info("Setting up dashboard HTTP tests");
        mvc = MockMvcBuilders.standaloneSetup(new SpendingDashboardController(new SpendingDashboardService(repository)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
        var jwt = Jwt.withTokenValue("test").header("alg", "HS256").subject("manager")
                .claim("userId", 12L).claim("role", "MANAGER").build();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(jwt, null, List.of()));
    }

    /** Clears the principal so other HTTP tests cannot inherit dashboard access. */
    @AfterEach
    void tearDown() {
        log.debug("Clearing dashboard test principal");
        SecurityContextHolder.clearContext();
    }

    /** Confirms the JSON envelope and that caller-supplied user IDs cannot override the manager's own identity. */
    @Test
    void returnsPersonalDashboard() throws Exception {
        log.info("Testing manager dashboard identity and JSON");
        mvc.perform(get("/api/v1/dashboard/spending").param("year", "2026").param("month", "1").param("userId", "99"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.annual.total_amount").value(0))
                .andExpect(jsonPath("$.data.monthly_spending.length()").value(12))
                .andExpect(jsonPath("$.data.pending_invoice_count").value(0));
        verify(repository).findSpendingRows(12L, LocalDate.of(2025, 12, 1), LocalDate.of(2026, 12, 31));
    }

    /** Rejects missing, malformed and out-of-range filters before any database access. */
    @Test
    void rejectsInvalidFilters() throws Exception {
        log.info("Testing dashboard query validation");
        mvc.perform(get("/api/v1/dashboard/spending")).andExpect(status().isBadRequest());
        for (String year : List.of("0", "10000", "abc")) {
            mvc.perform(get("/api/v1/dashboard/spending").param("year", year)).andExpect(status().isBadRequest());
        }
        for (String month : List.of("0", "13", "abc")) {
            mvc.perform(get("/api/v1/dashboard/spending").param("year", "2026").param("month", month))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(repository);
    }
}
