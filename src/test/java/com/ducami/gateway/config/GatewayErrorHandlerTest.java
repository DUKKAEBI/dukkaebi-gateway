package com.ducami.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import ch.qos.logback.core.read.ListAppender;
import io.netty.channel.ConnectTimeoutException;
import io.netty.handler.timeout.ReadTimeoutException;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.reactive.resource.NoResourceFoundException;
import org.springframework.web.server.MethodNotAllowedException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class GatewayErrorHandlerTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final GatewayErrorHandler handler = new GatewayErrorHandler(json);
    private final MockServerWebExchange exchange =
            MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/problems/42"));

    @ParameterizedTest
    @MethodSource({"failures", "timeouts"})
    void gatewayFailure_writesTemplateErrorResponse(
            Throwable failure, HttpStatus status, String code, String message) {
        handler.handle(exchange, failure).block();

        var response = exchange.getResponse();
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        var body = json.readTree(response.getBodyAsString().block());
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("success", "error");
        assertThat(body.get("success").booleanValue()).isFalse();
        var error = body.get("error");
        assertThat(error.propertyNames()).containsExactlyInAnyOrder("code", "message", "timestamp");
        assertThat(error.get("code").stringValue()).isEqualTo(code);
        assertThat(error.get("message").stringValue()).isEqualTo(message);
        assertThat(Instant.parse(error.get("timestamp").stringValue())).isNotNull();
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(
                        new RuntimeException(new ConnectException("connection refused")),
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "SERVICE_UNAVAILABLE",
                        "요청한 서비스에 연결할 수 없습니다."),
                Arguments.of(
                        new RuntimeException(new UnknownHostException("user-service")),
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "SERVICE_UNAVAILABLE",
                        "요청한 서비스에 연결할 수 없습니다."),
                Arguments.of(
                        new ResponseStatusException(HttpStatus.NOT_FOUND),
                        HttpStatus.NOT_FOUND,
                        "NOT_FOUND",
                        "Not Found"),
                Arguments.of(
                        new ResponseStatusException(HttpStatus.BAD_REQUEST),
                        HttpStatus.BAD_REQUEST,
                        "GATEWAY_ERROR",
                        "Bad Request"),
                Arguments.of(
                        new ResponseStatusException(HttpStatus.BAD_REQUEST, "문제 번호가 필요합니다."),
                        HttpStatus.BAD_REQUEST,
                        "GATEWAY_ERROR",
                        "문제 번호가 필요합니다."),
                Arguments.of(
                        new ResponseStatusException(HttpStatus.BAD_REQUEST, "  "),
                        HttpStatus.BAD_REQUEST,
                        "GATEWAY_ERROR",
                        "Bad Request"),
                Arguments.of(
                        new NoResourceFoundException(
                                URI.create("/missing?token=private"), "missing"),
                        HttpStatus.NOT_FOUND,
                        "NOT_FOUND",
                        "Not Found"),
                Arguments.of(
                        new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                "internal route details",
                                new ConnectException()),
                        HttpStatus.BAD_GATEWAY,
                        "GATEWAY_ERROR",
                        "Bad Gateway"),
                Arguments.of(
                        new IllegalStateException("unexpected failure"),
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "INTERNAL_ERROR",
                        "서버 오류가 발생했습니다."));
    }

    static Stream<Arguments> timeouts() {
        return Stream.of(
                        new RuntimeException(new TimeoutException()),
                        ReadTimeoutException.INSTANCE,
                        new ConnectTimeoutException(),
                        new ResponseStatusException(
                                HttpStatus.GATEWAY_TIMEOUT, "internal route details"))
                .map(timeout ->
                        Arguments.of(
                                timeout,
                                HttpStatus.GATEWAY_TIMEOUT,
                                "GATEWAY_TIMEOUT",
                                "서비스 응답 시간이 초과되었습니다."));
    }

    @Test
    void methodNotAllowed_preservesAllowHeader() {
        handler.handle(
                        exchange,
                        new MethodNotAllowedException(HttpMethod.POST, Set.of(HttpMethod.GET)))
                .block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(exchange.getResponse().getHeaders().getAllow()).containsExactly(HttpMethod.GET);
    }

    @Test
    void cyclicCauseChain_returnsInternalError() {
        var first = new IllegalStateException();
        var second = new IllegalArgumentException(first);
        first.initCause(second);

        assertTimeoutPreemptively(
                Duration.ofSeconds(2), () -> handler.handle(exchange, first).block());
        assertThat(exchange.getResponse().getStatusCode())
                .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void logsClientErrorsWithoutQueryOrCauseAndServerErrorsWithCause() {
        var logger = (Logger) LoggerFactory.getLogger(GatewayErrorHandler.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            var uri = URI.create("/missing%20resource?token=private");
            var request = MockServerHttpRequest.method(HttpMethod.GET, uri);
            var missing = new NoResourceFoundException(uri, "missing resource");
            handler.handle(MockServerWebExchange.from(request), missing).block();
            var failure = new IllegalStateException("diagnostic details");
            handler.handle(exchange, failure).block();

            assertThat(events.list).hasSize(2);
            var warning = events.list.getFirst();
            assertThat(warning.getLevel()).isEqualTo(Level.WARN);
            assertThat(warning.getFormattedMessage())
                    .contains("GET", "/missing%20resource", "404", "NOT_FOUND")
                    .doesNotContain("token", "private");
            assertThat(warning.getThrowableProxy()).isNull();
            var error = events.list.getLast();
            assertThat(error.getLevel()).isEqualTo(Level.ERROR);
            assertThat(error.getFormattedMessage())
                    .contains("GET", "/api/v1/problems/42", "500", "INTERNAL_ERROR");
            assertThat(((ThrowableProxy) error.getThrowableProxy()).getThrowable())
                    .isSameAs(failure);
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    void committedResponse_propagatesOriginalFailure() {
        var response = exchange.getResponse();
        response.setStatusCode(HttpStatus.NO_CONTENT);
        response.setComplete().block();
        var failure = new IllegalStateException("response already sent");

        assertThatThrownBy(() -> handler.handle(exchange, failure).block()).isSameAs(failure);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }
}
