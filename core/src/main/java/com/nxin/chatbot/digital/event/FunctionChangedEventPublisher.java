package com.nxin.chatbot.digital.event;

import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import jakarta.annotation.Resource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 统一发布 function 变更事件，供技能同步 Listener 消费。
 */
@Component
public class FunctionChangedEventPublisher {

    @Resource
    private ApplicationEventPublisher applicationEventPublisher;

    /**
     * 发布普通变更事件（保存、更新、绑定、发布等）。
     *
     * @param functionId 功能主键，null 时忽略
     */
    public void publishChanged(Long functionId) {
        if (functionId == null) {
            return;
        }
        applicationEventPublisher.publishEvent(new FunctionChangedEvent(this, functionId, null));
    }

    /**
     * 物理删除前发布，携带快照供归档推送。
     *
     * @param detail 待删除的 function 主档，null 时忽略
     */
    public void publishDeleted(FunctionDetail detail) {
        if (detail == null) {
            return;
        }
        FunctionSyncDeletePayload payload = FunctionSyncDeletePayload.from(detail);
        applicationEventPublisher.publishEvent(new FunctionChangedEvent(this, detail.getId(), payload));
    }

    /**
     * 权限中心绑定被清理（远端功能已不存在）时发布，推送 status=deleted。
     */
    public void publishPermissionBindingRemoved(FunctionDetail detail, String permissionCenterFunctionId) {
        if (detail == null || detail.getId() == null) {
            return;
        }
        FunctionSyncDeletePayload payload = FunctionSyncDeletePayload.fromPermissionBindingRemoved(detail,
            permissionCenterFunctionId);
        if (payload == null) {
            return;
        }
        applicationEventPublisher.publishEvent(new FunctionChangedEvent(this, detail.getId(), payload));
    }
}
