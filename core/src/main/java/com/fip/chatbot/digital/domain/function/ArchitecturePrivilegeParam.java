package com.nxin.chatbot.digital.domain.function;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.io.Serial;
import java.io.Serializable;
import lombok.Data;

/**
 * 架构权限树子节点查询参数（开放平台转发）。
 */
@Data
public class ArchitecturePrivilegeParam implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 集团 ID（对应开放平台 query：group_id）
     */
    private String groupId;

    /**
     * 域 ID
     */
    private String domain;

    /**
     * 权限树节点 id；自第 {@link #level} 层起向下检索（含更深层），按广度优先返回首个匹配节点
     */
    private String nodeId;

    /**
     * 从 1 起的层号：第 1 层为 data 顶层，第 2 层为顶层各节点的 children，以此类推；匹配从该层起向子树延伸
     */
    private Integer level;

    /**
     * 可选；传入非空时，在命中 {@link #nodeId} 的节点子树中，返回所有 {@code node_type} 与该值相等的节点（不限一级子节点）
     */
    @JsonProperty("node_type")
    @JsonAlias("nodeType")
    private String nodeType;
}
