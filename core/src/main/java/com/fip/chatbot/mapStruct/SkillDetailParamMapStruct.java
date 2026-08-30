package com.nxin.chatbot.mapStruct;

import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.domain.SkillDetailParam;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper
public interface SkillDetailParamMapStruct {
    SkillDetailParamMapStruct INSTANCE = Mappers.getMapper(SkillDetailParamMapStruct.class);


    SkillDetail toEntity(SkillDetailParam skillDetailParam);
}
