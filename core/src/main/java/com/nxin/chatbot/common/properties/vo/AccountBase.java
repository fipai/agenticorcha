package com.nxin.chatbot.common.properties.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 公众号基本信息
 *  {
 *             "accountId": "4",
 *             "accountName": "OA通知"
 *  }
 * @author slj
 * @date 2023/08/24 10:46
 **/
@Data
public class AccountBase implements Serializable {


    @Serial
    private static final long serialVersionUID = -1264937562934069219L;
    private String accountId;
    private String accountName;
    private String accountJid;
}
