package com.nxin.chatbot.dophin.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * @Description: 海豚token
 * @Author: wenyongyuan
 * @Date: 2025/7/22
 **/
@Data
public class TokenInfo implements Serializable {

    @Serial
    private static final long serialVersionUID = -3332841984675099061L;
    private Long id;
    private Long userId;
    private String token;
    private Date expireTime;
    private Date createTime;
    private Date updateTime;
    private String userName;
}
