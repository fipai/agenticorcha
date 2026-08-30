package com.nxin.chatbot.digital.service.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.vo.AIBrainPortalFunctionDetailVo;
import com.nxin.chatbot.digital.vo.FunctionCategoryListAllVo;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import com.nxin.chatbot.digital.vo.HomeFunctionOptionGroupVo;
import com.nxin.chatbot.system.domain.SysDictData;

import java.util.List;
import java.util.Set;

public interface FunctionAIBrainService {

    /**
     * 查询所有的业务分类(ai大脑的)
     *
     * @param param 可选 {@code search}/{@code keywords}/{@code name}：按技能名称或描述过滤 Tab（仅保留有匹配技能的分类）
     * @return 分类字典列表
     */
    List<SysDictData> selectAIBrainAllTypeList(FunctionAIBrainParam param);

    /**
     * 按首页技能分类分页查询 AI 大脑技能列表（门户）
     *
     * @param param 分页与首页分类等条件；可选 {@code name}（仅匹配名称）、{@code keywords}（匹配名称或描述），均为模糊查询
     * @return total、list
     */
    JSONObject getFunctionPageInfoByHomepageCategory(FunctionAIBrainParam param);

    /**
     * 查询当前用户已开通的 AI 大脑技能列表（门户，暂全量拉取后再扩展权限过滤）
     *
     * @param param 查询条件；可选 {@code name}、{@code keywords}，语义同 {@link #getFunctionPageInfoByHomepageCategory}
     * @return total、list
     */
    JSONObject getMyFunctionPageInfoByHomepageCategory(FunctionAIBrainParam param, Long userId);

    /**
     * 按「技能分类编码」查询技能简报列表（门户，不分页；与登录、权限无关）。
     * 条件为 {@code function_category.category_code} = {@code param.functionCategory}，且 {@code function_detail.state} 含 {@code 1}，
     * 与技能商店分页接口的「首页维度」不同，请勿与 {@code homepageTypeCategory} 混用。
     * 可选 {@code name}、{@code keywords}，模糊语义同 {@link #getFunctionPageInfoByHomepageCategory}。
     * 未传名称、关键词时按分类做短 TTL Redis 缓存；传入任一则视为搜索，不走缓存。
     *
     * @param param 须含非空 {@code functionCategory}
     * @return {@link FunctionDetailVo} 列表；无数据时为空列表
     */
    List<FunctionDetailVo> listSkillBriefsByFunctionCategory(FunctionAIBrainParam param);

    /**
     * 按技能分类编码查询当前用户可见的技能简报列表（门户，不分页）。
     * <p>默认：权限与 {@link #getHomeFunctionOptions} 一致，仅开放平台已开通技能。</p>
     * <p>Apollo {@code ai.brain.use-enterprise-skill=true}：企业功能树候选，不查
     * {@code functionCategory}、不校验订阅；{@code functionCategory} 仍必填作接口开关。须 {@code enterpriseId}。</p>
     * <p>两种模式均前置当前用户自建已发布技能（不按 {@code functionCategory} 过滤，置顶；与主列表按 id/code 去重）；
     * 最终仅保留 {@code function_detail.state=已发布}（与 options-tree / {@code general_skills_info} 口径一致）。</p>
     * 用户维度数据不走 Redis 分类缓存；可选 {@code isFarm} 与 {@link #listSkillBriefsByFunctionCategory} 相同。
     *
     * @param param  须含非空 {@code functionCategory} 与非空 {@code groupId}；企业模式下须 {@code enterpriseId}
     * @param userId 当前用户 boId
     * @param filterVersionType 非 null 时按 {@code function_detail.version_type} 过滤（如标准版 {@code 2}）；null 不过滤
     * @return 过滤并排序后的列表；无数据时为空列表
     */
    List<FunctionDetailVo> listArchitectureSkillBriefsByFunctionCategory(FunctionAIBrainParam param, Long userId,
        Integer filterVersionType);

