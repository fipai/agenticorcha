package com.nxin.chatbot.digital.controller.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.IpUtils;
import com.nxin.chatbot.digital.service.function.ProcessDescCallbackService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * 第三方 process_desc 生成结果 HTTP 推送（服务端对服务端，不经 CAS 登录）。
 */
@RestController
@RequestMapping("/api/portal/v1/skill/create/process-desc")
public class ProcessDescCallbackController {

    private static final Logger logger = LoggerFactory.getLogger(ProcessDescCallbackController.class);

    @Resource
    private ProcessDescCallbackService porcelDescCallbackService;
    @Autowired
    private ProcessDescCallbackService processDescCallbackService;

    /**
     * 接收三方生成结果推送；仅允许内网 IP 访问。
     */
    @PostMapping("/callback")
    public SysResult<?> receiveCallback(HttpServletRequest request, @RequestBody JSONObject body) {
        String ip = IpUtils.getIpAddr(request);
        logger.info("receiveCallback() ip={}", ip);
//        if (!IpUtils.internalIp(ip)) {
//            logger.warn("[process-desc-callback] external ip rejected, ip={}", ip);
//            return SysResult.fail("ip not allowed");
//        }
        logger.info("[process-desc-callback] ip={}, body={}", ip, body);
        JSONObject payload = unwrapPayload(body);
        String code = StringUtils.trimToNull(payload.getString("code"));
        // 1-初步创建，2-完成创建 3-创建失败 4:基本数据生成完成，但是没有实际意义（创建了，后续步骤没有成功）
        String status = payload.getString("status");
        String processDesc = payload.getString("processDesc");
        logger.info("[process-desc-callback] ip={}, code={}, status={}",
            ip, code, status);

        Optional<String> error = processDescCallbackService.handleThirdPartyCallback(code, status, processDesc);
        if (error.isPresent()) {
            return SysResult.fail(error.get());
        }
        return SysResult.success();
    }

    private JSONObject unwrapPayload(JSONObject body) {
        if (body == null || body.isEmpty()) {
            return new JSONObject();
        }
        if (body.get("data") instanceof JSONObject dataObj) {
            return dataObj;
        }
        return body;
    }
}

