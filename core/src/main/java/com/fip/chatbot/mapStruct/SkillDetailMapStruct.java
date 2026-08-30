package com.nxin.chatbot.mapStruct;

import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.domain.SkillDetailParam;
import com.nxin.chatbot.digital.domain.SkillDetailVo;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

@Mapper
public interface SkillDetailMapStruct {
    SkillDetailMapStruct INSTANCE = Mappers.getMapper(SkillDetailMapStruct.class);


    @Mapping(target = "metabasePageIndex", ignore = true)
    @Mapping(target = "metabasePageSize", ignore = true)
    @Mapping(target = "inParametersList", ignore = true)
    @Mapping(target = "inParametersAnalysisList", ignore = true)
    @Mapping(target = "outParametersList", ignore = true)
    @Mapping(target = "canEdit", ignore = true)
    @Mapping(target = "sortDesc", ignore = true)
    default SkillDetailParam toParam(SkillDetail skillDetail) {
        return null;
    }


    @Mapping(target = "metabasePageIndex", ignore = true)
    @Mapping(target = "metabasePageSize", ignore = true)
    @Mapping(target = "inParametersList", ignore = true)
    @Mapping(target = "inParametersAnalysisList", ignore = true)
    @Mapping(target = "outParametersList", ignore = true)
    @Mapping(target = "canEdit", ignore = true)
    @Mapping(target = "sortDesc", ignore = true)
    default SkillDetailVo toVo(SkillDetail skillDetail) {
        return null;
    }

}
