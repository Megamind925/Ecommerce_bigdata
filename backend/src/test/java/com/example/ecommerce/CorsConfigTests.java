package com.example.ecommerce;

import com.example.ecommerce.config.CorsConfig;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CorsConfigTests {
    private static final class ExposedRegistry extends CorsRegistry {
        Map<String, CorsConfiguration> configurations() { return getCorsConfigurations(); }
    }

    @Test void patchIsAllowedForOrderStatusAndUserLocking() {
        CorsConfig config = new CorsConfig();
        ReflectionTestUtils.setField(config, "allowedOrigins", new String[]{"https://shop.example.com"});
        ExposedRegistry registry = new ExposedRegistry();
        config.addCorsMappings(registry);

        CorsConfiguration api = registry.configurations().get("/api/**");
        assertNotNull(api.checkHttpMethod(HttpMethod.PATCH));
        assertNotNull(api.checkOrigin("https://shop.example.com"));
    }
}
