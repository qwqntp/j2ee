package com.j2ee.tour.common;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class OpenApiConfigTest {

    private static Properties applicationProperties() throws IOException {
        Properties properties = new Properties();
        try (InputStream in = OpenApiConfigTest.class.getResourceAsStream("/application.properties")) {
            assertThat(in).as("application.properties on the test classpath").isNotNull();
            properties.load(in);
        }
        return properties;
    }

    @Test
    void swaggerAndApiDocsRemainEnabledByDefaultAndAreOptOutForProduction() throws IOException {
        Properties properties = applicationProperties();

        assertThat(properties.getProperty("springdoc.api-docs.enabled"))
                .isEqualTo("${APP_SWAGGER_ENABLED:true}");
        assertThat(properties.getProperty("springdoc.swagger-ui.enabled"))
                .isEqualTo("${APP_SWAGGER_ENABLED:true}");
    }
}
