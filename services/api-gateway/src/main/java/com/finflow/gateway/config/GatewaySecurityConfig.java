package com.finflow.gateway.config;

import com.finflow.common.error.ApiErrorResponse;
import com.finflow.common.error.ErrorCode;
import com.finflow.common.tracing.TracingConstants;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Configuration
@EnableWebFluxSecurity
public class GatewaySecurityConfig {

    private static final String REVOKED_JTI_PREFIX = "revoked:jti:";

    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(
            ServerHttpSecurity http,
            ReactiveStringRedisTemplate redisTemplate,
            ObjectMapper objectMapper
    ) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(
                                "/.well-known/jwks.json",
                                "/api/v1/auth/register",
                                "/api/v1/auth/login",
                                "/api/v1/auth/refresh",
                                "/actuator/health/**",
                                "/actuator/prometheus",
                                "/fallback/**"
                        ).permitAll()
                        .anyExchange().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> {})
                        .authenticationEntryPoint((exchange, ex) -> writeErrorResponse(
                                exchange, HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_TOKEN,
                                "Authentication is required or token is invalid", objectMapper))
                        .accessDeniedHandler((exchange, ex) -> writeErrorResponse(
                                exchange, HttpStatus.FORBIDDEN, ErrorCode.ACCESS_DENIED,
                                "Access denied", objectMapper))
                )
                .addFilterAfter(jwtRevocationFilter(redisTemplate, objectMapper), SecurityWebFiltersOrder.AUTHENTICATION)
                .build();
    }

    private WebFilter jwtRevocationFilter(ReactiveStringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        return (exchange, chain) -> ReactiveSecurityContextHolder.getContext()
                .map(ctx -> ctx.getAuthentication())
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .flatMap(auth -> {
                    String jti = auth.getToken().getId();
                    if (jti == null || jti.isBlank()) {
                        return chain.filter(exchange);
                    }
                    return redisTemplate.hasKey(REVOKED_JTI_PREFIX + jti)
                            .defaultIfEmpty(false)
                            .flatMap(revoked -> {
                                if (Boolean.TRUE.equals(revoked)) {
                                    return writeErrorResponse(
                                            exchange, HttpStatus.UNAUTHORIZED, ErrorCode.TOKEN_REVOKED,
                                            "Token has been revoked", objectMapper);
                                }
                                return chain.filter(exchange);
                            });
                })
                .switchIfEmpty(chain.filter(exchange));
    }

    private Mono<Void> writeErrorResponse(
            ServerWebExchange exchange,
            HttpStatus status,
            ErrorCode code,
            String message,
            ObjectMapper objectMapper
    ) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String correlationId = exchange.getResponse().getHeaders().getFirst(TracingConstants.CORRELATION_ID_HEADER);
        ApiErrorResponse payload = ApiErrorResponse.of(
                status.value(),
                status.name(),
                code,
                message,
                exchange.getRequest().getPath().value(),
                correlationId,
                List.of()
        );
        byte[] bytes = objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
