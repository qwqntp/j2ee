package com.j2ee.tour.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthCookieServiceTest {

    @Test
    void prodProfileRejectsInsecureCookiesAtStartup() {
        MockEnvironment environment = environment("prod");

        assertThatThrownBy(() -> new AuthCookieService(false, "Lax", Duration.ofDays(7),
                Duration.ofMinutes(15), environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cookie-secure");
    }

    @Test
    void prodProfileAllowsSecureCookies() {
        AuthCookieService service = new AuthCookieService(true, "Lax", Duration.ofDays(7),
                Duration.ofMinutes(15), environment("prod"));

        assertThat(service.create("refresh").isSecure()).isTrue();
    }

    @Test
    void nonProdProfileAllowsInsecureCookies() {
        AuthCookieService service = new AuthCookieService(false, "Lax", Duration.ofDays(7),
                Duration.ofMinutes(15), environment("test"));

        assertThat(service.create("refresh").isSecure()).isFalse();
    }

    @Test
    void defaultSameSiteIsLax() {
        AuthCookieService service = new AuthCookieService(false, null, Duration.ofDays(7),
                Duration.ofMinutes(15), environment("test"));

        assertThat(service.create("refresh").getSameSite()).isEqualTo("Lax");
    }

    @Test
    void sameSiteNoneRequiresSecureCookie() {
        MockEnvironment environment = environment("test");

        assertThatThrownBy(() -> new AuthCookieService(false, "None", Duration.ofDays(7),
                Duration.ofMinutes(15), environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cookie-same-site");
    }

    @Test
    void sameSiteNoneWithSecureCookieIsAllowed() {
        AuthCookieService service = new AuthCookieService(true, "None", Duration.ofDays(7),
                Duration.ofMinutes(15), environment("prod"));

        assertThat(service.create("refresh").getSameSite()).isEqualTo("None");
        assertThat(service.createAccess("token").getSameSite()).isEqualTo("None");
        assertThat(service.createAccess("token").isSecure()).isTrue();
    }

    @Test
    void sameSiteNoneCookiesArePartitionedForCrossSiteContexts() {
        AuthCookieService service = new AuthCookieService(true, "None", Duration.ofDays(7),
                Duration.ofMinutes(15), environment("prod"));

        assertThat(service.create("refresh").isPartitioned()).isTrue();
        assertThat(service.createAccess("token").isPartitioned()).isTrue();
    }

    @Test
    void laxCookiesAreNotPartitioned() {
        AuthCookieService service = new AuthCookieService(true, "Lax", Duration.ofDays(7),
                Duration.ofMinutes(15), environment("prod"));

        assertThat(service.create("refresh").isPartitioned()).isFalse();
    }

    private MockEnvironment environment(String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return environment;
    }
}
