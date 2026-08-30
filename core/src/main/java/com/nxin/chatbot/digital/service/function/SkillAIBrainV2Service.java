package com.nxin.chatbot.digital.service.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import java.util.List;

/**
 * AI 大脑门户 v2 技能列表（分页、订阅态等）。
 */
public interface SkillAIBrainV2Service {

    /**
     * 「我创建的」：仅当前用户自建技能（用户级 ownerType=2 + 系统级 ownerType=1 且 create_bo_id=当前用户），分页。
     * <p>可选 {@link FunctionAIBrainParam#getSearch()}：模糊匹配名称或描述；
     * {@link FunctionAIBrainParam#getVersionType()}：限定 {@code version_type}，不传则不过滤（v2 入口默认由 Controller 置为标准版）。</p>
     *
     * @return {@code total}、{@code list}（元素为 {@link com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo}）
     */
    JSONObject pageMyCreatedFunctionOptions(FunctionAIBrainParam param, Long userId);

    /**
     * 「企业技能」一级分类 Tab（全量，不分页）。
     * <p>绑定解析仅保留 {@code function_detail.state=已发布}；企业树有绑定但已下线时打日志，不参与搜索命中。</p>
     * <p>可选 {@link FunctionAIBrainParam#getSearch()}：按技能名称或描述过滤，仅返回有匹配技能的分类 Tab。</p>
     *
     * @param filterVersionType 非 null 时按 {@code function_detail.version_type} 过滤（如标准版 {@code 2}）；null 不过滤
     * @return 分类节点列表（含 {@code id}、{@code name}、{@code full_name}、{@code node_type=category}）
     */
    List<JSONObject> listEnterpriseFunctionCategories(FunctionAIBrainParam param, Integer filterVersionType);

    /**
     * 「企业技能」列表：企业功能树展平后的 privilege 叶子，附带订阅态，分页。
     * <p>仅返回已发布本地技能；企业树有绑定但已下线时打日志并剔除。</p>
     * <p>可选 {@link FunctionAIBrainParam#getSubscribed()}：{@code true} 仅已订阅，{@code false} 仅未订阅；
     * {@link FunctionAIBrainParam#getSearch()}：模糊匹配名称或描述。</p>
     *
     * @param filterVersionType 非 null 时按 {@code function_detail.version_type} 过滤（如标准版 {@code 2}）；null 不过滤
     * @return {@code total}、{@code list}
     */
    JSONObject pageEnterpriseFunctionList(FunctionAIBrainParam param, Long userId, Integer filterVersionType);

    /**
     * 「推荐技能」：与 v1 {@code /list/recommended} 同条件，支持分页。
     *
     * @return {@code total}、{@code list}（元素为 {@link com.nxin.chatbot.digital.vo.FunctionDetailVo}）
     */
    JSONObject pageRecommendedSkillBriefs(FunctionAIBrainParam param);
}
