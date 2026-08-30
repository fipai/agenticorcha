package com.nxin.chatbot.digital.service.architecture;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.domain.function.ArchitecturePrivilegeParam;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.UniSphereFunctionRegisterParam;
import com.nxin.chatbot.digital.enums.UniSphereCrudPositionalBit;
import com.nxin.common.entity.SysResult;

import java.util.List;

/**
 * 开放平台架构权限（PDPI、权限树）与 UniSphere 注册相关的业务封装。
 */
public interface ArchitecturePrivilegesService {

    /**
     * 管理端：先按门户 Cookie 换取架构 PDPI JWT（开放平台判定是否具备对应菜单/集团权限），再校验 payload 与
     * {@code exp}，最后携带 {@code Authorization} 调用 UniSphere「功能注册」。
     * <p>PDPI 的菜单 id、集团 id 取自 Apollo 配置项 {@code ai.brain.architecture.privileges.config} 中 JSON 的
     * {@code skillConfig.registerFunctionFunctionId} 与 {@code skillConfig.defaultGroupId}。</p>
     *
     * @param boId         当前登录用户 boId
     * @param cookieHeader 完整 {@code Cookie} 请求头
     * @param param        与 UniSphere 文档一致的注册体
     * @return 成功时 {@code data} 为下游 JSON 解析结果；失败时 {@code message} 说明原因
     */
    SysResult<?> registerFunctionForManage(Long boId, String cookieHeader, UniSphereFunctionRegisterParam param);

    /**
     * 门户 Cookie 在 Apollo {@code skillConfig.registerFunctionFunctionId} 功能点是否具备指定位权限。
     * <p>配置缺失、Cookie/令牌无效或 JWT 无 {@code permissions} 时返回 {@code false}。</p>
     *
     * @param cookieHeader 完整 {@code Cookie} 请求头
     * @param requiredBit  须满足的权限位（如 {@link UniSphereCrudPositionalBit#VIEW}、{@link UniSphereCrudPositionalBit#CREATE}）
     */
    boolean hasRegisterFunctionPermission(String cookieHeader, UniSphereCrudPositionalBit requiredBit, Long groupId, Long enterpriseId);

    /**
     * 门户 Cookie 在 Apollo {@code skillConfig.registerPersonSkillFunctionId} 功能点是否具备指定位权限。
     * <p>配置缺失、Cookie/令牌无效或 JWT 无 {@code permissions} 时返回 {@code false}。</p>
     *
     * @param cookieHeader 完整 {@code Cookie} 请求头
     * @param requiredBit  须满足的权限位（如 {@link UniSphereCrudPositionalBit#CREATE}）
     */
    boolean hasRegisterPersonSkillPermission(String cookieHeader, UniSphereCrudPositionalBit requiredBit, Long groupId, Long enterpriseId);

    /**
     * 管理端列表/按钮显隐：当前用户是否具备「注册到权限中心」所需权限。
     * <p>与 {@link #registerFunctionForManage} 内权限校验一致：读取 {@code skillConfig.defaultGroupId}，
     * 校验 {@code registerFunctionFunctionId} 功能点的 {@link UniSphereCrudPositionalBit#CREATE} 位。</p>
     *
     * @param cookieHeader 完整 {@code Cookie} 请求头
     */
    boolean canRegisterFunctionForManage(String cookieHeader);

    /**
     * 管理端列表/协助编辑：当前用户是否具备「协助编辑用户端技能」权限。
     * <p>读取 {@code skillConfig.defaultGroupId}，校验 {@code skillConfig.assistEditSkillFunctionId}
     * 功能点的 {@link UniSphereCrudPositionalBit#CREATE} 位（与注册按钮一致，按权限中心实际赋权）。</p>
     *
     * @param cookieHeader 完整 {@code Cookie} 请求头
     */
    boolean canAssistEditSkillForManage(String cookieHeader);

    /**
     * 查询当前用户是否具备注册系统级、个人级技能的新增权限（均取 {@link UniSphereCrudPositionalBit#CREATE}）。
     * <p>功能点 id 分别来自 Apollo {@code skillConfig.registerFunctionFunctionId}、
     * {@code skillConfig.registerPersonSkillFunctionId}。</p>
     *
     * @param cookieHeader 完整 {@code Cookie} 请求头
     * @return {@code data.registerSystemSkill}、{@code data.registerPersonSkill} 为布尔值
     */
    JSONObject queryRegisterSkillPermissions(String cookieHeader, FunctionAIBrainParam param);

    /**
     * 管理端：当前用户是否可新建系统归属技能（Apollo {@code skillConfig.manage.system.skill.creator.bo.ids}）。
     *
     * @param boId 当前登录用户 boId
     */
    boolean canManageCreateSystemSkill(Long boId);