    /**
     * 门户按技能分类返回当前用户可 @ 技能树：分类口径同 {@link #getHomeFunctionOptionsTree}（权限中心分类 + 前置「我的」），
     * 响应字段同 {@code /function/category/list-all}；无技能的首页分类节点不输出。
     * <p>缓存：不缓存权限剪枝树与组装过滤（exclude、{@code filterBoundSkill}）；仅缓存分类 function 精简行（12h）
     * 与用户自建两段（ownerType 2/1，300s）。失效见
     * {@link com.nxin.chatbot.digital.service.CacheManageService#deletePortalAIBrainSkillBriefByFunctionCategoryCache()}。</p>
     *
     * @param param  须 {@code functionCategory}/{@code categoryCode}、{@code groupId}
     * @param userId 当前用户 boId
     */
    FunctionCategoryListAllVo listAuthorizedCategoryHomepageFunctionTreeWithCache(FunctionAIBrainParam param,
        Long userId);

    /**
     * 查询当前用户在指定集团下已开通的 AI 大脑技能 id 集合。
     * <p>默认走权限中心 privilege → 本地绑定 → function_id；Apollo {@code env=dev} 且
     * {@code ai.brain.home.options-tree.use-local-ai-brain-skills=true} 时与
     * {@link #getHomeFunctionOptionsTree} 一致，跳过权限中心，返回本地 AI 大脑技能全集（联调/测试）。</p>
     * 开放平台返回的 privilege 列表由架构权限服务侧 Redis 短缓存；本方法每次将结合本地 {@code function_external_binding} 解析为功能 id，不再单独缓存解析结果。
     *
     * @param userId  用户 id
     * @param groupId 集团 id，不可为 null
     * @return 有权限绑定的功能/技能 id；无权限或配置异常时可能为空集合
     */
    Set<Long> getPermissionFunctionIds(Long userId, Long groupId);

    /**
     * 门户/LLM 下发 {@code general_skills_info} 用的 function_id 集合：
     * 企业模式（{@code ai.brain.use-enterprise-skill=true}）为企业功能树候选 ∩ 已订阅；
     * 否则为权限中心已开通；再 ∪ 用户自建已发布
     *（用户级 ownerType=2；系统级 ownerType=1 且 create_bo_id=当前用户，且不在权限集合内）
     * ∪（调用方 {@code useDefaultPermissionSkill=true} 时）
     * Apollo 默认系统技能。数字人 {@code digital_function} 绑定须另调
     * {@link #mergeAssociateHumanBoundSkillIds(Set, Long)}。
     * <p>同名 {@code skill_english_name} 冲突消解见 {@link com.nxin.chatbot.digital.support.GeneralSkillsMetaMergeRules}（个人级优先于系统级）。</p>
     * <p>{@code isFarm=true} 场级全量；{@code false}/未传为非场（自建段 SQL 剔场级，与 {@link #getHomeFunctionOptionsTree} 一致）。</p>
     *
     * @param userId  用户 id
     * @param groupId 集团 id，不可为 null
     * @param enterpriseId 企业 id；企业功能树模式下不可为 null
     * @param isFarm  是否场级视角，可为 null
     * @param useDefaultPermissionSkill 是否补充默认系统技能，仅 {@code true} 时生效
     * @param filterVersionType {@code function_detail.version_type} 过滤；{@code null} 不过滤
     * @return 合并去重后的功能 id；无数据时为空集合
     */
    Set<Long> getPortalGeneralSkillsFunctionIds(Long userId, Long groupId, Long enterpriseId, Boolean isFarm,
        Boolean useDefaultPermissionSkill, Integer filterVersionType);

    /**
     * 将数字人已绑定技能并入目标集合，取数与 {@code GET /api/manage/v1/digital/function/human/info} 一致
     *（{@code digital_function}，且关联 {@code function_detail.state}∈(1,2)）；{@code humanId} 为空时无操作。
     */
    void mergeAssociateHumanBoundSkillIds(Set<Long> skillIds, Long humanId);

    /**
     * Apollo {@link com.nxin.chatbot.common.constants.ConstantsSystem#DEFAULT_PERMISSION_SKILL_ID_LIST_APOLLO_KEY}
     * 配置的系统级默认技能 id 列表。
     *
     * @return 去重后的 id 列表；未配置或解析失败时为空列表
     */
    List<Long> listDefaultPermissionSkillIds();

