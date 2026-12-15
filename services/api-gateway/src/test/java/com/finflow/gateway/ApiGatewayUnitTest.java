package com.finflow.gateway;

import com.finflow.common.error.ErrorCode;
import com.finflow.common.tracing.TracingConstants;
import com.finflow.gateway.filter.CorrelationIdWebFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import static org.junit.jupiter.api.Assertions.*;

class ApiGatewayUnitTest {

    @Test
    void correlationIdFilterGeneratesAndPropagatesHeaders() {
        CorrelationIdWebFilter filter = new CorrelationIdWebFilter();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/payments").build());

        WebFilterChain chain = ex -> {
            assertNotNull(ex.getRequest().getHeaders().getFirst(TracingConstants.CORRELATION_ID_HEADER));
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();
        assertNotNull(exchange.getResponse().getHeaders().getFirst(TracingConstants.CORRELATION_ID_HEADER));
        assertEquals("nosniff", exchange.getResponse().getHeaders().getFirst("X-Content-Type-Options"));
        assertEquals("DENY", exchange.getResponse().getHeaders().getFirst("X-Frame-Options"));
    }

    @Test
    void fallbackControllerReturnsStandardized503Error() {
        var controller = new com.finflow.gateway.controller.FallbackController();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/payments").build());
        exchange.getResponse().getHeaders().set(TracingConstants.CORRELATION_ID_HEADER, "corr-fb-1");

        var response = controller.serviceUnavailable(exchange).block();
        assertNotNull(response);
        assertEquals(503, response.getStatusCode().value());
        assertEquals(ErrorCode.CIRCUIT_BREAKER_OPEN, response.getBody().code());
        assertEquals("corr-fb-1", response.getBody().correlationId());
    }
}
