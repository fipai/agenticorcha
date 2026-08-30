package com.nxin.chatbot.digital.event;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;

/**
 * 物理删除 function 前携带的快照，或权限中心绑定失效清理快照，供同步推送。
 */
@Data
public class FunctionSyncDeletePayload implements Serializable {

    /**
     * 功能 id
     */
    private Long functionId;

    /**
     * 功能 code
     */
    private String code;

    /**
     * 功能名称
     */
    private String name;

    /**
     * 归属类型：1 系统级 / 2 用户级
     */
    private Integer ownerType;

    /**
     * 归属主体 id
     */
    private String ownerId;

    /**
     * 删除前更新时间，用作 source_updated_at
     */
    private Date updateTime;

    /**
     * 三方 push.status：默认 archived；权限中心绑定清理时为 deleted
     */
    private String remoteStatus;

    /**
     * 清理前的权限中心功能 id（binding_type=2 external_id），deleted 场景写入 push.function_id
     */
    private String permissionCenterFunctionId;

    @Serial
    private static final long serialVersionUID = 202606161003L;

    /**
     * 从 function 主档构建删除归档快照。
     *
     * @param detail 待删除的 function_detail，允许为 null
     * @return 快照；detail 为 null 时返回 null
     */
    public static FunctionSyncDeletePayload from(FunctionDetail detail) {
        if (detail == null) {
            return null;
        }
        FunctionSyncDeletePayload payload = new FunctionSyncDeletePayload();
        payload.setFunctionId(detail.getId());
        payload.setCode(detail.getCode());
        payload.setName(detail.getName());
        payload.setOwnerType(detail.getOwnerType());
        payload.setOwnerId(detail.getOwnerId());
        payload.setUpdateTime(detail.getUpdateTime() != null ? detail.getUpdateTime() : new Date());
        return payload;
    }

    /**
     * 权限中心功能已不存在、本地 UniSphere 绑定被清理时的同步快照。
     */
    public static FunctionSyncDeletePayload fromPermissionBindingRemoved(FunctionDetail detail,
        String permissionCenterFunctionId) {
        FunctionSyncDeletePayload payload = from(detail);
        if (payload == null) {
            return null;
        }
        payload.setRemoteStatus(ConstantsSystem.SKILL_SYNC_REMOTE_STATUS_DELETED);
        payload.setPermissionCenterFunctionId(StringUtils.trimToNull(permissionCenterFunctionId));
        payload.setUpdateTime(new Date());
        return payload;
    }
}
