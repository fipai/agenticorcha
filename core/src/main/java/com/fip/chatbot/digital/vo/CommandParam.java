package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.CommandGroup;
import lombok.Data;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @Description: 指令查询
 * @Author: wenyongyuan
 * @Date: 2023/8/14
 **/
@Data
@ToString(callSuper = true)
public class CommandParam implements Serializable {
    @Serial
    private static final long serialVersionUID = 1691983048000L;

    /**
     *分类id 0表示全部
     */
    private String groupIdStr;

    /**
     * 起始index
     */
    private int startIndex = 0;

    /**
     * 数字人code
     */
    private String code;

    /**
     * 获取数据条数
     */
    private int dataSize = 100;

    private int endIndex;

    public int getEndIndex() {
        return startIndex + dataSize - 1;
    }

    /**
     * 指令分类列表
     */
    public List<CommandGroup> commandGroupList;

    /**
     * 数字人id
     */
    public Long humanId;

    public void setEndIndex(int endIndex) {
        this.endIndex = endIndex;
    }
}
