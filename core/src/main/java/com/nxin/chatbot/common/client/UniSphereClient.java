package com.nxin.chatbot.common.client;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * UniSphere 服务 HTTP 客户端。
 * <p>
 * API Key 通道：基址与 {@code X-API-Key} 取自 Apollo {@code UniSphere.config} JSON（字段 {@code host}、{@code X-API-Key}），
 * 不携带 Cookie / Authorization。
 * </p>
 * <p>
 * 外发 HTTP 统一使用 {@link HttpClientService}。
 * </p>
 */
@Slf4j
@Component
public class UniSphereClient {

    private static final String PATH_FUNCTION_REGISTER_EXISTS = "/api/function-register/exists";

    @Value("${UniSphere.config:{}}")
    private String uniSphereConfigStr;

    /**
     * 批量查询 UniSphere 功能 id 是否已注册（POST {@code /api/function-register/exists}）。
     * <p>
     * 请求体示例：{@code {"ids":[1,2,3]}}；成功响应 {@code data} 含 {@code existing_ids}、{@code missing_ids}。
     * </p>
     *
     * @param ids 待查询的功能 id 列表，至少一项非 null
     * @return 成功且 {@code success==true} 时返回存在/缺失 id 拆分；参数非法、接口失败或异常时为 null
     */
    public FunctionRegisterExistsResult checkFunctionRegisterExists(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            log.warn("[unisphere-function-exists] ids 为空，跳过请求");
            return null;
        }
        List<Long> validIds = new ArrayList<>(ids.size());
        for (Long id : ids) {
            if (id != null) {
                validIds.add(id);
            }
        }
        if (validIds.isEmpty()) {
            log.warn("[unisphere-function-exists] ids 无有效项，跳过请求");
            return null;
        }
        if (StringUtils.isBlank(uniSphereConfigStr)) {
            log.warn("[unisphere-function-exists] 未配置 UniSphere.config");
            return null;
        }
        JSONObject uniSphereConfig = JSONObject.parseObject(uniSphereConfigStr);
        if (uniSphereConfig == null || uniSphereConfig.isEmpty()) {
            log.warn("[unisphere-function-exists] UniSphere.config 解析为空");
            return null;
        }
        String host = StringUtils.trimToEmpty(uniSphereConfig.getString("host"));
        if (StringUtils.isBlank(host)) {
            log.warn("[unisphere-function-exists] UniSphere.config 未配置 host");
            return null;
        }
        String apiKey = uniSphereConfig.getString("X-API-Key");
        if (StringUtils.isBlank(apiKey)) {
            log.warn("[unisphere-function-exists] UniSphere.config 未配置 X-API-Key");
            return null;
        }
        String url = host + PATH_FUNCTION_REGISTER_EXISTS;
        JSONObject requestBody = new JSONObject();
        requestBody.put("ids", validIds);
        Map<String, String> headers = new HashMap<>(1);
        headers.put("X-API-Key", apiKey);
        try {
            String response = HttpClientService.doPostJson(url, headers, requestBody.toJSONString(),
                ConstantsSystem.HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS);
            if (StringUtils.isBlank(response)) {
                log.warn("[unisphere-function-exists] 响应为空, url={}", url);
                return null;
            }
            JSONObject root = JSONObject.parseObject(response);
            if (root == null) {
                log.warn("[unisphere-function-exists] 响应非 JSON, url={}", url);
                return null;
            }
            if (!root.getBooleanValue("success", false)) {
                log.warn("[unisphere-function-exists] 接口返回非成功, error_message={}, url={}",
                    root.getString("error_message"), url);
                return null;
            }
            JSONObject data = root.getJSONObject(Constants.DATA);
            if (data == null || data.isEmpty()) {
                log.warn("[unisphere-function-exists] data 为空, url={}", url);
                return null;
            }
            return new FunctionRegisterExistsResult(
                parseLongIdList(data.getJSONArray("existing_ids")),
                parseLongIdList(data.getJSONArray("missing_ids")));
        } catch (RuntimeException e) {
            log.warn("[unisphere-function-exists] 调用异常, url={}", url, e);
            return null;
        }
    }

    private static List<Long> parseLongIdList(JSONArray arr) {
        if (arr == null || arr.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> list = new ArrayList<>(arr.size());
        for (Object value : arr) {
            if (value == null) {
                continue;
            }
            try {
                list.add(Long.parseLong(value.toString().trim()));
            } catch (NumberFormatException e) {
                log.warn("[unisphere-function-exists] 无法解析 id: {}", value);
            }
        }
        return list;
    }
}
