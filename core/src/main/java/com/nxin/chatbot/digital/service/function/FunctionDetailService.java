package com.nxin.chatbot.digital.service.function;


import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.domain.param.FunctionSquareParam;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.digital.vo.HomepageFunctionDetailVo;
import com.nxin.common.entity.SysResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 管理：function detail
 */
public interface FunctionDetailService {

    /**
     * 新增function detail
     *
     * @return 列表
     */
    SysResult<?> insertFunction(FunctionDetailParam param, Long boId);


    /**
     * 管理：分页查询function detail page list
     *
     * @return 列表
     */
    SysResult<?> getManageFunctionDetailPageList(FunctionDetailParam functionDetailParam, Long operatorBoId,
        String cookieHeader);

    /**
     * 将技能（function_detail）注册到 UniSphere，并在 {@code function_external_binding} 中写入 binding_type=2。
     * <p>注册前若已存在有效绑定则失败；业务域与功能分类取自 Apollo 配置项。</p>
     *
     * @param functionId           功能主键
     * @param operatorBoId         操作人 boId
     * @param cookie   门户完整 {@code Cookie} 请求头，用于换取架构 PDPI 令牌后调用 UniSphere
     * @return 成功时 data 含 bindingId、uniSphereExternalId 等
     */
    SysResult<?> registerSkillToUniSphere(Long functionId, Long operatorBoId, String cookie);


    /**
     * 管理：分页查询function detail page list
     *
     * @return 列表
     */
    SysResult<?> getPortalFunctionDetailPageListByCategory(FunctionDetailParam functionDetailParam);

    /**
     * 管理：分页查询function detail page list
     *
     * @return 列表
     */
    SysResult<?> getFunctionDetailPageListWithHuman(FunctionDetailParam functionDetailParam, Long humanId);

    /**
     * 更新function detail
     *
     * @param param 功能参数
     * @return 更新结果
     */
    SysResult<?> updateFunction(FunctionDetailParam param, Long boId);


    /**
     * 更新function detail sort
     *
     * @param functionDetail 功能参数
     * @return 更新结果
     */
    SysResult<?> updateFunctionSort(FunctionDetail functionDetail);

    /**
     * 详情
     *
     * @param functionId 功能id
     * @param boId       业务id
     * @return 详情
     */
    SysResult<?> detail(Long functionId, Long boId);


    /**
     * 删除function detail
     *
     * @param code 功能code
     * @param boId 业务id
     * @return 删除结果
     */
    SysResult<?> deleteFunction(String code, Long boId);

    /**
     * 处理inParameters枚举值
     *
     * @param next  next
     * @param name  name
     * @return 处理结果
     */
    JSONObject handleInParametersEnumData(JSONObject next, String name);


    /**
     * 将function detail 置为无效
     *
     * @param functionDetail 功能参数
     * @param boId 业务id
     * @return 更新结果
     */
    SysResult<?> updateFunctionStatus(FunctionDetail functionDetail, Long boId);


    /**
     * 通过ids查询
     *
     * @param ids ids
     * @return 列表
     */
    List<JSONObject> selectByIds(String ids);



    int getNextOrder();

    FunctionDetail selectByCode(String code);

    /**
     * 按主键查询技能详情（带 Redis 缓存，策略与 {@link #selectByCode(String)} 一致）。
     *
     * @param id 技能主键
     * @return 实体；{@code id} 为 null 或不存在时返回 null
     */
    FunctionDetail selectById(Long id);

    /**
     * 按主键批量查询技能 Vo（含 function_property）；分批查库，后续可在此统一加缓存。
     *
     * @param functionIds 技能主键列表；null/空返回空列表
     * @return 与 {@code function_detail.id IN (...)} 一致；无数据时为空列表
     */
    List<FunctionDetailVo> selectVoListByIds(List<Long> functionIds);

    /**
     * 查询数字人技能广场列表
     * @param humanId 数字人id
     * @param param   查询参数
     * @return 列表
     */
    List<FunctionDetailVo> getHumanFunctionSquareList(Long humanId, FunctionSquareParam param);

     /**
      * 查询数字人爱思首页功能列表
      * @param humanId 数字人id
      * @param param   查询参数
      * @return 列表
      */
    List<HomepageFunctionDetailVo> getASHomepageFunctionList(Long humanId, FunctionSquareParam param);

     /**
      * 根据爱思首页功能id查询详情
      * @param humanId 爱思首页功能id
      * @param param 查询参数
      * @return 详情
      */
    List<FunctionDetailVo> getASHomepageAssociateFunctionList(Long humanId, FunctionSquareParam param);

    /**
     * 维护工具/数据集绑定时，将主档 {@code resource_bind_type} 与前端当前选择对齐；
     * 不删除对侧绑定数据；下发大模型时由 {@link com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo} 组装逻辑按类型裁剪列表。
     *
     * @param functionId       功能主键
     * @param resourceBindType 可选；为 {@code null} 时不调整（仍以库表为准）
     * @param operatorBoId     操作人 boId，写入主档 {@code update_bo_id} 时使用
     * @return {@code null} 表示成功；非空为可直接返回前端的错误说明
     */
    @Nullable
    String syncResourceBindTypeBeforeBinding(Long functionId, @Nullable Integer resourceBindType, @Nullable Long operatorBoId);


}
