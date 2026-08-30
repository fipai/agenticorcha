package com.nxin.chatbot.mall.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商城 /api/ex/ 入口：用户信息接口
 * 返回商城系统用户信息，依赖 MallAuthFilter 完成用户认证
 *
 * @author agenticorcha-console-service
 * @date 2026-02-26
 */
@Slf4j
@RestController
@RequestMapping("/api/ex/v1/user")
public class ExUserController extends BaseController {

    /**
     * 获取当前登录用户信息
     * 直接返回 UserVo，无需额外转换
     * 
     * @param request HTTP请求
     * @return 用户信息（UserVo）
     */
    @GetMapping("/info")
    public SysResult<?> getUserInfo(HttpServletRequest request) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            log.warn("[ex/user/info] 未获取到登录用户");
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }

        return SysResult.success(userVo);
    }
}
