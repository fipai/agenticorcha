package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam;
import com.nxin.chatbot.digital.domain.PublicAccountParam;
import com.nxin.chatbot.digital.domain.param.HumanAppearanceParam;
import com.nxin.chatbot.digital.vo.DigitalHumanAccountBriefVo;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface DigitalHumanService {

    /**
     * 1、管理：列表查询接口
     *
     * @param digitalHuman 参数
     * @return 列表
     */
    SysResult<?> getManageDigitalHumanList(DigitalHuman digitalHuman);

    /**
     * 2、管理：新增接口
     *
     * @param digitalHuman 参数
     * @return 成功/失败
     */
    SysResult<?> addDigitalHuman(DigitalHuman digitalHuman);

    /**
     * 3、管理：编辑接口
     *
     * @param digitalHuman 参数
     * @return 成功/失败
     */
    SysResult<?> updateDigitalHuman(DigitalHuman digitalHuman);

    /**
     * 4、管理：删除接口
     *
     * @param ids      数字人id
     * @param boId     用户id
     * @param userName userName
     * @return 删除信息
     */
    SysResult<?> deleteDigitalHuman(List<Long> ids, Long boId, String userName);

    /**
     * 详情查询接口
     *
     * @param id 数字人id
     * @return 详情
     */
    DigitalHuman getHumanCache(Long id);

    /**
     * 管理：详情查询接口（没有形象等数据）
     * @param id
     * @return
     */
    DigitalHuman getHumanOfManage(Long id);
    /**
     * 核心:会话获取数字人信息接口
     */
    DigitalHuman getDigitalHumanCacheByAccountId(Long parseLong);

    /**
     * 通过feedbackid获取缓存的数字人信息(最后走的是哪个 兼容了@的情况)
     *
     * @param feedbackId feedbackId
     * @return DigitalHuman
     */
    DigitalHuman getChannelDigitalHumanCacheByFeedbackId(String feedbackId);

    /**
     * 删除数字人code list cache
     */
    void delCacheOfHumanAllCode();
    /**
     * 编辑数字人形象
     * @param humanAppearanceParam
     * @param loginBoId
     */
    SysResult addOrUpdateHumanAppearance(HumanAppearanceParam humanAppearanceParam, Long loginBoId);


    /**
     * 获取数字人形象设置
     * @param humanId
     * @return
     */
    HumanAppearanceParam getHumanManageAppearance(Long humanId);
    /**
     * 管理：编辑知识库召回类型
     *
     * @param digitalHuman 参数
     * @return 成功/失败
     */
    SysResult<?> updateDigitalHumanKnowledgeType(DigitalHuman digitalHuman);

    /**
     * ---------------------前台接口开始--------------------
     * 1、前台：数字人列表
     *
     * @param digitalHuman 参数
     * @return 数字人列表
     */
    SysResult<?> getPortalDigitalHumanList(DigitalHuman digitalHuman);

    /**
     * 2、前台：获取BusinessType all
     * @param boId boId
     * @return BusinessType
     */
    SysResult<?> getPortalDigitalHumanAllBusinessType(Long boId);

    /**
     * 3、前台：获取附属数字人BusinessType all
     * @param boId boId
     * @return BusinessType all
     */
    SysResult<?> getPortalAffiliateDigitalHumanBusinessType(Long boId, String humanCode);

    SysResult<?> addPortalDigitalHuman(DigitalHuman digitalHuman);

    SysResult<?> updatePortalDigitalHuman(DigitalHuman digitalHuman);

    SysResult<?> deletePortalDigitalHuman(List<Long> ids, Long boId, String userName);

    /**
     *7、前台：数字人详情
     *
     * @param id id
     * @return 数字人详情
     */
    DigitalHuman getPortalHumanCache(Long id);

    /**
     * 8、前台：通过code获取数字人详情询接口
     *
     * @param code 数字人code
     * @return 详情
     */
    DigitalHuman getPortalDigitalHumanByCode(String code);

    /**
     * 9、前台：通过公众号获取数字人详情
     *
     * @param accountId accountId
     * @return 数字人详情
     */
    DigitalHuman getPortalDigitalHumanByAccountId(Long accountId);

    /**
     * 通过boId获取缓存的数字人信息
     * @param boId boId
     * @return 数字人详情
     */
    DigitalHuman getDigitalHumanCacheByBoId(String boId);

    /**
     * 数字人codeList（即企联网配置菜单列表）
     * @return codeList
     */
    SysResult<?> getPortalDigitalHumanAllCodeList();

    /**
     * 11、通过传入的公众号id 匹配数字人 并校验企联网权限
     * @param publicAccountParam publicAccountParam
     * @return SysResult
     */
    SysResult<?> getAuthorizedAccountList(PublicAccountParam publicAccountParam);

    /**
     * 12、查找 轮次功能状态
     *
     * @param code 数字人code
     * @param roundId 轮次id
     * @return 轮次状态
     */
    SysResult<?> getHumanRoundFunctionState(String code, String roundId);

    /**
     * 13、前台: 附属数字人列表
     * @param digitalHuman 数字人参数
     * @return 数字人列表
     */
    SysResult<?> getPortalDigitalHumanAffiliateList(DigitalHuman digitalHuman);

    /**
     * 获取数字人所有的附属数字人（不带主数字人）
     * @param humanCode
     * @return
     */
    List<DigitalHuman> getHumanAllAffiliate(String humanCode);
    /**
     * 13、前台: 附属数字人列表（同时返回主数字人）
     * @param digitalHuman 数字人参数
     * @return 数字人列表
     */
    SysResult<?> getPortalDigitalHumanAffiliateListV2(DigitalHuman digitalHuman);

    /**
     * 门户：附属数字人列表（仅保留用户在「数字人挂载」架构树下具备 privilege 且与该附属人
     * {@code human_external_binding}（{@code binding_type=2}，每人仅一行）的 {@code external_id} 一致）。
     * 成功时 {@code data} 为 **数组**：元素类型
     * {@link com.nxin.chatbot.digital.vo.HumanUniSphereExternalRow.AffHuman}（含 {@code externalId}），**不分页**；
     * 条数即 {@code data.length}，不再包一层 {@code countTotal}/{@code list}。
     *
     * @param param 须含主数字人 {@code code}（与 {@link com.nxin.chatbot.digital.domain.function.FunctionAIBrainParam#getCode} 一致）；可选 {@code businessType}、{@code listShow}
     * @param userId  当前用户 boId
     * @param groupId 集团 id（权限树维度）
     */
    SysResult<?> getPortalDigitalHumanAffiliateListByArchitecturePermission(FunctionAIBrainParam param, Long userId,
        Long groupId);

    /**
     * 14、前台：获取数字人头像集合
     * @param boId boId
     * @return 数字人头像集合
     */
    SysResult<?> getPortalDigitalHumanFigureMap(Long boId);

    /**
     * 15、前台：根据systemId获取数字人列表
     * @param digitalHuman digitalHuman
     * @return 数字人列表
     */
    SysResult<?> getPortalDigitalHumanListBySystemId(DigitalHuman digitalHuman);

    /**
     * 管理端：将数字人注册到 UniSphere，并写入 human_external_binding。
     *
     * @param humanId       数字人主键
     * @param operatorBoId  操作人 boId
     * @param cookieHeader  门户完整 Cookie 请求头
     * @return 成功时 data 含 bindingId、uniSphereExternalId
     */
    SysResult<?> registerHumanToUniSphere(Long humanId, Long operatorBoId, String cookieHeader);

    /**
     * 对外：按公众号 account_id 查询有效数字人基本信息列表（Redis 分布式缓存，未命中再查库）；无匹配时返回空列表。
     *
     * @param accountId 公众号 account_id
     */
    List<DigitalHumanAccountBriefVo> listPortalDigitalHumanBriefByAccountIdFromCacheOrDb(Long accountId);
}
