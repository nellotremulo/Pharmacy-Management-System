package com.example.pharmacy.controller;

import com.example.pharmacy.security.CustomUserDetailsService;
import com.example.pharmacy.security.JwtUtil;
import com.example.pharmacy.security.SecurityConfig;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

/**
 * Shared set-up for @WebMvcTest slices: the real SecurityConfig, JWT filter
 * and JwtUtil are loaded, so the tests exercise the real access rules.
 */
@Import({SecurityConfig.class, JwtUtil.class})
abstract class WebLayerTestSupport {

    @MockBean
    protected CustomUserDetailsService userDetailsService;
}
