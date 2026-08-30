package com.nxin.chatbot.system.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.system.service.PlatformInfoService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;


/**
 * 平台管理
 *
 * @author wenyongyuan
 * @date 2024/03/11 16:17:18
 */
@RestController
@RequestMapping("/api/system/v1/platform/")
public class PlatformInfoController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(PlatformInfoController.class);
    @Resource
    private PlatformInfoService platformInfoService;

    /**
     * 1.获取平台列表的
     */
    @GetMapping("allList")
    public SysResult<?> allList(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        if (null == boId) {
            return SysResult.fail("请登录。");
        }
        return platformInfoService.selectAllPlatform();
    }


}
