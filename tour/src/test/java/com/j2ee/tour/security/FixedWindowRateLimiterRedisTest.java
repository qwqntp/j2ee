package com.j2ee.tour.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FixedWindowRateLimiterRedisTest {

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-10-26T00:00:30Z"), ZoneOffset.UTC);

    private StringRedisTemplate redis;
    private FixedWindowRateLimiter limiter;

    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        limiter = new FixedWindowRateLimiter(CLOCK);
        limiter.setRedisTemplate(redis);
    }

    @Test
    void sharedCounterEnforcesLimitAcrossInstances() {
        when(redis.<Long>execute(any(RedisScript.class), anyList()))
                .thenReturn(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L);
        FixedWindowRateLimiter secondInstance = new FixedWindowRateLimiter(CLOCK);
        secondInstance.setRedisTemplate(redis);

        for (int i = 0; i < 10; i++) {
            assertThat(limiter.acquire("ip|login", 10)).isZero();
        }
        assertThat(secondInstance.acquire("ip|login", 10)).isPositive();
    }

    @Test
    void keysAreNamespacedAndSeparatePerBucket() {
        when(redis.<Long>execute(any(RedisScript.class), anyList())).thenReturn(1L);

        limiter.acquire("ip1|login", 10);
        limiter.acquire("ip2|login", 10);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> keys = ArgumentCaptor.forClass(List.class);
        verify(redis, times(2)).execute(any(RedisScript.class), keys.capture());
        assertThat(keys.getAllValues().get(0).get(0)).startsWith("tour:ratelimit:");
        assertThat(keys.getAllValues().get(0).get(0))
                .isNotEqualTo(keys.getAllValues().get(1).get(0));
    }

    @Test
    void fallsBackToInMemoryWhenRedisFails() {
        when(redis.<Long>execute(any(RedisScript.class), anyList()))
                .thenThrow(new RuntimeException("redis down"));

        for (int i = 0; i < 10; i++) {
            assertThat(limiter.acquire("ip|login", 10)).isZero();
        }
        assertThat(limiter.acquire("ip|login", 10)).isPositive();
    }
}
