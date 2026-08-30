package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.HumanExternalBinding;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface HumanExternalBindingDao {

    int insertSelective(HumanExternalBinding record);

    Integer getMaxSort(@Param("humanId") Long humanId, @Param("bindingType") Byte bindingType);

    List<HumanExternalBinding> selectActiveListByHumanIdAndBindingType(@Param("humanId") Long humanId,
            @Param("bindingType") Byte bindingType);

    /**
     * 批量查询多个数字人在某绑定类型下的有效行（按 human_id、sort、id 升序）。
     * <p>{@code binding_type=2}（UniSphere）业务上每 {@code human_id} 仅一行；多行时由调用方或 SQL 取定一条。</p>
     */
    List<HumanExternalBinding> selectActiveListByHumanIdsAndBindingType(@Param("humanIds") List<Long> humanIds,
            @Param("bindingType") Byte bindingType);
}
