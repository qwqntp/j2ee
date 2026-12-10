package com.j2ee.tour.security;

public record AuthPrincipal(
        Long id,
        String username,
        String role,
        Integer status,
        Integer emailVerified,
        Integer tokenVersion
) {
    public AuthPrincipal(Long id, String username, String role) {
        this(id, username, role, 1, 1, 0);
    }

    public AuthPrincipal(Long id, String username, String role,
                         Integer status, Integer emailVerified) {
        this(id, username, role, status, emailVerified, 0);
    }
}
