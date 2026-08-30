package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.function.SkillSaveRequest;
import com.nxin.common.entity.SysResult;

/**
 * 管理端标准技能（含 tar 导入）创建/编辑。
 */
public interface ManageStandardSkillCreateService {

    /**
     * 管理端保存/更新标准技能：新建需上传 tar；与门户 save 校验独立（工具/数据集可都空）。
     *
     * @param request      与门户共用的 {@link SkillSaveRequest}，{@code processDesc} 为 Base64 tar
     * @param boId         当前操作人
     * @param cookieHeader CAS Cookie，用于归属权限校验
     */
    SysResult<?> saveOrUpdate(SkillSaveRequest request, Long boId, String cookieHeader);

    /**
     * 管理端协助编辑用户端技能（createMode=1）：只更新 process_desc/tar，不改基本信息与归属，不写 skill-meta。
     *
     * @param request      须含 code 与 processDesc
     * @param boId         当前操作人（试跑写管理员用户空间）
     * @param cookieHeader CAS Cookie，用于权限中心校验
     */
    SysResult<?> assistSaveOrUpdate(SkillSaveRequest request, Long boId, String cookieHeader);

    /**
     * 管理端技能详情：复用门户详情并补充 {@code createMode}、{@code processDesc}、{@code createSkillSkillId}。
     */
    SkillSaveRequest getDetailByCode(String code);

    /**
     * 协助编辑详情：校验协助权限与 createMode=1，并要求已有 process_desc。
     */
    SysResult<?> getAssistDetailByCode(String code, String cookieHeader);

    /**
     * 企业端标准技能保存：忽略入参 ownerType/ownerId/enterpriseId；
     * 强制 ownerType=3、ownerId=enterpriseId、org 字段、datasetFetchMode=LEGACY。
     * 不校验 Apollo 系统技能名单，不注册 UniSphere。
     */
    SysResult<?> saveOrUpdateForEnterprise(SkillSaveRequest request, Long boId,
        Long enterpriseId, Long groupOrgId);
}
