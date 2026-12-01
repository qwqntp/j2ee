package com.j2ee.tour.common;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class SwaggerDisabledPropertiesTest {

    @Test
    void springdocEndpointsFollowTheSwaggerFlag() throws Exception {
        String properties;
        try (InputStream stream = getClass().getClassLoader()
                .getResourceAsStream("application.properties")) {
            assertThat(stream).isNotNull();
            properties = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertThat(properties).contains("springdoc.api-docs.enabled=${SWAGGER_ENABLED:false}");
        assertThat(properties).contains("springdoc.swagger-ui.enabled=${SWAGGER_ENABLED:false}");
    }
}
