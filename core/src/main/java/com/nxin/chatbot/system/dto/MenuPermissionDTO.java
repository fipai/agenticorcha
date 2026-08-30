package com.nxin.chatbot.system.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @Description: 菜单权限
 * @Author: wenyongyuan
 * @Date: 2024/5/31
 **/
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MenuPermissionDTO {

    /**
     * 菜单di
     */
    private String MenuID;
    /**
     * 资源code
     */
    private String PrivCode;

    /**
     * 权限标识
     */
    private String Code;
}
