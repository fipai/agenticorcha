package com.nxin.chatbot.digital.vo;

import java.io.Serial;
import java.io.Serializable;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.hibernate.validator.constraints.Length;

/**
 * AI 大脑门户创建/更新常用指令统一入参（不含 groupId，由服务端固定）。
 * <p>创建接口使用校验分组 {@link AiBrainCreate}；更新接口使用 {@link AiBrainUpdate}。</p>
 */
@Data
public class CommandAiBrainRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 创建场景勿传；更新场景必填 */
    @NotNull(message = "指令id不能为空", groups = AiBrainUpdate.class)
    private Long id;

    @NotBlank(message = "指令名不能为空", groups = {AiBrainCreate.class, AiBrainUpdate.class})
    @Length(max = 20, message = "指令名称最多20字", groups = {AiBrainCreate.class, AiBrainUpdate.class})
    private String name;

    @NotBlank(message = "指令内容不能为空", groups = {AiBrainCreate.class, AiBrainUpdate.class})
    @Length(max = 2000, message = "指令内容最多2000字", groups = {AiBrainCreate.class, AiBrainUpdate.class})
    private String summary;

    /** 创建指令时的参数校验分组 */
    public interface AiBrainCreate {
    }

    /** 更新指令时的参数校验分组 */
    public interface AiBrainUpdate {
    }
}
