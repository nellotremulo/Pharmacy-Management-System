package com.example.pharmacy.controller;

import com.example.pharmacy.repository.UserRepository;
import com.example.pharmacy.service.ReportService;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Security requirements found while writing the web-layer tests (OWASP A01
 * Broken Access Control, A07 Identification and Authentication Failures).
 *
 * SecurityConfig marks /api/auth/**, /api/sales/**, /api/reports/** ... as
 * permitAll, so the only protection is @PreAuthorize on each method: every
 * method that lacks it is reachable without a token.
 *
 * Each test states the SECURE behaviour. They fail on the current code (checked
 * by running them without @Disabled) and are disabled so CI stays green until
 * the fixes of Lab 8, which will re-enable them as regression tests.
 */
@WebMvcTest({AuthController.class, ReportController.class, SaleController.class})
class AccessControlFindingsTest extends WebLayerTestSupport {

    private static final String PENDING = "Known vulnerability, fixed in Lab 8 (security)";

    @Autowired private MockMvc mvc;
    @MockBean private UserRepository userRepo;
    @MockBean private AuthenticationManager authManager;
    @MockBean private ReportService reportService;
    @MockBean private com.example.pharmacy.service.SaleService saleService;
    @MockBean private com.example.pharmacy.service.DeliveryService deliveryService;

    @Test
    @Disabled(PENDING)
    @DisplayName("Anyone can reset the admin account to the password 123456")
    void createAdminMustRequireAuthentication() throws Exception {
        mvc.perform(post("/api/auth/create-admin")).andExpect(status().isUnauthorized());
    }

    @Test
    @Disabled(PENDING)
    @DisplayName("Sales report with customer data is public")
    void htmlSalesReportMustRequireAuthentication() throws Exception {
        when(reportService.generateHtmlReport(any(), any())).thenReturn("<html>sales</html>");
        mvc.perform(get("/api/reports/html/sales")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/reports/html").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reportType\":\"SALES_SUMMARY\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    @Disabled(PENDING)
    @DisplayName("Usernames can be enumerated through a debug endpoint")
    void debugUserLookupMustNotBePublic() throws Exception {
        mvc.perform(get("/api/auth/test-user/admin")).andExpect(status().isUnauthorized());
    }

    @Test
    @Disabled(PENDING)
    @DisplayName("Login errors reveal whether the username exists")
    void loginErrorsMustNotRevealWhichCredentialIsWrong() throws Exception {
        when(userRepo.findByUsername(any())).thenReturn(java.util.Optional.empty());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ghost\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("not found"))));
    }

    @Test
    @Disabled(PENDING)
    @DisplayName("A customer can read any other customer's sale by id (IDOR)")
    void customerMustNotReadOtherCustomersSales() throws Exception {
        com.example.pharmacy.entity.User alice = com.example.pharmacy.entity.User.builder().id(1L).username("alice").build();
        when(saleService.getSaleById(42L)).thenReturn(com.example.pharmacy.entity.Sale.builder().id(42L).user(alice).build());
        when(userRepo.findByUsername("bob")).thenReturn(java.util.Optional.of(
                com.example.pharmacy.entity.User.builder().id(5L).username("bob").build()));

        mvc.perform(get("/api/sales/42").with(org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user("bob").roles("CUSTOMER")))
                .andExpect(status().isForbidden());
    }
}
