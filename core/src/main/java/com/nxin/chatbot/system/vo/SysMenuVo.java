package com.nxin.chatbot.system.vo;

import com.nxin.chatbot.system.domain.SysMenu;
import com.nxin.common.entity.PageInfo;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class SysMenuVo extends PageInfo implements Serializable {
    @Serial
    private static final long serialVersionUID = 2459552997543523168L;
    private String platformName;

    /**
     * 子菜单
     */
    private List<SysMenu> children = new ArrayList<>();

    public List<SysMenu> getChildren() {
        return children;
    }

    public void setChildren(List<SysMenu> children) {
        this.children = children;
    }

    public String getPlatformName() {
        return platformName;
    }

    public void setPlatformName(String platformName) {
        this.platformName = platformName;
    }

    @Override
    public String toString() {
        return "SysMenuVo{" +
                "platformName='" + platformName + '\'' +
                ", children=" + children +
                '}';
    }

}
