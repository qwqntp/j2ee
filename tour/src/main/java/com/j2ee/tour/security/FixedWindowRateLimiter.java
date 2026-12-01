package com.j2ee.tour.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class FixedWindowRateLimiter {

    private static final int MAX_KEYS = 10_000;
    private static final String KEY_PREFIX = "tour:ratelimit:";
    private static final RedisScript<Long> INCREMENT = new DefaultRedisScript<>(
            "local count = redis.call('INCR', KEYS[1])\n"
                    + "if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end\n"
                    + "return count", Long.class);

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;
    // Optional: tests and SPRING_CACHE_TYPE=none runs keep the Clock-only constructor.
    private StringRedisTemplate redis;

    public FixedWindowRateLimiter(Clock clock) {
        this.clock = clock;
    }

    @Autowired(required = false)
    public void setRedisTemplate(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * @return 0 when the request is allowed, otherwise the Retry-After seconds.
     */
    public long acquire(String key, int limit) {
        long second = clock.instant().getEpochSecond();
        long minute = second / 60;
        if (redis != null) {
            try {
                Long count = redis.execute(INCREMENT,
                        List.of(KEY_PREFIX + minute + ":" + key));
                if (count != null && count <= limit) {
                    return 0;
                }
                return 60 - (second % 60);
            } catch (RuntimeException unavailable) {
                // Redis is optional; fall back to this instance's window.
            }
        }
        Window window = windows.compute(key, (ignored, current) ->
                current == null || current.minute() != minute
                        ? new Window(minute, 1)
                        : new Window(minute, current.count() + 1));

        if (windows.size() > MAX_KEYS) {
            windows.entrySet().removeIf(entry -> entry.getValue().minute() < minute);
        }

        if (window.count() <= limit) {
            return 0;
        }
        return 60 - (second % 60);
    }

    private record Window(long minute, int count) {
    }
}
