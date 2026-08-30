package com.nxin.chatbot.system.domain;

import com.nxin.chatbot.system.vo.SysMenuVo;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * sys_menu
 *
 * @author sunlingjun
 * @date 2022-06-30
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class SysMenu extends SysMenuVo implements Serializable {
    @Serial
    private static final long serialVersionUID = -562880125729901664L;
    /**
     * 菜单ID
     */
    private Integer id;
    /**
     * 菜单名称
     */
    private String title;
    /**
     * 平台ID
     */
    private Long platformId;
    /**
     * 菜单去向 0:前台 1：后台
     */
    private Integer forward;
    /**
     * 父级菜单ID 0:一级
     */
    private Integer parentId;
    /**
     * 菜单图标
     */
    private String icon;
    /**
     * 菜单路径
     */
    private String path;
    /**
     * 渲染视图路径
     */
    private String component;
    /**
     * 路由参数 例如{"id": 1, "name": "ry"}
     */
    private String query;
    /**
     * 是否显示当前菜单 0:显示，1:隐藏
     */
    private Boolean hidden = false;
    /**
     * 菜单限制 0-个人 1-公开：需授权使用
     */
    private Boolean isOpen;
    /**
     * 是否缓存（0缓存 1不缓存）
     */
    private Boolean noCache;
    /**
     * 菜单类型 1:目录 2:菜单 3:按钮
     */
    private Integer type;
    /**
     * 排序
     */
    private Integer sort;
    /**
     * 授权(如：user:create)
     */
    private String permission;
    /**
     * 是否外链：0-原页面 1-跳出外链 2-内嵌iframe
     */
    private Integer isLink = 0;
    /**
     * 外链url
     */
    private String linkUrl;
    /**
     * 企联网菜单ID
     */
    private String qlwMenuId;
    /**
     * 权限中心code：菜单id-操作码
     */
    private String pcCode;
    /**
     * 状态:1-正常 0-停用
     */
    private Boolean status;
    /**
     * 创建者
     */
    private String createBy;
    /**
     * 更新者
     */
    private String updateBy;
    /**
     * 创建时间
     */
    private Date createTime;
    /**
     * 更新时间
     */
    private Date updateTime;
    /**
     * 备注
     */
    private String remark;
}