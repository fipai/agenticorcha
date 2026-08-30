package com.nxin.chatbot.system.controller;


import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.system.service.QlwApiService;
import com.nxin.chatbot.system.service.SysMenuService;
import com.nxin.common.constants.RuntimeIdentity;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.ObjectUtils;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/")
public class SysLoginController extends BaseController {

    private static Logger logger = LoggerFactory.getLogger(SysLoginController.class);

    @Resource
    private SysMenuService sysMenuService;
    @Resource
    private RedisService redisService;

    @Resource
    private QlwApiService qlwApiService;
//    @Resource
//    private CasProperties casProperties;

    /**
     * 根路径 - 返回服务信息
     *
     * @return 服务信息
     */
    @GetMapping
    public SysResult<?> index() {
        return SysResult.success(RuntimeIdentity.displayName() + " API - Spring Boot 3.5.9 is running");
    }

    /**
     * 1.登录确认
     *
     * @return 登录用户id
     */
    @GetMapping("login")
    public SysResult<?> login(HttpServletRequest request) {
        UserVo user = getCasLoginUser();
        return SysResult.success(user);
    }

    /**
     * 2.获取已授权集团或企业列表
     *
     * @return 集团或企业列表
     */
    @GetMapping("api/admin/v1/enterprise/info")
    public SysResult<?> platInfo(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        return qlwApiService.getQlwCompanyListByUserId(boId);
    }

    /**
     * 3.获取登录用户：个人信息/权限信息/路由信息
     *
     * @param enterpriseId 选择的企业或单位ID
     * @return 用户信息
     */
    @GetMapping("api/admin/v1/enterprise/{enterpriseId}/getInfo")
    public SysResult<?> getInfo(HttpServletRequest request, @PathVariable String enterpriseId,
                                @RequestParam(name = "platformId", required = false) Long platformId) {
        UserVo user = getCasLoginUser();
        if (ObjectUtils.isEmpty(user)) {
            return SysResult.fail(403, "此用户不可访问本系统");
        }
        if (null == platformId){
            platformId = ConstantConfig.DEFAULT_PLATFORM;
        }
        // 权限集合
        // 路由信息
        return sysMenuService.selectMenuTreeByUserId(enterpriseId, user.getBoId(), platformId);
    }

    /**
     *获取用户有权限的菜单（使用企联网权限）
     * @param request
     * @return
     */
    @GetMapping("api/admin/v1/permission/list/check")
    public SysResult<?> getInfo(HttpServletRequest request, @RequestParam(name = "platformId", required = false) Long platformId,
                                @RequestParam(name = "enterpriseId", required = false) String enterpriseId) {
        logger.info("获取用户有权限的菜单， platformId：【{}】, enterpriseId:【{}】", platformId, enterpriseId);
        if (null == platformId){
            platformId = ConstantConfig.DEFAULT_PLATFORM;
        }
        UserVo user = getCasLoginUser();
        if (ObjectUtils.isEmpty(user)) {
            return SysResult.fail(403, "此用户不可访问本系统");
        }
        // 路由信息
        return sysMenuService.selectMenuTreeByUserId(user.getBoId(), platformId, enterpriseId);
    }

//    /**
//     * 4.获取路由信息
//     *
//     * @return 路由信息
//     */
//    @GetMapping("api/admin/v1/platform/{id}/getRouters")
//    public SysResult<?> getRouters(HttpServletRequest request, @PathVariable Long id) {
//        Long boId = getLoginUserBoId(request);
//        // 用户信息
//        List<SysMenu> menus = sysMenuService.selectMenuTreeByUserId(id, boId);
//        return SysResult.success(sysMenuService.buildRouterMenus(menus));
//    }

//    /**
//     * 5.退出
//     *
//     * @return 登录用户id
//     */
//    @GetMapping("logout")
//    public void logout(HttpServletRequest request, HttpServletResponse response, String retUrl) {
//        try {
//            AssertionHolder.clear();
//            request.getSession().invalidate();
//            if (StringUtils.isEmpty(retUrl)) {
//                retUrl = casProperties.getServerName();
//            }
//            logger.info("退出！！！");
//            response.sendRedirect(casProperties.getCasBaseUrl() + "/logout?service="+retUrl);
//        } catch (RuntimeException e) {
//            logger.error("logout异常", e);
//        }
//    }


}
