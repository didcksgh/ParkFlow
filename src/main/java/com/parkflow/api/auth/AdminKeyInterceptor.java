package com.parkflow.api.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class AdminKeyInterceptor implements HandlerInterceptor {
    private static final String BEARER_PREFIX = "Bearer ";
    private static final Set<String> PUBLIC_ENDPOINTS = Set.of(
        "GET /lots/{lotId}/space/summary",
        "GET /lots/{lotId}/parking_sessions/{sessionId}",
        "GET /lots/{lotId}/parking_sessions",
        "POST /lots/{lotId}/parking_sessions",
        "POST /lots/{lotId}/parking_sessions/exit"
    );

    private final byte[] adminKey;

    public AdminKeyInterceptor(String adminKey) {
        if(adminKey == null || adminKey.isBlank()) {
            throw new IllegalArgumentException(
                "Admin key must not be null or blank."
            );
        }
        this.adminKey = adminKey.getBytes(StandardCharsets.UTF_8);
    }
    
    private boolean isPublicEndpoint(HttpServletRequest request) {
        Object pattern = request.getAttribute(
            HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE
        );

        if(pattern == null) {
            return false;
        }

        String endpoint = request.getMethod() + " " + pattern;

        return PUBLIC_ENDPOINTS.contains(endpoint);
    }

    private boolean isAuthorized(String authorization) {
        if(authorization == null
            || !authorization.regionMatches(
                true, 
                0, 
                BEARER_PREFIX,
                0,
                BEARER_PREFIX.length()
            )
        ) {
            return false;
        }

        String suppliedKey = authorization
            .substring(BEARER_PREFIX.length());

        if(suppliedKey.isBlank()) {
            return false;
        }

        return MessageDigest.isEqual(
            adminKey, 
            suppliedKey.getBytes(StandardCharsets.UTF_8)
        );
    }

     @Override
    public boolean preHandle(
        HttpServletRequest request,
        HttpServletResponse response,
        Object handler
    ) throws Exception {
        if(isPublicEndpoint(request)) {
            return true;
        }

        response.setHeader(
            HttpHeaders.CACHE_CONTROL,
            "no-store"
        );

        String authorization =
            request.getHeader(HttpHeaders.AUTHORIZATION);

        if (isAuthorized(authorization)) {
            return true;
        }

        response.setStatus(
            HttpServletResponse.SC_UNAUTHORIZED
        );

        response.setHeader(
            HttpHeaders.WWW_AUTHENTICATE,
            "Bearer"
        );

        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        response.getWriter().write("""
            {
                "error_code": "ADMIN_KEY_INVALID",
                "msg": "Invalid or missing admin key."
            }
            """);

        return false;
    }
}
