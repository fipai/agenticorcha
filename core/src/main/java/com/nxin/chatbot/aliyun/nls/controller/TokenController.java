package com.nxin.chatbot.aliyun.nls.controller;

import com.nxin.chatbot.aliyun.nls.service.AlibabaNLSService;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;


/**
 * 管理：大模型bot 接口
 *
 * @author slj
 * @date 2023/08/08 16:56
 **/
@Slf4j
@RestController
@RequestMapping("/api/v1/alibaba/nls/")
public class TokenController extends BaseController {
    @Resource
    private AlibabaNLSService alibabaNLSService;

    /**
     * 1、获取阿里云token
     * <p>
     * 通过智能语音交互SDK获取Token
     *
     * @param request    request
     * @return 模型通道列表
     */
    @GetMapping("/{accessKeyID}/access/token")
    public SysResult<?> getToken(HttpServletRequest request, @PathVariable("accessKeyID") String accessKeyID) {
        Long boId = getLoginUserBoId(request);

        return alibabaNLSService.getToken(accessKeyID);

    }

}
