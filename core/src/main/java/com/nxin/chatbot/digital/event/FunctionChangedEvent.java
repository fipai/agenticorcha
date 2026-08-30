package com.nxin.chatbot.digital.event;

import java.io.Serial;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * function 写路径变更事件，触发第三方技能增量同步。
 */
@Getter
public class FunctionChangedEvent extends ApplicationEvent {

    @Serial
    private static final long serialVersionUID = 202606161004L;

    /**
     * 变更的 function 主键；删除场景下与 deletePayload.functionId 一致
     */
    private final Long functionId;

    /**
     * 物理删除前快照；非删除场景为 null
     */
    private final FunctionSyncDeletePayload deletePayload;

    /**
     * @param source         事件发布方
     * @param functionId     功能主键
     * @param deletePayload  删除快照，非物理删除时传 null
     */
    public FunctionChangedEvent(Object source, Long functionId, FunctionSyncDeletePayload deletePayload) {
        super(source);
        this.functionId = functionId;
        this.deletePayload = deletePayload;
    }
}
