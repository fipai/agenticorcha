package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.Command;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serializable;

/**
 * @Description: 指令后台管理参数
 * @Author: wenyongyuan
 * @Date: 2023/9/18
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class ManageCommandParam extends Command implements Serializable {

    /**
     * 分类名称
     */
    private String groupName;
}
