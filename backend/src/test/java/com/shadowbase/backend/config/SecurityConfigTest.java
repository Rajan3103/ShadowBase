package com.shadowbase.backend.config;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import org.junit.jupiter.api.Test;

class SecurityConfigTest {

    @Test
    void testSecurityConfigBeanInstantiation() {
        SecurityConfig config = new SecurityConfig();
        assertNotNull(config);
    }
}
