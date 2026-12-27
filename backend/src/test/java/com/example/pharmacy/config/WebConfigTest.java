package com.example.pharmacy.config;

import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WebConfigTest {

    @Test
    @SuppressWarnings("unchecked")
    void corsIsOpenToEveryOrigin() throws Exception {
        CorsRegistry registry = new CorsRegistry();
        new WebConfig().corsConfigurer().addCorsMappings(registry);

        Method getter = CorsRegistry.class.getDeclaredMethod("getCorsConfigurations");
        getter.setAccessible(true);
        Map<String, CorsConfiguration> configs = (Map<String, CorsConfiguration>) getter.invoke(registry);

        CorsConfiguration all = configs.get("/**");
        assertNotNull(all);
        // Documents the current (permissive) policy, reviewed in the security lab.
        assertEquals(List.of("*"), all.getAllowedOrigins());
        assertTrue(all.getAllowedMethods().containsAll(List.of("GET", "POST", "PUT", "DELETE")));
    }
}
