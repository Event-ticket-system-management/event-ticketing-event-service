package com.eventticketing.eventservice.security;

import io.jsonwebtoken.Jwts;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtAuthenticationFilterTest {

    private SecretKey key;
    private JwtAuthenticationFilter filter;

    private final String userId = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {

        SecurityContextHolder.clearContext();

        key = Jwts.SIG.HS256.key().build();

        String secret = Base64.getEncoder()
                .encodeToString(key.getEncoded());

        JwtProvider jwtProvider = new JwtProvider(secret);

        filter = new JwtAuthenticationFilter(jwtProvider);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldAuthenticateValidBearerToken() throws Exception {

        String token = createToken(
                key,
                userId,
                List.of("ROLE_ORGANIZER", "invalid-role"),
                Instant.now().plusSeconds(300)
        );

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.addHeader("Authorization", "Bearer " + token);

        MockHttpServletResponse response =
                new MockHttpServletResponse();

        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        Authentication authentication =
                SecurityContextHolder.getContext()
                        .getAuthentication();

        assertNotNull(authentication);
        assertTrue(authentication.isAuthenticated());
        assertEquals(userId, authentication.getName());

        assertEquals(
                List.of("ROLE_ORGANIZER"),
                authentication.getAuthorities()
                        .stream()
                        .map(GrantedAuthority::getAuthority)
                        .toList()
        );

        assertSame(request, chain.getRequest());
    }

    @Test
    void shouldContinueWithoutAuthorizationHeader() throws Exception {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        MockHttpServletResponse response =
                new MockHttpServletResponse();

        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNull(
                SecurityContextHolder.getContext()
                        .getAuthentication()
        );

        assertSame(request, chain.getRequest());
    }

    @Test
    void shouldNotAuthenticateUsingCookie() throws Exception {

        String token = createToken(
                key,
                userId,
                List.of("ROLE_ORGANIZER"),
                Instant.now().plusSeconds(300)
        );

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.setCookies(new Cookie("jwt", token));

        MockHttpServletResponse response =
                new MockHttpServletResponse();

        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNull(
                SecurityContextHolder.getContext()
                        .getAuthentication()
        );

        assertSame(request, chain.getRequest());
    }

    @Test
    void shouldRejectInvalidAuthorizationHeader() throws Exception {

        assertRejected("Basic invalid-credentials");
    }

    @Test
    void shouldRejectInvalidSignature() throws Exception {

        SecretKey differentKey =
                Jwts.SIG.HS256.key().build();

        String token = createToken(
                differentKey,
                userId,
                List.of("ROLE_ORGANIZER"),
                Instant.now().plusSeconds(300)
        );

        assertRejected("Bearer " + token);
    }

    @Test
    void shouldRejectExpiredToken() throws Exception {

        String token = createToken(
                key,
                userId,
                List.of("ROLE_ORGANIZER"),
                Instant.now().minusSeconds(60)
        );

        assertRejected("Bearer " + token);
    }

    @Test
    void shouldRejectInvalidUserId() throws Exception {

        String token = createToken(
                key,
                "invalid-uuid",
                List.of("ROLE_ORGANIZER"),
                Instant.now().plusSeconds(300)
        );

        assertRejected("Bearer " + token);
    }

    @Test
    void shouldRejectMissingSubject() throws Exception {

        String token = Jwts.builder()
                .claim("roles", List.of("ROLE_ORGANIZER"))
                .expiration(
                        Date.from(Instant.now().plusSeconds(300))
                )
                .signWith(key)
                .compact();

        assertRejected("Bearer " + token);
    }

    @Test
    void shouldNotGrantAuthoritiesWhenRolesAreMissing()
            throws Exception {

        String token = Jwts.builder()
                .subject(userId)
                .expiration(
                        Date.from(Instant.now().plusSeconds(300))
                )
                .signWith(key)
                .compact();

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.addHeader("Authorization", "Bearer " + token);

        MockHttpServletResponse response =
                new MockHttpServletResponse();

        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        Authentication authentication =
                SecurityContextHolder.getContext()
                        .getAuthentication();

        assertNotNull(authentication);
        assertTrue(authentication.getAuthorities().isEmpty());
        assertSame(request, chain.getRequest());
    }

    private String createToken(
            SecretKey signingKey,
            String subject,
            List<String> roles,
            Instant expiration
    ) {

        return Jwts.builder()
                .subject(subject)
                .claim("roles", roles)
                .expiration(Date.from(expiration))
                .signWith(signingKey)
                .compact();
    }

    private void assertRejected(String authorizationHeader)
            throws Exception {

        MockHttpServletRequest request =
                new MockHttpServletRequest();

        request.addHeader(
                "Authorization",
                authorizationHeader
        );

        MockHttpServletResponse response =
                new MockHttpServletResponse();

        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());

        assertNull(
                SecurityContextHolder.getContext()
                        .getAuthentication()
        );

        assertNull(chain.getRequest());
    }
}