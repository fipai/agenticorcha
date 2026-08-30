package com.nxin.chatbot.llm.dto.message;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.HashMap;
import java.util.List;

/**
 * @Description: 预警消息
 * @Author: wenyongyuan
 * @Date: 2023/12/26
 **/
@Data
public class AlarmMessageDto implements Serializable {

    @Serial
    private static final long serialVersionUID = -1703587063000L;

    /**
     * 消息前缀
     */
    private String messagePrefix;

    /**
     * 预警信息
     */
    private String warningMessageDesc;

    /**
     * 预警耳号
     */
    private String warningEarNumber;

    /**
     * 生产提示desc
     */
    private String productMessageDesc;

    /**
     *生产替提示耳号
     */
    private String productEarNumber;

    /**
     * 预警信息list（包含信息和数量）--预警类型
     */
    private List<String> warningMessageList;
    /**
     * name:count  --预警类型
     * 待淘汰:20
     */
    private HashMap<String,String> warningNameCountMap;


    /**
     * 预警信息list（包含信息和数量）--生产提示类型
     */
    private List<String> productMessageList;
    /**
     * name:count  --生产提示类型
     * 待淘汰:20
     */
    private HashMap<String,String> productNameCountMap;




}
