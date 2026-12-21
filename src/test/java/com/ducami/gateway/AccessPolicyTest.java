package com.ducami.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ducami.common.security.jwt.JwtSession;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.ReactiveHashOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import reactor.core.publisher.Mono;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccessPolicyTest {
    private static HttpServer upstream;

    @LocalServerPort int port;
    @MockitoBean ReactiveJwtDecoder decoder;
    @MockitoBean ReactiveStringRedisTemplate redis;
    private final ReactiveHashOperations<String, String, String> sessions = mock();

    @BeforeEach
    void setUp() {
        when(redis.<String, String>opsForHash()).thenReturn(sessions);
    }

    final HttpClient client = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void registerUpstream(DynamicPropertyRegistry properties) throws IOException {
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext(
                "/api/v1/auth/",
                exchange -> {
                    try (exchange) {
                        exchange.sendResponseHeaders(204, -1);
                    }
                });
        upstream.createContext(
                "/api/v1/problems",
                exchange -> {
                    try (exchange) {
                        exchange.sendResponseHeaders(204, -1);
                    }
                });
        upstream.start();
        String url = "http://127.0.0.1:" + upstream.getAddress().getPort();
        properties.add("PROBLEM_SERVICE_URL", () -> url);
        properties.add("AUTH_SERVICE_URL", () -> url);
    }

    @AfterAll
    static void stopUpstream() {
        if (upstream != null) {
            upstream.stop(0);
        }
    }

    HttpRequest.Builder at(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/" + path));
    }

    HttpResponse<String> send(HttpRequest.Builder r) throws Exception {
        return client.send(r.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void protectedPaths_requireAuthentication() throws Exception {
        for (String path : java.util.List.of("users/me", "auth/logout", "submissions")) {
            var res = send(at(path).POST(HttpRequest.BodyPublishers.noBody()));
            assertThat(res.statusCode()).isEqualTo(401);
            assertThat(res.body()).contains("UNAUTHORIZED");
            assertThat(res.headers().firstValue("WWW-Authenticate")).contains("Bearer");
        }
    }

    @Test
    void authRoutes_onlyListedPostRequestsArePublic() throws Exception {
        for (String path :
                List.of(
                        "sign-up",
                        "sign-in",
                        "availability",
                        "email-codes",
                        "email-codes/verify",
                        "refresh",
                        "login-id-recovery",
                        "password-reset-requests",
                        "password-resets")) {
            assertThat(
                            send(at("auth/" + path).POST(HttpRequest.BodyPublishers.noBody()))
                                    .statusCode())
                    .as("POST /auth/%s", path)
                    .isEqualTo(204);
            assertThat(send(at("auth/" + path).GET()).statusCode())
                    .as("GET /auth/%s", path)
                    .isEqualTo(401);
        }
        assertThat(send(at("auth/unknown").POST(HttpRequest.BodyPublishers.noBody())).statusCode())
                .isEqualTo(401);
    }

    @Test
    void adminRoleRequiredForAdminPathsAndProblemWrites() throws Exception {
        allowToken("member-token", "MEMBER");
        allowToken("admin-token", "ADMIN");

        assertThat(
                        send(at("admin/policy-test")
                                        .GET()
                                        .header("Authorization", "Bearer member-token"))
                                .statusCode())
                .isEqualTo(403);
        assertThat(
                        send(at("problems")
                                        .POST(HttpRequest.BodyPublishers.noBody())
                                        .header("Authorization", "Bearer admin-token"))
                                .statusCode())
                .isEqualTo(204);
        assertThat(send(at("problems/private/stats").GET()).statusCode()).isEqualTo(401);
    }

    @Test
    void problemWrite_memberRole_returnsForbidden() throws Exception {
        allowToken("member-token", "MEMBER");
        for (String method : List.of("POST", "PUT", "PATCH", "DELETE")) {
            var res =
                    send(
                            at("problems")
                                    .method(method, HttpRequest.BodyPublishers.noBody())
                                    .header("Authorization", "Bearer member-token"));
            assertThat(res.statusCode()).isEqualTo(403);
            assertThat(res.body()).contains("FORBIDDEN");
        }
    }

    @Test
    void problemListAndDetails_allowPublicReads() throws Exception {
        assertThat(send(at("problems").GET()).statusCode()).isEqualTo(204);
        assertThat(send(at("problems/" + UUID.randomUUID()).GET()).statusCode()).isEqualTo(204);
    }

    @Test
    void problemRead_inactiveSession_returnsUnauthorized() throws Exception {
        allowToken("inactive-token", "MEMBER");
        when(sessions.get(eq(JwtSession.key(1)), anyString())).thenReturn(Mono.empty());
        var res = send(at("problems").GET().header("Authorization", "Bearer inactive-token"));
        assertThat(res.statusCode()).isEqualTo(401);
        assertThat(res.body()).contains("UNAUTHORIZED");
    }

    @Test
    void adminPath_memberAndAdminRoles_reachesHandlerMapping() throws Exception {
        // No route serves this URL; a 404 means security authorized the request.
        allowToken("combined-token", "MEMBER", "ADMIN");
        assertThat(
                        send(at("admin/policy-test")
                                        .GET()
                                        .header("Authorization", "Bearer combined-token"))
                                .statusCode())
                .isEqualTo(404);
    }

    @Test
    void browserPreflight_localFrontend_canSendBearer() throws Exception {
        var res =
                send(
                        at("users/me")
                                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                                .header("Origin", "http://localhost:5173")
                                .header("Access-Control-Request-Method", "GET")
                                .header("Access-Control-Request-Headers", "Authorization"));
        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.headers().firstValue("Access-Control-Allow-Origin"))
                .contains("http://localhost:5173");
    }

    @Test
    void redisFailureBlocksAuthenticatedRequestsWithoutForcingLogout() throws Exception {
        allowToken("admin-token", "ADMIN");
        when(sessions.get(eq(JwtSession.key(1)), anyString()))
                .thenReturn(Mono.error(new IllegalStateException("Unavailable")));
        var res =
                send(
                        at("problems")
                                .POST(HttpRequest.BodyPublishers.noBody())
                                .header("Authorization", "Bearer admin-token"));
        assertThat(res.statusCode()).isEqualTo(503);
        assertThat(res.body()).contains("SERVICE_UNAVAILABLE");
        assertThat(send(at("problems").GET()).statusCode()).isEqualTo(204);
    }

    @Test
    void staleAdminRoleIsRejectedBeforeAuthorization() throws Exception {
        allowToken("admin-token", "ADMIN");
        when(sessions.get(eq(JwtSession.key(1)), anyString())).thenReturn(Mono.just("MEMBER"));
        var response =
                send(
                        at("problems")
                                .POST(HttpRequest.BodyPublishers.noBody())
                                .header("Authorization", "Bearer admin-token"));
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("UNAUTHORIZED");
    }

    private void allowToken(String value, String... roles) {
        Jwt jwt = token(value, roles);
        when(decoder.decode(value)).thenReturn(Mono.just(jwt));
    }

    private Jwt token(String value, String... roles) {
        String sid = UUID.randomUUID().toString();
        when(sessions.get(JwtSession.key(1), sid))
                .thenReturn(Mono.just(JwtSession.roles(List.of(roles))));
        return Jwt.withTokenValue(value)
                .header("alg", "RS256")
                .subject("1")
                .expiresAt(Instant.now().plusSeconds(300))
                .audience(List.of("dukkaebi-api"))
                .claim("sid", sid)
                .claim("jti", UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .claim("roles", List.of(roles))
                .build();
    }
}
