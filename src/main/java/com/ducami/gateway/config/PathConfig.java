package com.ducami.gateway.config;

import org.springframework.http.HttpMethod;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.stereotype.Component;

@Component
public class PathConfig {

    private static final String ADMIN = "ADMIN";
    private static final String PROBLEMS = "/api/v1/problems/**";

    public void configure(ServerHttpSecurity.AuthorizeExchangeSpec auth) {
        auth.pathMatchers("/api/v1/admin/**")
                .hasRole(ADMIN)
                .pathMatchers(HttpMethod.POST, PROBLEMS)
                .hasRole(ADMIN)
                .pathMatchers(HttpMethod.PUT, PROBLEMS)
                .hasRole(ADMIN)
                .pathMatchers(HttpMethod.PATCH, PROBLEMS)
                .hasRole(ADMIN)
                .pathMatchers(HttpMethod.DELETE, PROBLEMS)
                .hasRole(ADMIN)
                .pathMatchers(
                        HttpMethod.GET, "/actuator/health", "/actuator/health/**", "/actuator/info")
                .permitAll()
                .pathMatchers(
                        HttpMethod.GET, "/api/v1/problems", "/api/v1/problems/{id:[0-9a-fA-F-]+}")
                .permitAll()
                .pathMatchers(
                        HttpMethod.POST,
                        "/api/v1/auth/sign-up",
                        "/api/v1/auth/sign-in",
                        "/api/v1/auth/availability",
                        "/api/v1/auth/email-codes",
                        "/api/v1/auth/email-codes/verify",
                        "/api/v1/auth/refresh",
                        "/api/v1/auth/login-id-recovery",
                        "/api/v1/auth/password-reset-requests",
                        "/api/v1/auth/password-resets")
                .permitAll()
                .anyExchange()
                .authenticated();
    }
}