    /**
     * 全量推荐技能简报列表（门户）：不按技能分类过滤，包含 {@code function_property.is_recommended=1} 且系统级、
     * 已绑定权限中心功能 id 的技能，按 {@code recommend_update_time} 倒序。短 TTL Redis 缓存，与分类列表缓存同失效策略。
     *
     * @return 无数据时为空列表
     */
    List<FunctionDetailVo> listRecommendedSkillBriefs();

    /**
     * 首页可 @ 的 AI 大脑技能选项列表（门户），按 {@link FunctionDetailVo#getHomepageFunctionNameStr()} 分组。
     *
     * @param param 查询条件；可选 {@code name}、{@code keywords}，语义同 {@link #getFunctionPageInfoByHomepageCategory}
     * @return 分组列表；分类出现顺序与扁平排序后首次出现顺序一致
     */
    List<HomeFunctionOptionGroupVo> getHomeFunctionOptions(FunctionAIBrainParam param, Long loginUserBoId);

    /**
     * 首页可 @ 的技能选项（门户，权限树形态）：含 {@code category} 与 {@code privilege} 嵌套 {@code children}。
     * 叶子有效条件为权限树节点 + {@code function_external_binding} 有效绑定，且本地
     * {@code function_detail.state=已发布}（与 {@code general_skills_info} 口径一致）；
     * 不按 AI 大脑/首页分类与 {@link #getHomeFunctionOptions} 同 SQL 取交集。
     * 可选 {@code filterBoundSkill} + {@code humanId} 时再限制为数字人已绑定技能；{@code isFarm=true} 场级全量，
     * {@code false}/未传为非场（剔除 {@code is_farm_function=1} 的技能）；为命中集合的 {@code privilege} 写入 {@code function_id}；
     * {@code category} 在子节点被裁空后移除。
     * <p>Apollo {@code env=dev} 且 {@code ai.brain.home.options-tree.use-local-ai-brain-skills=true} 时跳过权限中心，
     * 直接按技能归属 AI 大脑 + 首页功能分类组树（联调/测试；同样仅已发布）。</p>
     * <p>Apollo {@code ai.brain.use-enterprise-skill=true} 时改从企业功能树拉取，仅保留已订阅技能（须 {@code enterpriseId}）；
     * {@code filterVersionType} 非 null 时按 {@code function_detail.version_type} 过滤。关闭时仍走用户权限中心树。</p>
     * <p>Apollo {@code ai.brain.use-enterprise-skill.auto-subscribe-from-permission=true} 且企业功能树模式下，
     * 用户无任何有效订阅时按权限中心技能列表自动首订一次（Redis 短路 + 分布式锁，避免高频重复写库）。</p>
     *
     * @param param 查询条件；须含非空 {@code groupId}；企业功能树模式下须 {@code enterpriseId}
     * @param userId 当前用户 boId
     * @param filterVersionType 非 null 时按 {@code function_detail.version_type} 过滤（如标准版 {@code 2}）；null 不过滤
     * @return 树形根列表；无数据时为空列表
     */
    List<JSONObject> getHomeFunctionOptionsTree(FunctionAIBrainParam param, Long userId, Integer filterVersionType);

    /**
     * 查询 AI 大脑功能/技能详情（门户）：{@code selectVoDetail} + 首页分类补全后映射为 {@link AIBrainPortalFunctionDetailVo}。
     *
     * @param functionId 功能主键
     * @return 精简详情，不存在时可为 null
     */
    AIBrainPortalFunctionDetailVo getFunctionDetail(Long functionId);

    /**
     * 首页可 @ 的技能列表（平铺）：先"我的技能"（用户个人 ownerType=2，再系统级 ownerType=1 且 create_bo_id=当前用户，各段按更新时间倒序；
     * 与技能商店按 {@code code} 去重时保留靠前的「我的技能」），再"技能商店"（与 {@link #getHomeFunctionOptions} 同逻辑的已开通技能）。
     * 每个 item 的 {@code functionTypeName} 承载标签："我的技能" 或原分类名。
     *
     * @param param 查询条件
     * @param userId 当前用户 boId
     * @return 平铺列表
     */
    List<FunctionSimpleDetailVo> getMyFunctionOptions(FunctionAIBrainParam param, Long userId);

}