    /**
     * 管理端创建页归属下拉权限；个人固定 {@code true}，系统看 Apollo 名单。
     *
     * @param boId 当前登录用户 boId
     * @return {@code data.registerPersonSkill}、{@code data.registerSystemSkill}
     */
    SysResult<?> getManageSkillCreatePermissions(Long boId);

    /**
     * 管理端：在本地功能已校验通过的前提下，从 Apollo {@code skillConfig} 读取 {@code businessDomainRels}、
     * {@code functionCategoryRels}，调用 {@link #registerFunctionForManage} 将技能注册到 UniSphere，解析下游响应中的外部功能主键，
     * 写入 {@code function_external_binding}，并失效按 functionId 缓存的技能元数据。
     *
     * @param detail        本地功能详情（用于组装注册体）
     * @param functionId    本地功能主键
     * @param operatorBoId  操作人 boId
     * @param cookieHeader  完整 {@code Cookie} 请求头
     * @return 成功时 {@code data} 含 {@code bindingId}、{@code uniSphereExternalId}；失败语义与原先 {@code FunctionDetailServiceImpl} 内实现一致
     */
    SysResult<?> invokeUniSphereRegisterAndPersistBinding(FunctionDetail detail, Long functionId, Long operatorBoId,
        String cookieHeader);

    /**
     * 管理端：将数字人注册到 UniSphere（调用下游与技能同源），从 {@code skillConfig.humanCategoryRels} 读取分类关联；
     * **不写**本地表，仅返回 {@code uniSphereExternalId}，由 {@link com.nxin.chatbot.digital.service.DigitalHumanService} 写入
     * {@code human_external_binding}。
     *
     * @param human          数字人（名称、code 用于组装注册体）
     * @param humanId        数字人主键（用于日志与排障）
     * @param operatorBoId   操作人 boId
     * @param cookieHeader   完整 {@code Cookie} 请求头
     * @return 成功时 {@code data.uniSphereExternalId} 非空
     */
    SysResult<?> invokeUniSphereRegisterForDigitalHuman(DigitalHuman human, Long humanId, Long operatorBoId,
        String cookieHeader);

    /**
     *
     * API Key 网关：{@code X-API-Key}、query {@code userid}，不依赖门户 Cookie；基址与密钥见 Apollo
     * {@code open.architecture.privileges.list.api-key.base-url}、{@code open.architecture.privileges.list.api-key}。
     *
     * @param userId 开放平台用户维度 query（{@code userid}）
     * @param param    集团、域、节点、层号与可选 {@code node_type}
     * @return 子节点或按类型过滤的列表；配置缺失、参数不全或下游失败时可能为空列表
     */
    List<JSONObject> listFirstLevelChildrenByNodeIdWithApiKey(Long userId, ArchitecturePrivilegeParam param);

    /**
     * 门户 AI 首页等：从 Apollo {@code ai.brain.architecture.privileges.config} 的 {@code skillConfig} 读取
     * {@code businessDomainRels}、{@code functionCategoryRels}，按 {@code groupId} 请求权限树，返回第 1 层命中节点的一级子节点。
     *
     * @param userId
     * @param groupId                      集团 id（对应权限接口 query {@code group_id}）
     * @param relatedLog   表示来源；允许 {@code null}
     * @return 子节点列表；配置缺失、参数不全或下游失败时返回空列表
     */
    List<JSONObject> listUserArchitectureFunctions(Long userId, Long groupId,
        String relatedLog);

    /**
     * 门户数字人：与 {@link #listUserArchitectureFunctions} 流程相同，唯 Apollo {@code skillConfig} 根节点取自
     * {@code humanCategoryRels}（数字人 UniSphere 挂载树），仅返回 {@code node_type=privilege} 叶子扁平列表。
     * <p>结果按 {@code userId}、{@code groupId} 做 Redis 短缓存（默认 5 分钟 TTL），过期仅依赖 Redis。</p>
     *
     * @param userId     开放平台用户 id
     * @param groupId    集团 id
     * @param relatedLog 调用来源，可 {@code null}
     */
    List<JSONObject> listUserArchitectureHumanPrivilegesWithCache(Long userId, Long groupId, String relatedLog);

