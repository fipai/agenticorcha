package com.nxin.common.utils;

/**
 * {@link HttpClientService} JSON POST 结果：HTTP 状态、响应体、传输层异常信息。
 */
public record HttpJsonResult(int statusCode, String body, String errorMessage) {

    /** 无 HTTP 响应（连接/读超时等）时的 status 占位 */
    public static final int STATUS_NO_RESPONSE = -1;

    public boolean isSuccess() {
        return errorMessage == null && (statusCode == 200 || statusCode == 201);
    }

    /**
     * 是否收到 HTTP 响应（含 2xx/4xx/5xx）；传输失败（连接/超时等）为 false。
     */
    public boolean hasHttpResponse() {
        return statusCode != STATUS_NO_RESPONSE;
    }

    public String bodyOrEmpty() {
        return body == null ? "" : body;
    }
}
