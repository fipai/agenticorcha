package com.nxin.chatbot.system.service;

import com.nxin.chatbot.system.domain.SysMenu;
import com.nxin.chatbot.system.entity.TreeSelect;
import com.nxin.chatbot.system.vo.RouterVo;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface SysMenuService {
    /**
     * 1.获取菜单列表
     *
     * @param menu menu
     * @return 菜单列表
     */
    List<SysMenu> selectMenuList(SysMenu menu);

    /**
     * 2.根据菜单编号获取详细信息
     */
    SysResult<?> selectMenuById(Integer menuId);

    /**
     * 3.通过用户及企业id：获取菜单下拉树列表
     */
    SysResult<?> treeSelect(SysMenu menu);
    /**
     * 4.加载对应角色菜单列表树
     */
//    SysResult<?> roleMenuTreeselect(SysMenu menu);

    /**
     * 5.新增菜单
     */
    SysResult<?> addMenu(Long boId, SysMenu menu) throws Exception;

    /**
     * 6.修改菜单
     */
    SysResult<?> updateMenu(Long boId, SysMenu menu) throws Exception;

    /**
     * 7.删除菜单
     */
    SysResult<?> deleteMenuById(Long boId, Integer menuId) throws Exception;

    /**
     * 8.构建前端所需要树结构
     *
     * @param menus 菜单列表
     * @return 树结构列表
     */
    List<SysMenu> buildMenuTree(List<SysMenu> menus);

    /**
     * 9.构建前端所需要下拉树结构
     *
     * @param menus 菜单列表
     * @return 下拉树结构列表
     */
    List<TreeSelect> buildMenuTreeSelect(List<SysMenu> menus);
    /**
     * 10.查询角色所属菜单
     */
//    List<Integer> selectMenuListByRoleId(Long roleId);

    /**
     * 12.是否存在菜单子节点
     *
     * @param menuId 菜单ID
     * @return 结果 true 存在 false 不存在
     */
    boolean hasChildByMenuId(Integer menuId);


    /**
     * 15.通过用户获取菜单
     */
    SysResult<?> selectMenuTreeByUserId(String companyId, String boId, Long platformId);


    /**
     * 15.通过用户获取菜单
     */
    SysResult<?> selectMenuTreeByUserId(String boId, Long platformId, String enterpriseId);

    /**
     * 16.构建前端路由所需要的菜单
     *
     * @param menus 菜单列表
     * @return 路由列表
     */
    List<RouterVo> buildRouterMenus(List<SysMenu> menus);
}
