package com.example.pharmacy.controller;

import com.example.pharmacy.entity.Medicine;
import com.example.pharmacy.service.MedicineService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MedicineController.class)
class MedicineControllerTest extends WebLayerTestSupport {

    @Autowired private MockMvc mvc;
    @MockBean private MedicineService service;

    private static final String NEW_MEDICINE = """
            {"name":"Aspirin","price":2.50,"quantity":10,"expiryDate":"2030-01-01","category":"Pain"}""";

    private static Medicine aspirin() {
        return Medicine.builder().id(1L).name("Aspirin").price(new BigDecimal("2.50")).quantity(10).build();
    }

    @Test
    void catalogueIsPublic() throws Exception {
        when(service.all()).thenReturn(List.of(aspirin()));
        mvc.perform(get("/api/medicines"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Aspirin"));
    }

    @Test
    void availableOnlyAndIncludeInactiveSelectTheQuery() throws Exception {
        when(service.availableForCustomers()).thenReturn(List.of());
        when(service.getAllIncludingInactive()).thenReturn(List.of(aspirin(), aspirin()));

        mvc.perform(get("/api/medicines").param("availableOnly", "true")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/medicines").param("includeInactive", "true")).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void anonymousCannotCreate() throws Exception {
        mvc.perform(post("/api/medicines").contentType(MediaType.APPLICATION_JSON).content(NEW_MEDICINE))
                .andExpect(status().isUnauthorized());
        verify(service, never()).save(any());
    }

    @Test
    void customerCannotCreate() throws Exception {
        mvc.perform(post("/api/medicines").with(user("bob").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_MEDICINE))
                .andExpect(status().isForbidden());
        verify(service, never()).save(any());
    }

    @Test
    void adminCanCreate() throws Exception {
        when(service.save(any())).thenAnswer(inv -> inv.getArgument(0));
        mvc.perform(post("/api/medicines").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_MEDICINE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Aspirin"));
    }

    @Test
    void adminUpdateCopiesTheEditableFields() throws Exception {
        Medicine existing = aspirin();
        when(service.get(1L)).thenReturn(existing);
        when(service.save(existing)).thenReturn(existing);

        mvc.perform(put("/api/medicines/1").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Aspirin Forte\",\"price\":3.10,\"quantity\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Aspirin Forte"))
                .andExpect(jsonPath("$.quantity").value(4));
    }

    @Test
    void softDeleteErrorsBecomeBadRequest() throws Exception {
        doThrow(new RuntimeException("Medicine not found")).when(service).delete(9L);
        mvc.perform(delete("/api/medicines/9").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/medicines/1").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void reactivateAndInactiveList() throws Exception {
        Medicine inactive = aspirin();
        inactive.setActive(false);
        Medicine active = aspirin();
        active.setActive(true);
        when(service.reactivate(1L)).thenReturn(active);
        when(service.reactivate(9L)).thenThrow(new RuntimeException("not found"));
        when(service.getAllIncludingInactive()).thenReturn(List.of(active, inactive));

        mvc.perform(put("/api/medicines/1/reactivate").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        mvc.perform(put("/api/medicines/9/reactivate").with(user("admin").roles("ADMIN"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/medicines/inactive").with(user("admin").roles("ADMIN")))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void hardDeleteIsAdminOnlyAndReportsErrors() throws Exception {
        mvc.perform(delete("/api/medicines/1/hard").with(user("bob").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/medicines/1/hard").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        verify(service).hardDelete(1L);
        doThrow(new RuntimeException("has sales")).when(service).hardDelete(2L);
        mvc.perform(delete("/api/medicines/2/hard").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest()).andExpect(content().string("Error: has sales"));
    }

    @Test
    void getOne() throws Exception {
        when(service.get(1L)).thenReturn(aspirin());
        mvc.perform(get("/api/medicines/1")).andExpect(jsonPath("$.name").value("Aspirin"));
    }

    @Test
    void responsesCarryTheServiceResult() throws Exception {
        var admin = user("admin").roles("ADMIN");
        Medicine reactivated = aspirin();
        when(service.reactivate(1L)).thenReturn(reactivated);
        mvc.perform(put("/api/medicines/1/reactivate").with(admin)).andExpect(jsonPath("$.name").value("Aspirin"));
        mvc.perform(delete("/api/medicines/1").with(admin))
                .andExpect(content().string("Medicine marked as inactive successfully"));
        mvc.perform(delete("/api/medicines/1/hard").with(admin)).andExpect(content().string("Medicine permanently deleted"));
        doThrow(new RuntimeException("Medicine not found")).when(service).delete(9L);
        mvc.perform(delete("/api/medicines/9").with(admin)).andExpect(content().string("Error: Medicine not found"));
    }

    @Test
    void updateCopiesPriceExpiryAndCategoryToo() throws Exception {
        Medicine existing = aspirin();
        when(service.get(1L)).thenReturn(existing);
        when(service.save(existing)).thenReturn(existing);

        mvc.perform(put("/api/medicines/1").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"A\",\"price\":3.10,\"quantity\":4,\"expiryDate\":\"2031-05-01\",\"category\":\"Flu\"}"))
                .andExpect(status().isOk());

        org.junit.jupiter.api.Assertions.assertEquals(new BigDecimal("3.10"), existing.getPrice());
        org.junit.jupiter.api.Assertions.assertEquals(java.time.LocalDate.of(2031, 5, 1), existing.getExpiryDate());
        org.junit.jupiter.api.Assertions.assertEquals("Flu", existing.getCategory());
    }

    @Test
    void listReturnsWhatTheServiceReturns() throws Exception {
        when(service.availableForCustomers()).thenReturn(List.of(aspirin()));
        mvc.perform(get("/api/medicines").param("availableOnly", "true")).andExpect(jsonPath("$[0].name").value("Aspirin"));
    }
}
