package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 按公众号 account_id 查询数字人时的对外基本信息。
 */
@Data
public class DigitalHumanAccountBriefVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    private String code;

    private String name;

    private Long accountId;

    private String jid;

    public static DigitalHumanAccountBriefVo from(DigitalHuman row) {
        if (row == null) {
            return null;
        }
        DigitalHumanAccountBriefVo vo = new DigitalHumanAccountBriefVo();
        vo.setId(row.getId());
        vo.setCode(row.getCode());
        vo.setName(row.getName());
        vo.setAccountId(row.getAccountId());
        vo.setJid(row.getJid());
        return vo;
    }

    public static List<DigitalHumanAccountBriefVo> fromList(List<DigitalHuman> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        return rows.stream().map(DigitalHumanAccountBriefVo::from).collect(Collectors.toList());
    }
}
