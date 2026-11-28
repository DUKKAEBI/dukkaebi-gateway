package com.ducami.gateway.config;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Renders gateway-level failures in the common error shape: {"code": "...", "message": "..."}. */
@Component
@Order(-2)
class GatewayErrorHandler implements ErrorWebExceptionHandler {

  @Override
  public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
    HttpStatus status;
    String code;
    String message;
    if (hasCause(ex, ConnectException.class)) {
      status = HttpStatus.SERVICE_UNAVAILABLE;
      code = "SERVICE_UNAVAILABLE";
      message = "요청한 서비스에 연결할 수 없습니다.";
    } else if (ex instanceof ResponseStatusException rse
        && HttpStatus.resolve(rse.getStatusCode().value()) != null) {
      status = HttpStatus.valueOf(rse.getStatusCode().value());
      code = status == HttpStatus.NOT_FOUND ? "NOT_FOUND" : "GATEWAY_ERROR";
      message = status.getReasonPhrase();
    } else {
      status = HttpStatus.INTERNAL_SERVER_ERROR;
      code = "INTERNAL_ERROR";
      message = "서버 오류가 발생했습니다.";
    }
    ServerHttpResponse response = exchange.getResponse();
    if (response.isCommitted()) {
      return Mono.error(ex);
    }
    response.setStatusCode(status);
    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
    String json = "{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}";
    return response.writeWith(
        Mono.just(response.bufferFactory().wrap(json.getBytes(StandardCharsets.UTF_8))));
  }

  private static boolean hasCause(Throwable ex, Class<? extends Throwable> type) {
    for (Throwable t = ex; t != null; t = t.getCause()) {
      if (type.isInstance(t)) {
        return true;
      }
    }
    return false;
  }
}
