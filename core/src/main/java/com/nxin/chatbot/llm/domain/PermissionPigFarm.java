package com.nxin.chatbot.llm.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 有权限猪场对象
 *
 * @author slj
 * @date 2023/08/25 19:31
 **/
@Data
public class PermissionPigFarm implements Serializable {

    @Serial
    private static final long serialVersionUID = -1324743666425297560L;
    private String iRangeType;
    private String FarmId;
    private String EnterpriseId;
}
