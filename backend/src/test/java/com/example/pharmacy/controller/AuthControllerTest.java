package com.example.pharmacy.controller;

import com.example.pharmacy.entity.Role;
import com.example.pharmacy.entity.User;
import com.example.pharmacy.repository.UserRepository;
import com.example.pharmacy.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
class AuthControllerTest extends WebLayerTestSupport {

    @Autowired private MockMvc mvc;
    @Autowired private PasswordEncoder encoder;
    @Autowired private JwtUtil jwtUtil;
    @MockBean private UserRepository userRepo;
    @MockBean private AuthenticationManager authManager;

    private static final String LOGIN = "{\"username\":\"bob\",\"password\":\"s3cret\"}";

    private User bob() {
        return User.builder().id(5L).username("bob").password(encoder.encode("s3cret")).role(Role.CUSTOMER).build();
    }

    @Test
    void validLoginReturnsAJwtForTheUserAndRole() throws Exception {
        when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob()));

        MvcResult res = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andReturn();

        String token = com.jayway.jsonpath.JsonPath.read(res.getResponse().getContentAsString(), "$.token");
        assertEquals("bob", jwtUtil.extractUsername(token));
    }

    @Test
    void wrongPasswordIsUnauthorized() throws Exception {
        when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob()));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"bob\",\"password\":\"nope\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(authManager);
    }

    @Test
    void unknownUserIsUnauthorized() throws Exception {
        when(userRepo.findByUsername("ghost")).thenReturn(Optional.empty());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ghost\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticationManagerFailureIsUnauthorized() throws Exception {
        when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob()));
        when(authManager.authenticate(any())).thenThrow(new BadCredentialsException("locked"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registrationCreatesACustomerWithAnEncodedPassword() throws Exception {
        when(userRepo.existsByUsername("bob")).thenReturn(false);
        when(userRepo.existsByEmail("bob@example.com")).thenReturn(false);

        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"bob\",\"email\":\"bob@example.com\",\"password\":\"s3cret\"}"))
                .andExpect(status().isOk());

        verify(userRepo).save(argThat(u -> u.getRole() == Role.CUSTOMER
                && !u.getPassword().equals("s3cret") && encoder.matches("s3cret", u.getPassword())));
    }

    @Test
    void duplicateUsernameOrEmailIsRejected() throws Exception {
        when(userRepo.existsByUsername("bob")).thenReturn(true);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"bob\",\"email\":\"x@example.com\",\"password\":\"p\"}"))
                .andExpect(status().isBadRequest());

        when(userRepo.existsByUsername("eve")).thenReturn(false);
        when(userRepo.existsByEmail("bob@example.com")).thenReturn(true);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"eve\",\"email\":\"bob@example.com\",\"password\":\"p\"}"))
                .andExpect(status().isBadRequest());
        verify(userRepo, never()).save(any());
    }

    @Test
    void debugEndpointsCurrentBehaviour() throws Exception {
        // Characterisation of two endpoints listed in AccessControlFindingsTest.
        when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob()));
        when(userRepo.findByUsername("ghost")).thenReturn(Optional.empty());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/test-user/bob"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Role: CUSTOMER")));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/test-user/ghost"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("not found")));

        when(userRepo.findByUsername("admin")).thenReturn(Optional.of(bob()));
        mvc.perform(post("/api/auth/create-admin")).andExpect(status().isOk());
        verify(userRepo).save(argThat(u -> u.getRole() == Role.ADMIN && encoder.matches("123456", u.getPassword())));
    }

    @Test
    void registrationAndAdminResetConfirmInTheBody() throws Exception {
        when(userRepo.existsByUsername("bob")).thenReturn(false);
        when(userRepo.existsByEmail("bob@example.com")).thenReturn(false);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"bob\",\"email\":\"bob@example.com\",\"password\":\"s3cret\"}"))
                .andExpect(content().string("Registered"));

        User old = bob();
        when(userRepo.findByUsername("admin")).thenReturn(Optional.of(old));
        mvc.perform(post("/api/auth/create-admin"))
                .andExpect(content().string(org.hamcrest.Matchers.startsWith("Admin user created successfully")));
        verify(userRepo).delete(old); // the old admin is replaced
    }
}
