package com.j2ee.tour.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class HeaderCsrfTokenRepositoryTest {
    @Test
    void csrfCookiePersistsForTheRefreshCookieLifetimeAndIsClearedAtTheSamePath() {
        var repository = new HeaderCsrfTokenRepository(true, "Lax");
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        repository.saveToken(repository.generateToken(request), request, response);
        repository.saveToken(null, request, response);

        var cookies = response.getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(cookies.get(0)).contains("Path=/api", "Max-Age=604800", "Secure", "SameSite=Lax");
        assertThat(cookies.get(1)).contains("Path=/api", "Max-Age=0", "Secure", "SameSite=Lax");
    }

    @Test
    void csrfCookieIsPartitionedWhenSameSiteIsNone() {
        var repository = new HeaderCsrfTokenRepository(true, "None");
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        repository.saveToken(repository.generateToken(request), request, response);

        assertThat(response.getHeader(HttpHeaders.SET_COOKIE))
                .contains("SameSite=None", "Partitioned");
    }

    @Test
    void csrfCookieUsesConfiguredRefreshLifetime() {
        var repository = new HeaderCsrfTokenRepository(true, "Strict", Duration.ofHours(2));
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        repository.saveToken(repository.generateToken(request), request, response);
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE))
                .contains("Max-Age=7200", "Path=/api", "Secure", "SameSite=Strict");
    }
}
