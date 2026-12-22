package com.parkflow.api.auth;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

class AdminKeyInterceptorTest {
    private static final String ADMIN_KEY = "test-admin-key";
    private static final String ADMIN_AUTH = "Bearer " + ADMIN_KEY;
    private AdminKeyInterceptor interceptor;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private final Object handler = new Object();

    @BeforeEach
    void setUp() {
        interceptor = new AdminKeyInterceptor(ADMIN_KEY);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    private void configureRequest(String method, String pattern, String authorization) {
        request.setMethod(method);
        if (pattern != null) {
            request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, pattern);
        }
        if (authorization != null) {
            request.addHeader(HttpHeaders.AUTHORIZATION, authorization);
        }
    }

    private void assertUnauthorized() throws Exception {
        assertEquals(401, response.getStatus());
        assertEquals("Bearer", response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertEquals("no-store", response.getHeader(HttpHeaders.CACHE_CONTROL));
        assertTrue(response.getContentAsString().contains("\"ADMIN_KEY_INVALID\""));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t", "\n"})
    void constructor_whenAdminKeyIsInvalid_throwsException(String adminKey) {
        assertThrows(IllegalArgumentException.class, () -> new AdminKeyInterceptor(adminKey));
    }

    @Test
    void constructor_whenAdminKeyIsValid_createsInterceptor() {
        assertDoesNotThrow(() -> new AdminKeyInterceptor(ADMIN_KEY));
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /lots/{lotId}/space/summary",
        "GET, /lots/{lotId}/parking_sessions/{sessionId}",
        "GET, /lots/{lotId}/parking_sessions",
        "POST, /lots/{lotId}/parking_sessions",
        "POST, /lots/{lotId}/parking_sessions/exit"
    })
    void preHandle_whenEndpointIsPublic_allowsWithoutKey(String method, String pattern) throws Exception {
        configureRequest(method, pattern, null);
        assertTrue(interceptor.preHandle(request, response, handler));
        assertEquals(200, response.getStatus());
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void preHandle_whenPublicEndpointHasInvalidKey_stillAllowsRequest() throws Exception {
        configureRequest("GET", "/lots/{lotId}/space/summary", "Bearer wrong-key");
        assertTrue(interceptor.preHandle(request, response, handler));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bearer test-admin-key", "bearer test-admin-key", "BEARER test-admin-key"})
    void preHandle_whenAdminKeyIsValid_allowsRequest(String authorization) throws Exception {
        configureRequest("GET", "/admin/auth/verify", authorization);
        assertTrue(interceptor.preHandle(request, response, handler));
        assertEquals("no-store", response.getHeader(HttpHeaders.CACHE_CONTROL));
        assertNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        " ", "Bearer", "Bearer ", "Bearer wrong-key", "Bearer TEST-ADMIN-KEY",
        "Bearer test-admin-key-extra", "Bearer  test-admin-key", "Bearer test-admin-key ",
        "Basic test-admin-key", "test-admin-key"
    })
    void preHandle_whenAdminKeyIsInvalid_rejectsRequest(String authorization) throws Exception {
        configureRequest("GET", "/admin/auth/verify", authorization);
        assertFalse(interceptor.preHandle(request, response, handler));
        assertUnauthorized();
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /admin/auth/verify",
        "GET, /lots/{lotId}/floors",
        "GET, /lots/{lotId}/floors/{floorNumber}/spaces",
        "PATCH, /lots/{lotId}/parking_sessions/{sessionId}",
        "POST, /lots/{lotId}/parking_sessions/{sessionId}/reallocate",
        "DELETE, /lots/{lotId}/parking_sessions/{sessionId}"
    })
    void preHandle_whenEndpointIsProtected_rejectsWithoutKey(String method, String pattern) throws Exception {
        configureRequest(method, pattern, null);
        assertFalse(interceptor.preHandle(request, response, handler));
        assertUnauthorized();
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /admin/auth/verify",
        "GET, /lots/{lotId}/floors",
        "GET, /lots/{lotId}/floors/{floorNumber}/spaces",
        "PATCH, /lots/{lotId}/parking_sessions/{sessionId}",
        "POST, /lots/{lotId}/parking_sessions/{sessionId}/reallocate",
        "DELETE, /lots/{lotId}/parking_sessions/{sessionId}"
    })
    void preHandle_whenEndpointIsProtected_allowsValidKey(String method, String pattern) throws Exception {
        configureRequest(method, pattern, ADMIN_AUTH);
        assertTrue(interceptor.preHandle(request, response, handler));
        assertEquals("no-store", response.getHeader(HttpHeaders.CACHE_CONTROL));
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /lots/{lotId}/new_feature",
        "POST, /lots/{lotId}/new_feature",
        "GET, /admin/new_feature",
        "DELETE, /admin/new_feature",
        "PUT, /lots/{lotId}/parking_sessions",
        "DELETE, /lots/{lotId}/parking_sessions"
    })
    void preHandle_whenEndpointIsNotAllowlisted_requiresAuthentication(String method, String pattern) throws Exception {
        configureRequest(method, pattern, null);
        assertFalse(interceptor.preHandle(request, response, handler));
        assertUnauthorized();
    }

    @Test
    void preHandle_whenMatchingPatternIsMissing_rejectsWithoutKey() throws Exception {
        configureRequest("GET", null, null);
        assertFalse(interceptor.preHandle(request, response, handler));
        assertUnauthorized();
    }

    @Test
    void preHandle_whenMatchingPatternIsMissing_allowsValidKey() throws Exception {
        configureRequest("GET", null, ADMIN_AUTH);
        assertTrue(interceptor.preHandle(request, response, handler));
    }

    @Test
    void preHandle_whenAuthenticationFails_doesNotExposeCredentials() throws Exception {
        String invalidKey = "incorrect-secret-value";
        configureRequest("GET", "/admin/auth/verify", "Bearer " + invalidKey);
        assertFalse(interceptor.preHandle(request, response, handler));
        String body = response.getContentAsString();
        assertFalse(body.contains(ADMIN_KEY));
        assertFalse(body.contains(invalidKey));
        assertUnauthorized();
    }
}