    /**
     * 门户技能：与 {@link #listUserArchitectureFunctions} 同源（同一 {@code skillConfig} 根节点），但不传 {@code nodeType}，
     * 返回命中节点下的一级子节点列表，元素内保留嵌套 {@code children}（权限树完整子树形态）。
     *
     * @param userId     开放平台用户 id
     * @param groupId    集团 id
     * @param relatedLog 调用来源标识，可 {@code null}
     * @return 一级子节点列表；配置缺失或参数不全时抛 {@link IllegalArgumentException}（与 {@link #listUserArchitectureFunctions} 一致）
     */
    List<JSONObject> treeUserArchitectureFunctions(Long userId, Long groupId, String relatedLog);
    /**
     * 与 {@link #listUserDataset(Long, Long)} 同源，结果经 Redis 短缓存；缓存键与 {@code userId}、{@code groupId}、
     * {@code conversationId} 绑定，过期仅依赖 TTL（不在 key 中编码时间片）。
     * <p>若 {@code conversationId} 为空或空白，则不使用缓存，等价于直接调用 {@link #listUserDataset(Long, Long)}。</p>
     *
     * @param userId          开放平台用户 id
     * @param groupId         集团 id
     * @param conversationId  会话 id（用于隔离缓存；空白则绕过缓存）
     * @return 数据集节点列表
     */
    List<JSONObject> listUserDatasetWithCache(Long userId, Long groupId, String conversationId);

    /**
     * 返回的用户有权限的数据集（平铺开，并且筛选了只能是数据集不能是数据集分类）
     * @param userId
     * @param groupId
     * @param conversationId
     * @return
     */
    List<String> listUserDatasetCodesWithCache(Long userId, Long groupId, String conversationId);

    /**
     * 用户在集团下有权限的数据集权限树（含分类节点与嵌套 {@code children}），
     * 数据来自架构 PDPI 与 Apollo {@code skillConfig.datasetParentNodeId}（原接口，默认）。
     *
     * @param userId  开放平台用户 id
     * @param groupId 集团 id
     * @return 一级子节点列表（树形）；配置缺失或参数不全时抛 {@link IllegalArgumentException}
     */
    List<JSONObject> treeUserDataset(Long userId, Long groupId);

    /**
     * 用户在集团下有权限的数据集权限树；可选按 ApiSet 批量检查 privilege 叶子是否含 mock 数据。
     *
     * @param userId           开放平台用户 id
     * @param groupId          集团 id
     * @param checkMockData    为 {@code true} 时对 {@code node_type=privilege} 节点回填 {@code has_mock_data}
     * @param cookieHeader     门户完整 {@code Cookie}；{@code checkMockData=true} 时用于换取 PDPI token
     * @param enterpriseId     PDPI query {@code e}；可 {@code null}（服务端按 {@code 0} 处理）
     * @param datasetFetchMode {@code 1}/null 用 {@code skillConfig.datasetParentNodeId}；
     *                         {@code 2} 用 {@code skillConfig.newDatasetParentNodeId}
     * @return 一级子节点列表（树形）
     */
    List<JSONObject> treeUserDataset(Long userId, Long groupId, Boolean checkMockData, String cookieHeader,
        Long enterpriseId, Integer datasetFetchMode);

    /**
     * 基于 {@link #treeUserDataset} 的树结果，按门户首页规则展平为「顶级目录 + 末级 privilege」形态。
     *
     * @param userId  开放平台用户 id
     * @param groupId 集团 id
     * @return 展平后的选项树
     */
    List<JSONObject> treeUserDatasetOfFlatten(Long userId, Long groupId);

    /**
     * 管理端列表/按钮显隐：当前用户是否具备「工具注册到权限中心」所需权限。
     * <p>读取 {@code toolConfig.defaultGroupId}，校验 {@code registerToolFunctionId} 功能点的 CREATE 位。</p>
     */
    boolean canRegisterToolForManage(String cookieHeader);

    /**
     * 管理端：先按门户 Cookie 换取架构 PDPI JWT，再调用 UniSphere「功能注册」。
     * <p>PDPI 的菜单 id、集团 id 取自 Apollo {@code toolConfig.registerToolFunctionId} 与 {@code toolConfig.defaultGroupId}。</p>
     */
    SysResult<?> registerToolForManage(Long boId, String cookieHeader, UniSphereFunctionRegisterParam param);

    /**
     * 管理端：在本地工具已校验通过的前提下，从 Apollo {@code toolConfig} 读取关联关系，
     * 调用 {@link #registerToolForManage} 将工具注册到 UniSphere，解析响应中的外部功能主键，
     * 写入 {@code tool_external_binding}。
     */
    SysResult<?> invokeUniSphereRegisterAndPersistToolBinding(SkillDetail detail, Long toolId, Long operatorBoId,
        String cookieHeader);

    /**
     * 用户在集团下有权限的工具权限树（含分类节点与嵌套 {@code children}），
     * 数据来自架构 PDPI 与 Apollo {@code toolConfig.toolCategoryRels}；
     * {@code node_type=privilege} 节点按 {@code id} 反查 {@code tool_external_binding} 并挂载 {@code toolId}；
     * 仅挂载本地 {@code skill_detail.status=true}（已启用）的工具（绑定查询联查过滤），已下线工具不返回。
     */
    List<JSONObject> treeUserTool(Long userId, Long groupId);

}
