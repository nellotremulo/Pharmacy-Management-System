package com.example.pharmacy.controller;

import com.example.pharmacy.dto.ExpiryNotificationResponse;
import com.example.pharmacy.service.ExpiryNotificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ExpiryNotificationController.class)
class ExpiryNotificationControllerTest extends WebLayerTestSupport {

    @Autowired private MockMvc mvc;
    @MockBean private ExpiryNotificationService service;

    private static List<ExpiryNotificationResponse> one(String severity) {
        return List.of(ExpiryNotificationResponse.builder().severity(severity).build());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/all-strategies", "/critical", "/warning", "/advisory", "/urgent",
            "/expired", "/near-expiry", "/expiring-soon", "/low-stock"})
    void everyListEndpointReturnsTheServiceResult(String path) throws Exception {
        when(service.getAllNotifications()).thenReturn(one("INFO"));
        when(service.getAllNotificationsWithAllStrategies()).thenReturn(one("INFO"));
        when(service.getCriticalNotifications()).thenReturn(one("CRITICAL"));
        when(service.getWarningNotifications()).thenReturn(one("WARNING"));
        when(service.getAdvisoryNotifications()).thenReturn(one("INFO"));
        when(service.getUrgentNotifications()).thenReturn(one("CRITICAL"));
        when(service.getExpiredNotifications()).thenReturn(one("CRITICAL"));
        when(service.getNearExpiryNotifications()).thenReturn(one("WARNING"));
        when(service.getExpiringSoonNotifications()).thenReturn(one("INFO"));
        when(service.getLowStockNotifications()).thenReturn(one("INFO"));

        mvc.perform(get("/api/notifications" + path).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void notificationsAreAdminOnly() throws Exception {
        mvc.perform(get("/api/notifications/critical")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/notifications/critical").with(user("bob").roles("CUSTOMER"))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void strategyCanBeSwitchedAndInvalidNamesAre400() throws Exception {
        mvc.perform(post("/api/notifications/strategy/WARNING_EXPIRY").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
        verify(service).setNotificationStrategy("WARNING_EXPIRY");

        doThrow(new IllegalArgumentException("Unknown strategy")).when(service).setNotificationStrategy("X");
        mvc.perform(post("/api/notifications/strategy/X").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void countsInfoAndSummary() throws Exception {
        when(service.getUrgentNotificationCount()).thenReturn(4);
        when(service.getTotalNotificationCount()).thenReturn(9);
        when(service.getCurrentStrategyInfo()).thenReturn("Current Strategy: CRITICAL_EXPIRY");
        when(service.getStrategyStatistics()).thenReturn("Total Strategies: 3");
        when(service.getNotificationSummary()).thenReturn(Map.of("totalNotifications", 9));

        var admin = user("admin").roles("ADMIN");
        mvc.perform(get("/api/notifications/urgent-count").with(admin)).andExpect(content().string("4"));
        mvc.perform(get("/api/notifications/total-count").with(admin)).andExpect(content().string("9"));
        mvc.perform(get("/api/notifications/strategy/current").with(admin))
                .andExpect(jsonPath("$.currentStrategy").value("Current Strategy: CRITICAL_EXPIRY"));
        mvc.perform(get("/api/notifications/strategy/statistics").with(admin))
                .andExpect(jsonPath("$.statistics").value("Total Strategies: 3"));
        mvc.perform(get("/api/notifications/summary").with(admin)).andExpect(jsonPath("$.totalNotifications").value(9));
    }

    @Test
    void strategyChangeIsConfirmedInTheBody() throws Exception {
        mvc.perform(post("/api/notifications/strategy/CRITICAL_EXPIRY").with(user("admin").roles("ADMIN")))
                .andExpect(content().string("Strategy set to: CRITICAL_EXPIRY"));
    }
}
