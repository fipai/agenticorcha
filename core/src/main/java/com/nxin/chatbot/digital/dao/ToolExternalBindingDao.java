package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.ToolExternalBinding;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ToolExternalBindingDao {
    int deleteByPrimaryKey(Long id);

    int insertSelective(ToolExternalBinding record);

    ToolExternalBinding selectByPrimaryKey(Long id);

    List<ToolExternalBinding> selectActiveListByToolIdAndBindingType(@Param("toolId") Long toolId,
            @Param("bindingType") Byte bindingType);

    List<ToolExternalBinding> selectActiveListByToolIdsAndBindingType(@Param("toolIds") List<Long> toolIds,
            @Param("bindingType") Byte bindingType);

    /**
     * 按 external_id 批量查询有效绑定行（binding_type=?、status=1）。
     */
    List<ToolExternalBinding> selectActiveListByExternalIdsAndBindingType(
        @Param("externalIds") Collection<String> externalIds, @Param("bindingType") Byte bindingType);
}
