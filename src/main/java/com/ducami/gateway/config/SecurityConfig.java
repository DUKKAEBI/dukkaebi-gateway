package com.ducami.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Baseline policy. JWT validation at the edge is NOT decided yet, so everything is permitted. When
 * decided: {@code authenticated()} for non-public paths and {@code oauth2ResourceServer(o ->
 * o.jwt(Customizer.withDefaults()))} (starter already on the classpath; configure the issuer/JWK
 * URI via environment variables).
 */
@Configuration
@EnableWebFluxSecurity
class SecurityConfig {

  @Bean
  SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
    return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
        .authorizeExchange(ex ->
            ex.pathMatchers("/actuator/health/**", "/actuator/info")
                .permitAll()
                .anyExchange()
                .permitAll()) // TODO(auth): authenticated() once JWT policy is decided
        .build();
  }
}
