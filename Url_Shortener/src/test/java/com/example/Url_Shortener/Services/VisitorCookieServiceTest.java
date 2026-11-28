package com.example.Url_Shortener.Services;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

class VisitorCookieServiceTest {

    private final JwtService jwtService = createJwtService();
    private final VisitorCookieService cookieService =
            new VisitorCookieService("visitor_id", 86400, true, "Lax", "/", jwtService);

    @Test
    void firstVisitCreatesSignedOpaqueIdAndSetsPersistentHttpOnlyCookie() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        VisitorCookieService.VisitorIdentity visitor =
                cookieService.resolveVisitor(new MockHttpServletRequest(), response);

        assertTrue(visitor.id().matches("[A-Za-z0-9_-]{43}"));
        assertTrue(visitor.countVisit());
        String setCookie = response.getHeader("Set-Cookie");
        assertNotNull(setCookie);
        String token = cookieValue(setCookie);
        assertTrue(token.contains("."));
        assertEquals(visitor.id(), jwtService.extractVisitorId(token));
        assertTrue(setCookie.contains("visitor_id=" + token));
        assertTrue(setCookie.contains("Path=/"));
        assertTrue(setCookie.contains("Max-Age=86400"));
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("Secure"));
        assertTrue(setCookie.contains("SameSite=Lax"));
    }

    @Test
    void validCookieReusesVisitorIdAndRenewsExpiration() {
        MockHttpServletResponse initialResponse = new MockHttpServletResponse();
        cookieService.resolveVisitor(new MockHttpServletRequest(), initialResponse);
        String existingToken = cookieValue(initialResponse.getHeader("Set-Cookie"));
        String existingId = jwtService.extractVisitorId(existingToken);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("visitor_id", existingToken));
        MockHttpServletResponse response = new MockHttpServletResponse();

        VisitorCookieService.VisitorIdentity visitor = cookieService.resolveVisitor(request, response);
        assertEquals(existingId, visitor.id());
        assertTrue(visitor.countVisit());
        assertTrue(response.getHeader("Set-Cookie").contains("Max-Age=86400"));
    }

    @Test
    void invalidCookieIsReplacedButNotCountedUntilNextRequest() {
        MockHttpServletRequest invalidCookieRequest = new MockHttpServletRequest();
        invalidCookieRequest.setCookies(new Cookie("visitor_id", "not-a-valid-id"));

        MockHttpServletResponse response = new MockHttpServletResponse();
        VisitorCookieService.VisitorIdentity firstVisit =
                cookieService.resolveVisitor(invalidCookieRequest, response);

        assertFalse(firstVisit.countVisit());
        assertTrue(firstVisit.id().matches("[A-Za-z0-9_-]{43}"));
        String newToken = cookieValue(response.getHeader("Set-Cookie"));

        MockHttpServletRequest nextRequest = new MockHttpServletRequest();
        nextRequest.setCookies(new Cookie("visitor_id", newToken));
        VisitorCookieService.VisitorIdentity nextVisit =
                cookieService.resolveVisitor(nextRequest, new MockHttpServletResponse());
        assertEquals(firstVisit.id(), nextVisit.id());
        assertTrue(nextVisit.countVisit());
    }

    @Test
    void correctlyFormattedButUnsignedCookieIsNotCounted() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("visitor_id", "A".repeat(43)));

        VisitorCookieService.VisitorIdentity visitor =
                cookieService.resolveVisitor(request, new MockHttpServletResponse());

        assertFalse(visitor.countVisit());
        assertNotEquals("A".repeat(43), visitor.id());
    }

    @Test
    void visitorJwtRejectsTamperingAndTokensSignedForOtherPurposes() {
        String visitorToken = jwtService.generateVisitorToken("A".repeat(43), 60);
        String[] parts = visitorToken.split("\\.");
        String tamperedToken = parts[0] + "." + parts[1] + "."
                + (parts[2].charAt(0) == 'a' ? "b" : "a") + parts[2].substring(1);
        String accessToken = jwtService.generateToken("user@example.com", 60_000, "access");

        assertNull(jwtService.extractVisitorId(tamperedToken));
        assertNull(jwtService.extractVisitorId(accessToken));
        assertNull(jwtService.extractVisitorId(jwtService.generateVisitorToken("A".repeat(43), -1)));
    }

    private String cookieValue(String setCookie) {
        assertNotNull(setCookie);
        int valueStart = setCookie.indexOf('=') + 1;
        return setCookie.substring(valueStart, setCookie.indexOf(';'));
    }

    private static JwtService createJwtService() {
        JwtService service = new JwtService();
        try {
            Field secret = JwtService.class.getDeclaredField("secret");
            secret.setAccessible(true);
            secret.set(service, "unit-test-secret-with-more-than-32-bytes");
            Field visitorSecret = JwtService.class.getDeclaredField("visitorCookieSecret");
            visitorSecret.setAccessible(true);
            visitorSecret.set(service, "unit-test-visitor-secret-more-than-32-bytes");
            return service;
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
