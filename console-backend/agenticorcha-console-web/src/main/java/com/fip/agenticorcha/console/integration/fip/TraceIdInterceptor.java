package com.fip.agenticorcha.console.integration.fip;

import org.slf4j.MDC;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class TraceIdInterceptor implements ClientHttpRequestInterceptor {

    public static final String HEADER_REQUEST_ID = "X-Request-Id";
    public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";
    public static final String MDC_KEY_REQUEST_ID = "requestId";

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        String requestId = MDC.get(MDC_KEY_REQUEST_ID);
        if (requestId != null && !requestId.isBlank()) {
            var headers = request.getHeaders();
            headers.set(HEADER_REQUEST_ID, requestId);
            headers.set(HEADER_CORRELATION_ID, requestId);
        }
        return execution.execute(request, body);
    }
}
