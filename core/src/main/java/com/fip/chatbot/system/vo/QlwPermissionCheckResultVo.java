package com.nxin.chatbot.system.vo;

import com.alibaba.fastjson2.annotation.JSONField;
import lombok.Data;


/**
 * {
 * 			"cDictCode":"65536",
 * 			"menuID":"201512288505836822"
 * }
 * @author 文永远
 */
@Data
public class QlwPermissionCheckResultVo {

    /**
     * 是否有权限code 通过取与校验权限
     */
    @JSONField(alternateNames = "cDictCode")
    private String cDictCode;
    /**
     * 菜单的id
     */
    @JSONField(alternateNames = "menuID")
    private String menuID;

}