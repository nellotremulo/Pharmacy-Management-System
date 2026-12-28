package com.example.pharmacy.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** The security beans, tested without a Spring context. */
class SecurityConfigTest {

    private final SecurityConfig config = new SecurityConfig();

    @Test
    void passwordsAreHashedWithBCrypt() {
        PasswordEncoder encoder = config.passwordEncoder();
        assertInstanceOf(BCryptPasswordEncoder.class, encoder);
        String hash = encoder.encode("s3cret");
        assertNotEquals("s3cret", hash);
        assertTrue(encoder.matches("s3cret", hash));
    }

    @Test
    void authenticationProviderChecksThePasswordAgainstTheUserStore() {
        CustomUserDetailsService users = mock(CustomUserDetailsService.class);
        ReflectionTestUtils.setField(config, "userDetailsService", users);
        String hash = config.passwordEncoder().encode("s3cret");
        when(users.loadUserByUsername("bob")).thenReturn(User.withUsername("bob").password(hash).roles("CUSTOMER").build());

        var provider = config.authenticationProvider();

        Authentication ok = provider.authenticate(new UsernamePasswordAuthenticationToken("bob", "s3cret"));
        assertTrue(ok.isAuthenticated());
        assertEquals("ROLE_CUSTOMER", ok.getAuthorities().iterator().next().getAuthority());
        assertThrows(BadCredentialsException.class,
                () -> provider.authenticate(new UsernamePasswordAuthenticationToken("bob", "wrong")));
    }

    @Test
    void errorHandlersAnswerWithJsonStatusCodes() throws Exception {
        MockHttpServletResponse unauthorized = new MockHttpServletResponse();
        config.restAuthEntryPoint().commence(new MockHttpServletRequest(), unauthorized, new BadCredentialsException("x"));
        assertEquals(401, unauthorized.getStatus());

        MockHttpServletResponse forbidden = new MockHttpServletResponse();
        config.restAccessDeniedHandler().handle(new MockHttpServletRequest(), forbidden, new AccessDeniedException("x"));
        assertEquals(403, forbidden.getStatus());
    }
}
