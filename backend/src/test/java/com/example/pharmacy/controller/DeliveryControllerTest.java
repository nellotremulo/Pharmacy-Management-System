package com.example.pharmacy.controller;

import com.example.pharmacy.entity.Delivery;
import com.example.pharmacy.entity.DeliveryStatus;
import com.example.pharmacy.service.DeliveryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(DeliveryController.class)
class DeliveryControllerTest extends WebLayerTestSupport {

    @Autowired private MockMvc mvc;
    @MockBean private DeliveryService service;

    private static final org.springframework.test.web.servlet.request.RequestPostProcessor ADMIN =
            user("admin").roles("ADMIN");

    @Test
    void customersCannotManageDeliveries() throws Exception {
        mvc.perform(get("/api/deliveries").with(user("bob").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/deliveries").param("saleId", "1").param("address", "x")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void createPassesSaleAndAddress() throws Exception {
        when(service.create(1L, "Via Roma 1")).thenReturn(Delivery.builder().id(7L).build());
        mvc.perform(post("/api/deliveries").with(ADMIN).param("saleId", "1").param("address", "Via Roma 1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(7));

        when(service.create(2L, "x")).thenThrow(new RuntimeException("Sale not found"));
        mvc.perform(post("/api/deliveries").with(ADMIN).param("saleId", "2").param("address", "x"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateParsesStatusCaseInsensitivelyAndAllowsAddressOnly() throws Exception {
        when(service.update(eq(1L), any(), any())).thenReturn(new Delivery());

        mvc.perform(put("/api/deliveries/1").with(ADMIN).param("status", "shipped")).andExpect(status().isOk());
        verify(service).update(1L, DeliveryStatus.SHIPPED, null);

        mvc.perform(put("/api/deliveries/1").with(ADMIN).param("address", "Via Napoli 2")).andExpect(status().isOk());
        verify(service).update(1L, null, "Via Napoli 2");

        mvc.perform(put("/api/deliveries/1").with(ADMIN).param("status", "lost")).andExpect(status().isBadRequest());
    }

    @Test
    void queriesAndErrors() throws Exception {
        when(service.all()).thenReturn(List.of(new Delivery(), new Delivery()));
        when(service.get(1L)).thenReturn(new Delivery());
        when(service.get(9L)).thenThrow(new RuntimeException("not found"));
        when(service.getDeliveriesByStatus(DeliveryStatus.PENDING)).thenReturn(List.of(new Delivery()));

        mvc.perform(get("/api/deliveries").with(ADMIN)).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/deliveries/1").with(ADMIN)).andExpect(status().isOk());
        mvc.perform(get("/api/deliveries/9").with(ADMIN)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/deliveries/status/pending").with(ADMIN)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/deliveries/status/teleported").with(ADMIN)).andExpect(status().isBadRequest());

        when(service.all()).thenThrow(new RuntimeException("db down"));
        mvc.perform(get("/api/deliveries").with(ADMIN)).andExpect(status().isBadRequest());
    }

    @Test
    void deleteMapsErrorsTo400() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/deliveries/1").with(ADMIN)).andExpect(status().isOk());
        doThrow(new RuntimeException("x")).when(service).delete(2L);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/deliveries/2").with(ADMIN)).andExpect(status().isBadRequest());
    }

    @Test
    void responsesCarryTheServiceResult() throws Exception {
        Delivery d = Delivery.builder().id(4L).status(DeliveryStatus.SHIPPED).address("Via Roma 1").build();
        when(service.get(4L)).thenReturn(d);
        when(service.update(4L, DeliveryStatus.SHIPPED, null)).thenReturn(d);

        mvc.perform(get("/api/deliveries/4").with(ADMIN)).andExpect(jsonPath("$.address").value("Via Roma 1"));
        mvc.perform(put("/api/deliveries/4").with(ADMIN).param("status", "SHIPPED"))
                .andExpect(jsonPath("$.status").value("SHIPPED"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/deliveries/4").with(ADMIN))
                .andExpect(status().isOk()).andExpect(content().string(""));
        verify(service).delete(4L);
    }
}
