package com.ducami.gateway.config;

import com.ducami.common.security.authentication.SessionUnavailableException;
import com.ducami.common.security.jwt.DukkaebiJwtAuthenticationConverter;
import com.ducami.common.security.jwt.JwtSession;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
public class RedisJwtAuthenticationConverter
        implements Converter<Jwt, Mono<AbstractAuthenticationToken>> {

    private final DukkaebiJwtAuthenticationConverter converter;
    private final ReactiveStringRedisTemplate redis;

    public RedisJwtAuthenticationConverter(
            DukkaebiJwtAuthenticationConverter converter, ReactiveStringRedisTemplate redis) {
        this.converter = converter;
        this.redis = redis;
    }

    @Override
    public Mono<AbstractAuthenticationToken> convert(Jwt jwt) {
        var authentication = converter.convert(jwt);
        var principal = authentication.getPrincipal();

        return redis.<String, String>opsForHash()
                .get(JwtSession.key(principal.userId()), principal.sessionId().toString())
                .onErrorMap(SessionUnavailableException::new)
                .filter(JwtSession.roles(principal.roles())::equals)
                .switchIfEmpty(Mono.error(new InvalidBearerTokenException("Inactive login")))
                .map(roles -> authentication);
    }
}
