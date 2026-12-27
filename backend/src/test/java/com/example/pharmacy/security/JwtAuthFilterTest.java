package com.example.pharmacy.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Unit tests of the JWT filter, with a real JwtUtil and a mocked user store. */
@ExtendWith(MockitoExtension.class)
class JwtAuthFilterTest {

    @Mock private CustomUserDetailsService users;
    @Mock private FilterChain chain;
    private final JwtUtil jwtUtil = new JwtUtil();
    private final JwtAuthFilter filter = new JwtAuthFilter();
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(filter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(filter, "userDetailsService", users);
        request = new MockHttpServletRequest();
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Authentication run() throws Exception {
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        verify(chain, atLeastOnce()).doFilter(any(), any()); // the request always continues down the chain
        return SecurityContextHolder.getContext().getAuthentication();
    }

    @Test
    void validBearerTokenAuthenticatesTheUserWithTheirRoles() throws Exception {
        when(users.loadUserByUsername("admin"))
                .thenReturn(User.withUsername("admin").password("x").roles("ADMIN").build());
        request.addHeader("Authorization", "Bearer " + jwtUtil.generateToken("admin", "ADMIN"));

        Authentication auth = run();

        assertEquals("admin", auth.getName());
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")));
    }

    @Test
    void noHeaderOrOtherSchemeLeavesTheRequestAnonymous() throws Exception {
        assertNull(run());
        request = new MockHttpServletRequest(); // OncePerRequestFilter skips a request it already saw
        request.addHeader("Authorization", "Basic YWRtaW46MTIzNDU2");
        assertNull(run());
        verifyNoInteractions(users);
    }

    @Test
    void garbageTokenIsIgnored() throws Exception {
        request.addHeader("Authorization", "Bearer not.a.jwt");
        assertNull(run());
        verifyNoInteractions(users);
    }

    @Test
    void tokenWhoseSubjectDoesNotMatchTheStoredUserIsRejected() throws Exception {
        // e.g. the user store normalises names: the token subject and the stored username differ
        when(users.loadUserByUsername("Admin"))
                .thenReturn(User.withUsername("admin").password("x").roles("ADMIN").build());
        request.addHeader("Authorization", "Bearer " + jwtUtil.generateToken("Admin", "ADMIN"));

        assertNull(run());
    }

    @Test
    void existingAuthenticationIsNotReplaced() throws Exception {
        TestingAuthenticationToken already = new TestingAuthenticationToken("someone", null, "ROLE_CUSTOMER");
        SecurityContextHolder.getContext().setAuthentication(already);
        request.addHeader("Authorization", "Bearer " + jwtUtil.generateToken("admin", "ADMIN"));

        assertSame(already, run());
        verify(users, never()).loadUserByUsername(anyString());
    }
}
