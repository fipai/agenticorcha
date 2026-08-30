package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.digital.vo.FunctionExternalBindingActiveVo;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface FunctionExternalBindingDao {
    int deleteByPrimaryKey(Long id);

    int insert(FunctionExternalBinding record);

    int insertSelective(FunctionExternalBinding record);

    FunctionExternalBinding selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(FunctionExternalBinding record);

    int updateByPrimaryKey(FunctionExternalBinding record);

    Integer getMaxSort(@Param("functionId") Long functionId, @Param("bindingType") Byte bindingType);

    int softDeleteActiveByFunctionIdAndBindingType(@Param("functionId") Long functionId,
            @Param("bindingType") Byte bindingType,
            @Param("updateBy") Long updateBy);

    /**
     * 物理删除该功能下某绑定类型的全部行（含已软删）。
     * <p>用于「整体替换」：唯一索引 {@code idx_func_ext_identity} 不含 {@code status}，仅软删后再插入相同
     * {@code (function_id,binding_type,external_id)} 会触发重复键。</p>
     */
    int deleteAllByFunctionIdAndBindingType(@Param("functionId") Long functionId,
            @Param("bindingType") Byte bindingType);

    /**
     * 物理删除指定三元组（含已软删行），避免在唯一索引下重复插入同 external_id。
     */
    int deleteByFunctionIdBindingTypeExternalId(@Param("functionId") Long functionId,
            @Param("bindingType") Byte bindingType,
            @Param("externalId") String externalId);

    int batchInsert(@Param("list") List<FunctionExternalBinding> list);

    List<FunctionExternalBinding> selectActiveListByFunctionIdAndBindingType(@Param("functionId") Long functionId,
            @Param("bindingType") Byte bindingType);

    List<FunctionExternalBinding> selectActiveListByFunctionId(Long functionId);

    FunctionExternalBinding selectActiveByFunctionTypeAndExternalId(@Param("functionId") Long functionId,
            @Param("bindingType") Byte bindingType,
            @Param("externalId") String externalId);

    /**
     * 批量查询指定功能在某种绑定类型下的有效行（同一 function 多行时由调用方取首条等策略）。
     */
    List<FunctionExternalBinding> selectActiveListByFunctionIdsAndBindingType(@Param("functionIds") List<Long> functionIds,
            @Param("bindingType") Byte bindingType);

    /**
     * 按外部主键集合反查有效绑定行，Map 的 key 为 {@code function_id}，便于对功能列表做交集过滤。
     * 同一 {@code function_id} 多行时保留排序最后一条（与列表查询 sort、id 顺序一致）。
     *
     * @param externalIds 外部主键集合；空或 null 时结果为空（SQL 恒假）
     * @param bindingType 绑定种类，UniSphere 场景传 {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE}
     */
    @MapKey("functionId")
    Map<Long, FunctionExternalBinding> selectActiveMapByExternalIdsAndBindingType(
            @Param("externalIds") Collection<String> externalIds,
            @Param("bindingType") Byte bindingType);

    /**
     * 与 {@link #selectActiveMapByExternalIdsAndBindingType} 条件一致，返回列表便于按 external_id 逐条写缓存。
     */
    List<FunctionExternalBinding> selectActiveListByExternalIdsAndBindingType(
            @Param("externalIds") Collection<String> externalIds,
            @Param("bindingType") Byte bindingType);

    /**
     * 与 {@link #selectActiveListByExternalIdsAndBindingType} 条件、排序一致，左联 {@code function_detail} 带出 icon 等扩展列。
     */
    List<FunctionExternalBindingActiveVo> selectActiveListWithDetailByExternalIdsAndBindingType(
            @Param("externalIds") Collection<String> externalIds,
            @Param("bindingType") Byte bindingType);
}