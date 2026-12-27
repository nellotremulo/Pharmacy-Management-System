package com.example.pharmacy.controller;

import com.example.pharmacy.entity.Role;
import com.example.pharmacy.entity.Sale;
import com.example.pharmacy.entity.SaleStatus;
import com.example.pharmacy.entity.User;
import com.example.pharmacy.repository.UserRepository;
import com.example.pharmacy.security.JwtUtil;
import com.example.pharmacy.service.DeliveryService;
import com.example.pharmacy.service.SaleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(SaleController.class)
class SaleControllerTest extends WebLayerTestSupport {

    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwtUtil;
    @MockBean private SaleService saleService;
    @MockBean private DeliveryService deliveryService;
    @MockBean private UserRepository userRepository;

    private static User customer() {
        return User.builder().id(5L).username("bob").password("x").role(Role.CUSTOMER).build();
    }

    @Test
    void anonymousCannotListSales() throws Exception {
        mvc.perform(get("/api/sales")).andExpect(status().isUnauthorized());
        verifyNoInteractions(saleService);
    }

    @Test
    void customerCannotListAllSales() throws Exception {
        mvc.perform(get("/api/sales").with(user("bob").roles("CUSTOMER"))).andExpect(status().isForbidden());
    }

    @Test
    void realJwtOfAnAdminIsAccepted() throws Exception {
        when(userDetailsService.loadUserByUsername("admin")).thenReturn(
                org.springframework.security.core.userdetails.User.withUsername("admin").password("x").roles("ADMIN").build());
        when(saleService.getAllSales()).thenReturn(List.of(new Sale()));

        mvc.perform(get("/api/sales").header("Authorization", "Bearer " + jwtUtil.generateToken("admin", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void invalidJwtIsTreatedAsAnonymous() throws Exception {
        mvc.perform(get("/api/sales").header("Authorization", "Bearer not.a.token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerCreatesASaleForThemselves() throws Exception {
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(customer()));
        when(saleService.createSale(eq(5L), eq(List.of(1L)), eq(List.of(2))))
                .thenReturn(Sale.builder().id(10L).totalAmount(new BigDecimal("5.00")).status(SaleStatus.PENDING).build());

        mvc.perform(post("/api/sales").with(user("bob").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"medicineIds\":[1],\"quantities\":[2]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.totalAmount").value(5.00));
    }

    @Test
    void malformedSaleRequestIsRejected() throws Exception {
        mvc.perform(post("/api/sales").with(user("bob").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"medicineIds\":[1,2],\"quantities\":[2]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(saleService);
    }

    @Test
    void negativeQuantityIsRejected() throws Exception {
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(customer()));
        when(saleService.createSale(anyLong(), anyList(), anyList()))
                .thenThrow(new IllegalArgumentException("Quantity must be a positive number"));

        mvc.perform(post("/api/sales").with(user("bob").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"medicineIds\":[1],\"quantities\":[-5]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void statusUpdateValidatesTheStatus() throws Exception {
        when(saleService.updateSaleStatus(1L, SaleStatus.COMPLETED)).thenReturn(new Sale());

        mvc.perform(put("/api/sales/1").param("status", "completed").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
        mvc.perform(put("/api/sales/1").param("status", "teleported").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownSaleIsNotFound() throws Exception {
        when(saleService.getSaleById(99L)).thenThrow(new RuntimeException("Sale not found"));
        mvc.perform(get("/api/sales/99").with(user("admin").roles("ADMIN"))).andExpect(status().isNotFound());
    }

    @Test
    void onlyAdminsCancelSales() throws Exception {
        mvc.perform(delete("/api/sales/1").with(user("bob").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/sales/1").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        verify(saleService).cancelSale(1L);
    }
}
