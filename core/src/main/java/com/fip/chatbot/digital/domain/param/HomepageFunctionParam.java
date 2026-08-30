package com.nxin.chatbot.digital.domain.param;

import com.nxin.chatbot.digital.domain.function.HomepageFunction;
import java.io.Serial;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 首页功能查询/提交参数
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class HomepageFunctionParam extends HomepageFunction {

    /**
     * 状态过滤
     */
    private List<Integer> stateList;

    /**
     * 关键字（匹配名称/描述）
     */
    private String keyword;

    /**
     * 是否倒序排列
     */
    private boolean sortDesc;

    /**
     * 应用市场规格编码列表（bind_type=1）。更新时：null 表示不修改该项绑定；非 null（含空列表）表示全量替换。
     */
    private List<String> marketSpecCodeList;

    /**
     * 所属分组 id 列表（bind_type=2，对应 classification_type=1 的 homepage_function.id）。更新时语义同 {@link #marketSpecCodeList}。
     */
    private List<Long> classificationGroupIdList;

    @Serial
    private static final long serialVersionUID = 1697010538001L;
}

