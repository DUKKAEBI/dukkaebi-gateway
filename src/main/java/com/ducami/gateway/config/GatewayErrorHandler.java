package com.ducami.gateway.config;

import com.ducami.common.core.response.BaseResponse;
import com.ducami.common.core.response.ErrorResponse;
import io.netty.channel.ConnectTimeoutException;
import io.netty.handler.timeout.ReadTimeoutException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/** Renders gateway-level failures using the service template's error envelope. */
@Order(-2)
@Component
public class GatewayErrorHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrorHandler.class);
    private final JsonMapper jsonMapper;

    public GatewayErrorHandler(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        var response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(ex);
        }

        HttpStatusCode status;
        if (ex instanceof ResponseStatusException rse) {
            status = rse.getStatusCode();
            response.getHeaders().putAll(rse.getHeaders());
        } else {
            status = transportFailureStatus(ex);
        }

        String code;
        String message;
        if (status == HttpStatus.GATEWAY_TIMEOUT) {
            code = "GATEWAY_TIMEOUT";
            message = "서비스 응답 시간이 초과되었습니다.";
        } else if (status == HttpStatus.SERVICE_UNAVAILABLE) {
            code = "SERVICE_UNAVAILABLE";
            message = "요청한 서비스에 연결할 수 없습니다.";
        } else if (ex instanceof ResponseStatusException rse) {
            code = status == HttpStatus.NOT_FOUND ? "NOT_FOUND" : "GATEWAY_ERROR";
            message = publicMessage(rse);
        } else {
            code = "INTERNAL_ERROR";
            message = "서버 오류가 발생했습니다.";
        }

        var request = exchange.getRequest();
        var path = request.getURI().getRawPath();
        if (status.is5xxServerError()) {
            log.error("{} {} -> {} ({})", request.getMethod(), path, status.value(), code, ex);
        } else {
            log.warn("{} {} -> {} ({})", request.getMethod(), path, status.value(), code);
        }

        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        var body = new BaseResponse<>(new ErrorResponse(code, message));
        return response.writeWith(
                Mono.fromSupplier(
                        () -> response.bufferFactory().wrap(jsonMapper.writeValueAsBytes(body))));
    }

    private static HttpStatus transportFailureStatus(Throwable ex) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable cause = ex; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof TimeoutException
                    || cause instanceof ReadTimeoutException
                    || cause instanceof ConnectTimeoutException) {
                return HttpStatus.GATEWAY_TIMEOUT;
            }
            if (cause instanceof ConnectException || cause instanceof UnknownHostException) {
                return HttpStatus.SERVICE_UNAVAILABLE;
            }
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private static String publicMessage(ResponseStatusException ex) {
        // Framework subclasses can include the entire request URI in their reason.
        if (ex.getClass() == ResponseStatusException.class
                && ex.getStatusCode().is4xxClientError()
                && StringUtils.hasText(ex.getReason())) {
            return ex.getReason();
        }
        return ex.getStatusCode() instanceof HttpStatus status
                ? status.getReasonPhrase()
                : "요청을 처리할 수 없습니다.";
    }
}
