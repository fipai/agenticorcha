package com.nxin.chatbot.system.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.system.domain.SysMenu;
import com.nxin.chatbot.system.service.SysMenuService;
import com.nxin.common.entity.SysResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 菜单管理
 *
 * @author sunlingjun
 * @date 2020-11-30
 */
@RestController
@RequestMapping("/api/system/v1/menu/")
public class SysMenuController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(SysMenuController.class);
    @Resource
    private SysMenuService menuService;

    /**
     * 1.获取菜单列表
     */
    @GetMapping("list")
    public SysResult<?> list(HttpServletRequest request, SysMenu menu) {
        Long boId = getLoginUserBoId(request);
        menu.setHidden(null);
        menu.getParams().put("userId", boId);
        Long platformId = menu.getPlatformId();
        if (null == platformId){
            menu.setPlatformId(ConstantConfig.DEFAULT_PLATFORM);
        }
        List<SysMenu> menus = menuService.selectMenuList(menu);
        return SysResult.success(menus);
    }

    /**
     * 2.根据菜单编号获取详细信息
     */
    @GetMapping(value = "{menuId}/info")
    public SysResult<?> getInfo(@PathVariable Integer menuId) {
        return menuService.selectMenuById(menuId);
    }

    /**
     * 3.通过用户及企业id：获取菜单下拉树列表
     */
    @GetMapping("treeSelect")
    public SysResult<?> treeSelect(HttpServletRequest request, SysMenu menu) {
        Long boId = getLoginUserBoId(request);
        menu.getParams().put("userId", boId);
        return menuService.treeSelect(menu);
    }

    /**
     * 4.加载对应角色菜单列表树
     */
    @GetMapping(value = "role/{roleId}/roleMenuTreeSelect")
    public SysResult<?> roleMenuTreeSelect(HttpServletRequest request, @PathVariable("roleId") Long roleId) {
        Long boId = getLoginUserBoId(request);
        SysMenu menu = new SysMenu();
        menu.getParams().put("userId", boId);
        menu.getParams().put("roleId", roleId);
//        SysResult<?> result = menuService.roleMenuTreeselect(menu);
        return SysResult.success();
    }

    /**
     * 5.新增菜单
     */
//    @PreAuthorize("@ss.hasPermi('system:menu:add')")
    @PostMapping("add")
    public SysResult<?> addMenu(HttpServletRequest request, @RequestBody SysMenu menu) {
        Long boId = getLoginUserBoId(request);
        try {
            return menuService.addMenu(boId, menu);
        } catch (Exception e) {
            logger.error("新增菜单失败：{}", e.getMessage());
            return SysResult.fail("新增菜单失败");
        }
    }

    /**
     * 6.修改菜单
     */
//    @PreAuthorize("@ss.hasPermi('system:menu:edit')")
    @PutMapping("update")
    public SysResult<?> edit(HttpServletRequest request, @RequestBody SysMenu menu) {
        Long boId = getLoginUserBoId(request);
        try {
            return menuService.updateMenu(boId, menu);
        } catch (Exception e) {
            logger.error("修改菜单失败：{}", e.getMessage());
            return SysResult.fail("修改菜单失败");
        }

    }

    /**
     * 7.删除菜单
     */
//    @PreAuthorize("@ss.hasPermi('system:menu:remove')")
    @DeleteMapping("{menuId}/delete")
    public SysResult<?> remove(HttpServletRequest request,@PathVariable("menuId") Integer menuId) {
        Long boId = getLoginUserBoId(request);
        try {
            return menuService.deleteMenuById(boId, menuId);
        } catch (Exception e) {
            logger.error("删除管理员失败：{}", e.getMessage());
            return SysResult.fail("删除管理员失败");
        }

    }


}
