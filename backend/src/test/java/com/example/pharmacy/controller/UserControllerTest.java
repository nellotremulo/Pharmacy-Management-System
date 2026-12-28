package com.example.pharmacy.controller;

import com.example.pharmacy.entity.Role;
import com.example.pharmacy.entity.User;
import com.example.pharmacy.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(UserController.class)
class UserControllerTest extends WebLayerTestSupport {

    @Autowired private MockMvc mvc;
    @MockBean private UserService service;

    private static final String BODY = "{\"username\":\"eve\",\"email\":\"eve@example.com\",\"password\":\"p\",\"role\":\"CUSTOMER\"}";

    private static User eve() {
        return User.builder().id(3L).username("eve").email("eve@example.com").role(Role.CUSTOMER).build();
    }

    @Test
    void userManagementIsAdminOnly() throws Exception {
        mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users").with(user("bob").roles("CUSTOMER"))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void adminListsAndReadsUsers() throws Exception {
        when(service.all()).thenReturn(List.of(eve()));
        when(service.find(3L)).thenReturn(Optional.of(eve()));

        mvc.perform(get("/api/users").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].username").value("eve"));
        mvc.perform(get("/api/users/3").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("eve@example.com"));
    }

    @Test
    void createAndUpdatePassTheFieldsAndMapErrorsTo400() throws Exception {
        when(service.create("eve", "eve@example.com", "p", Role.CUSTOMER)).thenReturn(eve());
        mvc.perform(post("/api/users").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(3));

        when(service.update(eq(3L), any(), any(), any(), any())).thenThrow(new RuntimeException("Email already exists"));
        mvc.perform(put("/api/users/3").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest());

        when(service.create(any(), any(), any(), any())).thenThrow(new RuntimeException("dup"));
        mvc.perform(post("/api/users").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateReturnsTheUpdatedUser() throws Exception {
        when(service.update(3L, "eve", "eve@example.com", "p", Role.CUSTOMER)).thenReturn(eve());
        mvc.perform(put("/api/users/3").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
    }

    @Test
    void deleteReportsErrors() throws Exception {
        mvc.perform(delete("/api/users/3").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        doThrow(new RuntimeException("User not found")).when(service).delete(9L);
        mvc.perform(delete("/api/users/9").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(content().string("Error: User not found"));
    }

    @Test
    void responsesCarryTheServiceResult() throws Exception {
        when(service.update(3L, "eve", "eve@example.com", "p", Role.CUSTOMER)).thenReturn(eve());
        mvc.perform(put("/api/users/3").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(jsonPath("$.username").value("eve"));
        mvc.perform(delete("/api/users/3").with(user("admin").roles("ADMIN")))
                .andExpect(content().string("User deleted successfully"));
        verify(service).delete(3L);
    }
}
