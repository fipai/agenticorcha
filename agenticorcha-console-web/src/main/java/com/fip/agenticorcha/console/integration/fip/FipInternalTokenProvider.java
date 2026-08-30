package com.nxin.agenticorcha.console.integration.fip;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class FipInternalTokenProvider {

    private final String token;

    public FipInternalTokenProvider(@Value("${agenticorcha.fip.api-token:}") String token) {
        this.token = token == null ? "" : token;
    }

    public String currentToken() {
        return token;
    }
}
