package com.example.pharmacy.controller;

import com.example.pharmacy.dto.ExpiryDashboardResponse;
import com.example.pharmacy.dto.MedicineExpiryRequest;
import com.example.pharmacy.dto.MedicineExpiryResponse;
import com.example.pharmacy.entity.ExpiryStatus;
import com.example.pharmacy.service.MedicineExpiryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MedicineExpiryController.class)
class MedicineExpiryControllerTest extends WebLayerTestSupport {

    private static final RequestPostProcessor ADMIN = user("admin").roles("ADMIN");
    private static final String BATCH = "{\"medicineId\":1,\"batchNumber\":\"B1\",\"expiryDate\":\"2030-01-01\",\"quantity\":5}";

    @Autowired private MockMvc mvc;
    @MockBean private MedicineExpiryService service;

    private static MedicineExpiryResponse batch(long id, ExpiryStatus status) {
        return MedicineExpiryResponse.builder().id(id).batchNumber("B" + id).status(status).build();
    }

    @Test
    void batchesAreAdminOnly() throws Exception {
        mvc.perform(get("/api/medicine-expiry")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/medicine-expiry").with(user("bob").roles("CUSTOMER"))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void readOneOr404() throws Exception {
        when(service.getMedicineExpiryById(1L)).thenReturn(batch(1, ExpiryStatus.ACTIVE));
        when(service.getMedicineExpiryById(9L)).thenThrow(new RuntimeException("not found"));
        mvc.perform(get("/api/medicine-expiry/1").with(ADMIN)).andExpect(jsonPath("$.batchNumber").value("B1"));
        mvc.perform(get("/api/medicine-expiry/9").with(ADMIN)).andExpect(status().isNotFound());
    }

    @Test
    void createUpdateDeleteMapErrorsTo400() throws Exception {
        when(service.createMedicineExpiry(any(MedicineExpiryRequest.class))).thenReturn(batch(1, ExpiryStatus.ACTIVE));
        mvc.perform(post("/api/medicine-expiry").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(BATCH))
                .andExpect(status().isOk());
        verify(service).createMedicineExpiry(argThat(r -> "B1".equals(r.getBatchNumber()) && r.getQuantity() == 5));

        when(service.updateMedicineExpiry(eq(1L), any())).thenThrow(new RuntimeException("bad"));
        mvc.perform(put("/api/medicine-expiry/1").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(BATCH))
                .andExpect(status().isBadRequest());

        when(service.createMedicineExpiry(any())).thenThrow(new RuntimeException("Medicine not found"));
        mvc.perform(post("/api/medicine-expiry").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(BATCH))
                .andExpect(status().isBadRequest());

        mvc.perform(delete("/api/medicine-expiry/1").with(ADMIN)).andExpect(status().isOk());
        doThrow(new RuntimeException("gone")).when(service).deleteMedicineExpiry(2L);
        mvc.perform(delete("/api/medicine-expiry/2").with(ADMIN))
                .andExpect(status().isBadRequest()).andExpect(content().string("Error: gone"));
    }

    @Test
    void updateReturnsTheBatch() throws Exception {
        when(service.updateMedicineExpiry(eq(1L), any())).thenReturn(batch(1, ExpiryStatus.ACTIVE));
        mvc.perform(put("/api/medicine-expiry/1").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(BATCH))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/expired", "/expiring-soon", "/near-expiry", "/medicine/1"})
    void listEndpointsReturnTheServiceResult(String path) throws Exception {
        List<MedicineExpiryResponse> two = List.of(batch(1, ExpiryStatus.ACTIVE), batch(2, ExpiryStatus.EXPIRED));
        when(service.getAllMedicineExpiry()).thenReturn(two);
        when(service.getExpiredMedicines()).thenReturn(two);
        when(service.getMedicinesExpiringSoon()).thenReturn(two);
        when(service.getMedicinesNearExpiry()).thenReturn(two);
        when(service.getMedicineExpiryByMedicineId(1L)).thenReturn(two);

        mvc.perform(get("/api/medicine-expiry" + path).with(ADMIN)).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void searchPassesTheCriteria() throws Exception {
        when(service.searchMedicineExpiry(any())).thenReturn(List.of(batch(1, ExpiryStatus.ACTIVE)));
        mvc.perform(post("/api/medicine-expiry/search").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"batchNumber\":\"B1\"}"))
                .andExpect(jsonPath("$.length()").value(1));
        verify(service).searchMedicineExpiry(argThat(r -> "B1".equals(r.getBatchNumber())));
    }

    @Test
    void filterByStatusKeepsOnlyThatStatus() throws Exception {
        when(service.getAllMedicineExpiry()).thenReturn(List.of(
                batch(1, ExpiryStatus.ACTIVE), batch(2, ExpiryStatus.EXPIRED), batch(3, ExpiryStatus.EXPIRED)));
        mvc.perform(get("/api/medicine-expiry/status/EXPIRED").with(ADMIN))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(2));
    }

    @Test
    void dashboardAndStatistics() throws Exception {
        when(service.getDashboardData()).thenReturn(new ExpiryDashboardResponse());
        mvc.perform(get("/api/medicine-expiry/dashboard").with(ADMIN)).andExpect(status().isOk());
        mvc.perform(get("/api/medicine-expiry/statistics").with(ADMIN)).andExpect(status().isOk());
        verify(service, times(2)).getDashboardData();
    }

    @Test
    void statusUpdates() throws Exception {
        when(service.updateStatus(1L, ExpiryStatus.DISPOSED)).thenReturn(batch(1, ExpiryStatus.DISPOSED));
        mvc.perform(put("/api/medicine-expiry/1/status").with(ADMIN).param("status", "DISPOSED"))
                .andExpect(jsonPath("$.status").value("DISPOSED"));
        when(service.updateStatus(2L, ExpiryStatus.DISPOSED)).thenThrow(new RuntimeException("x"));
        mvc.perform(put("/api/medicine-expiry/2/status").with(ADMIN).param("status", "DISPOSED"))
                .andExpect(status().isBadRequest());

        mvc.perform(put("/api/medicine-expiry/bulk-status").with(ADMIN).param("ids", "1", "2", "3").param("status", "EXPIRED"))
                .andExpect(content().string("Status updated successfully for 3 records"));
        doThrow(new RuntimeException("x")).when(service).bulkUpdateStatus(List.of(4L), ExpiryStatus.EXPIRED);
        mvc.perform(put("/api/medicine-expiry/bulk-status").with(ADMIN).param("ids", "4").param("status", "EXPIRED"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/medicine-expiry/update-statuses").with(ADMIN)).andExpect(status().isOk());
        doThrow(new RuntimeException("db")).when(service).updateExpiryStatuses();
        mvc.perform(post("/api/medicine-expiry/update-statuses").with(ADMIN)).andExpect(status().isBadRequest());
    }

    @Test
    void responsesCarryTheServiceResult() throws Exception {
        MedicineExpiryResponse b = batch(1, ExpiryStatus.ACTIVE);
        when(service.createMedicineExpiry(any())).thenReturn(b);
        when(service.updateMedicineExpiry(eq(1L), any())).thenReturn(b);
        ExpiryDashboardResponse dash = new ExpiryDashboardResponse();
        dash.setTotalMedicines(7L);
        when(service.getDashboardData()).thenReturn(dash);

        mvc.perform(post("/api/medicine-expiry").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(BATCH))
                .andExpect(jsonPath("$.batchNumber").value("B1"));
        mvc.perform(put("/api/medicine-expiry/1").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(BATCH))
                .andExpect(jsonPath("$.batchNumber").value("B1"));
        mvc.perform(delete("/api/medicine-expiry/1").with(ADMIN))
                .andExpect(content().string("Medicine expiry record deleted successfully"));
        mvc.perform(post("/api/medicine-expiry/update-statuses").with(ADMIN))
                .andExpect(content().string("Expiry statuses updated successfully"));
        mvc.perform(get("/api/medicine-expiry/dashboard").with(ADMIN)).andExpect(jsonPath("$.totalMedicines").value(7));
        mvc.perform(get("/api/medicine-expiry/statistics").with(ADMIN)).andExpect(jsonPath("$.totalMedicines").value(7));
    }
}
