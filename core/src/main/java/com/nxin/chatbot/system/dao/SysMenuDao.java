package com.nxin.chatbot.system.dao;


import com.nxin.chatbot.system.domain.SysMenu;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface SysMenuDao {
    int deleteByPrimaryKey(Integer id);

    int insert(SysMenu record);

    int insertSelective(SysMenu record);

    SysMenu selectByPrimaryKey(Integer id);

    int updateByPrimaryKeySelective(SysMenu record);

    int updateByPrimaryKey(SysMenu record);

    /**
     * 获取平台菜单列表
     *
     * @param menu 参数
     * @return 菜单列表
     */
    List<SysMenu> selectMenuListByPlatformId(SysMenu menu);

    /**
     * 获取菜单列表
     *
     */
    List<SysMenu> selectMenuListAll(@Param("platformId") Long platformId);

    SysMenu selectMenuById(Integer id);

    List<SysMenu> selectMenuList(SysMenu menu);

    List<SysMenu> selectMenuListByUserId(SysMenu menu);

    List<Integer> selectMenuListByRoleId(Long roleId);

    int hasChildByMenuId(Integer menuId);

    /**
     * 查询菜单id中不是本平台的数量
     *
     * @param id      平台id
     * @param menuIds 菜单ids
     * @return 数量
     */
    int checkMenuIdsPlatformIdNotAllow(@Param("id") Long id, @Param("menuIds") Long[] menuIds);

    /**
     * 获取子菜单集合
     *
     * @param platformId 平台id
     * @param forward    去向id 0 前台  1 后台
     * @param parentId   父id
     * @return 子菜单集合
     */
    List<SysMenu> portalMenuList(@Param("platformId") Long platformId, @Param("forward") Long forward, @Param("parentId") Long parentId);

    /**
     * 获取所有有效的菜单
     * @return
     */
    @MapKey("id")
    Map<Long,SysMenu> selectEffectiveAllMenuList(@Param("platformId") Long platformId);
}