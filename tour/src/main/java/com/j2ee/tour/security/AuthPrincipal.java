package com.j2ee.tour.security;

public record AuthPrincipal(
        Long id,
        String username,
        String role,
        Integer status,
        Integer emailVerified
) {
    public AuthPrincipal(Long id, String username, String role) {
        this(id, username, role, 1, 1);
    }
}
