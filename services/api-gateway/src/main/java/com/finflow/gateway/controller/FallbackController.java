package com.finflow.gateway.controller;

import com.finflow.common.error.ApiErrorResponse;
import com.finflow.common.error.ErrorCode;
import com.finflow.common.tracing.TracingConstants;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
public class FallbackController {

    @RequestMapping("/fallback/service-unavailable")
    public Mono<ResponseEntity<ApiErrorResponse>> serviceUnavailable(ServerWebExchange exchange) {
        String correlationId = exchange.getResponse().getHeaders().getFirst(TracingConstants.CORRELATION_ID_HEADER);
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.SERVICE_UNAVAILABLE.value(),
                HttpStatus.SERVICE_UNAVAILABLE.name(),
                ErrorCode.CIRCUIT_BREAKER_OPEN,
                "Downstream service is temporarily unavailable. Please retry shortly.",
                exchange.getRequest().getPath().value(),
                correlationId,
                List.of()
        );
        return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error));
    }
}
