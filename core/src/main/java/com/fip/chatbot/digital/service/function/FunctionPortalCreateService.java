package com.nxin.chatbot.digital.service.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.SkillSaveRequest;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface FunctionPortalCreateService {

    /**
     * 按系统 code 查询门户技能编辑详情（含 state、createState、processDescEmpty、processSummary；不返回 processDesc）。
     */
    SkillSaveRequest getDetailByCode(String code);

    /**
     * 保存或更新技能并返回前端响应体（code、state、createSkillSkillId）。
     */
    SysResult saveOrUpdate(SkillSaveRequest request, Long boId, String cookieHeader);

    /**
     * 获取创建技能的 skillId（原接口 / 默认）。
     */
    Long resolveCreateSkillSkillId();

    /**
     * 按 {@code dataset_fetch_mode} 选择 Apollo 配置的创建技能 id：1 → {@code create.skill.skill.id}，2 → {@code create.skill.datahub.skill.id}。
     */
    Long resolveCreateSkillSkillId(Integer datasetFetchMode);

    /**
     * 发布技能：写入沙箱 process_desc tar 包，并将 lifecycle state 置为已发布。
     */
    SysResult<?> publishSkill(String code, Long loginUserBoId, JSONObject param);

    /**
     * 门户删除技能：系统级物理删，个人级逻辑删（state=-1）。
     *
     * @param code 技能系统 code
     * @param boId 当前登录用户 boId
     */
    SysResult<?> deleteSkill(String code, Long boId);

    /**
     * 是否允许门户删除（与 {@link #deleteSkill} 准入校验一致）；已删除或参数无效时返回 false。
     */
    boolean isPortalDeleteAllowed(FunctionDetail detail, Long operatorBoId);

    /**
     * 批量填充 {@code allowDelete}（与 {@link #deleteSkill} 准入校验一致；内部合并 DB 查询）。
     */
    void enrichPortalDeleteAllowed(List<FunctionSimpleDetailVo> items, Long operatorBoId);

}
