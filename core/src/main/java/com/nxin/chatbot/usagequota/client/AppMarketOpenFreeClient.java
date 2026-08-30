package com.nxin.chatbot.usagequota.client;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.usagequota.UsageQuotaConstants;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 应用市场内网开通：{@code nxin.qlwbase.openfree.manage/1.0}。
 * <p>仅网络隔离，无需 open_appId / accessToken 签名；本地与服务器均可直连。</p>
 *
 * @see <a href="docs/私有化方案/2026-08-04-大客户私有化方案-归档v17.9.md">归档 v17.9 §5.1</a>
 */
@Slf4j
@Component
public class AppMarketOpenFreeClient {

    private static final String PATH = "inner/api/nxin.qlwbase.openfree.manage/1.0?open_req_src=qlw-base";

    /**
     * 调用内网 openfree.manage。
     *
     * @return 成功时 {@link OpenFreeResult#isSuccess()} 为 true，并带回外部单号
     */
    public OpenFreeResult openFree(OpenFreeRequest request) {
        if (request == null) {
            return OpenFreeResult.fail("开通请求为空");
        }
        if (StringUtils.isBlank(ConstantConfig.GATEWAY_INNER_URL)) {
            return OpenFreeResult.fail("未配置 gateway.inner.url，无法调用应用市场开通");
        }
        if (StringUtils.isBlank(request.getNumericalOrder())) {
            return OpenFreeResult.fail("规格 ID（numericalOrder）不能为空");
        }
        if (StringUtils.isBlank(request.getEnterpriseId())) {
            return OpenFreeResult.fail("开通对象 ID（enterpriseId）不能为空");
        }
        if (StringUtils.isBlank(request.getCustomerId())) {
            return OpenFreeResult.fail("开通人 ID（customerId）不能为空");
        }

        int openType = request.getOpenType() == null
            ? UsageQuotaConstants.APP_MARKET_OPEN_TYPE_ENTERPRISE
            : request.getOpenType();
        int isFree = request.getIsFree() == null || request.getIsFree() == 1 ? 1 : 0;
        int trialDay;
        if (isFree == 1) {
            trialDay = 0;
        } else {
            trialDay = request.getTrialDay() == null || request.getTrialDay() < 0
                ? UsageQuotaConstants.APP_MARKET_DEFAULT_TRIAL_DAY
                : request.getTrialDay();
        }
        String priceMode = StringUtils.defaultIfBlank(request.getPriceMode(),
            UsageQuotaConstants.APP_MARKET_PRICE_MODE_LEASE);

        JSONObject body = new JSONObject(8);
        body.put("numericalOrder", request.getNumericalOrder().trim());
        body.put("priceMode", priceMode);
        body.put("enterpriseId", request.getEnterpriseId().trim());
        body.put("customerId", request.getCustomerId().trim());
        body.put("IsFlag", UsageQuotaConstants.APP_MARKET_IS_FLAG_MANUAL);
        body.put("OpenType", openType);
        body.put("isFree", isFree);
        body.put("TrialDay", trialDay);

        String url = joinUrl(ConstantConfig.GATEWAY_INNER_URL, PATH);
        Map<String, String> headers = new HashMap<>(2);
        headers.put("Content-Type", "application/json");
        log.info("[app-market-openfree] url={}, numericalOrder={}, enterpriseId={}, openType={}, isFree={}, trialDay={}",
            url, request.getNumericalOrder(), request.getEnterpriseId(), openType, isFree, trialDay);
        String raw;
        try {
            raw = HttpClientService.doPostJson(url, headers, body.toJSONString(),
                ConstantsSystem.HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS);
        } catch (RuntimeException ex) {
            log.error("[app-market-openfree] 调用异常 url={}", url, ex);
            return OpenFreeResult.fail("应用市场开通调用异常：" + ex.getMessage());
        }
        if (StringUtils.isBlank(raw)) {
            log.warn("[app-market-openfree] 响应为空 url={}", url);
            return OpenFreeResult.fail("应用市场开通无响应");
        }
        JSONObject root;
        try {
            root = JSONObject.parseObject(raw);
        } catch (RuntimeException ex) {
            log.warn("[app-market-openfree] 响应非 JSON raw={}", raw);
            return OpenFreeResult.fail("应用市场开通响应无法解析");
        }
        if (root == null) {
            return OpenFreeResult.fail("应用市场开通响应为空对象");
        }
        int code = root.getIntValue("code", Integer.MIN_VALUE);
        if (code != 0) {
            String msg = StringUtils.defaultIfBlank(root.getString("msg"), "应用市场开通失败");
            log.warn("[app-market-openfree] 业务失败 code={}, msg={}, raw={}", code, msg, raw);
            return OpenFreeResult.fail(msg);
        }
        String orderNo = extractOrderNo(root.get("data"));
        if (StringUtils.isBlank(orderNo)) {
            orderNo = "MARKET-" + System.currentTimeMillis();
            log.warn("[app-market-openfree] 未解析到外部单号，使用占位 orderNo={}", orderNo);
        }
        OpenFreeResult ok = OpenFreeResult.ok(orderNo);
        ok.setRaw(raw);
        return ok;
    }

    private static String extractOrderNo(Object data) {
        if (data == null) {
            return "";
        }
        if (data instanceof String || data instanceof Number) {
            return String.valueOf(data);
        }
        if (data instanceof JSONObject obj) {
            Object v = firstNonBlank(obj,
                "NumericalOrder", "numericalOrder", "OrderId", "orderId", "Id", "id");
            return v == null ? "" : String.valueOf(v);
        }
        try {
            JSONObject obj = JSONObject.parseObject(JSONObject.toJSONString(data));
            Object v = firstNonBlank(obj,
                "NumericalOrder", "numericalOrder", "OrderId", "orderId", "Id", "id");
            return v == null ? "" : String.valueOf(v);
        } catch (RuntimeException ignore) {
            return "";
        }
    }

    private static Object firstNonBlank(JSONObject obj, String... keys) {
        if (obj == null) {
            return null;
        }
        for (String key : keys) {
            Object v = obj.get(key);
            if (v != null && StringUtils.isNotBlank(String.valueOf(v))) {
                return v;
            }
        }
        return null;
    }

    private static String joinUrl(String base, String path) {
        if (base.endsWith("/") && path.startsWith("/")) {
            return base + path.substring(1);
        }
        if (!base.endsWith("/") && !path.startsWith("/")) {
            return base + "/" + path;
        }
        return base + path;
    }

    @Data
    public static class OpenFreeRequest {
        /** 规格 ID */
        private String numericalOrder;
        /** 授权/租赁模式；空则租赁默认 */
        private String priceMode;
        /** 企业 ID 或个人 boId（与 OpenType 一致） */
        private String enterpriseId;
        /** 开通人用户中心 ID */
        private String customerId;
        /** 0 企业（默认）/ 1 个人 */
        private Integer openType;
        /** 1 免费 / 0 非免费（需 TrialDay） */
        private Integer isFree;
        /** 开通天数；免费时忽略；非免费默认 365 */
        private Integer trialDay;
    }

    @Data
    public static class OpenFreeResult {
        private boolean success;
        private String msg;
        private String externalOrderNo;
        private String raw;

        public static OpenFreeResult ok(String externalOrderNo) {
            OpenFreeResult r = new OpenFreeResult();
            r.success = true;
            r.externalOrderNo = externalOrderNo;
            return r;
        }

        public static OpenFreeResult fail(String msg) {
            OpenFreeResult r = new OpenFreeResult();
            r.success = false;
            r.msg = msg;
            return r;
        }
    }
}
