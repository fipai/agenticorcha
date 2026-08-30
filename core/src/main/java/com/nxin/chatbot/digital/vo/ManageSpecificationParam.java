package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.Command;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serializable;

/**
 * @Description: 版本后台管理参数
 * @Author: wenyongyuan
 * @Date: 2024/05/13 16:51:20
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class ManageSpecificationParam extends Command implements Serializable {

}
