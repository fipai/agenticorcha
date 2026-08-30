package com.fip.chatbot.mapStruct;

import com.fip.chatbot.digital.domain.SkillDetail;
import com.fip.chatbot.digital.domain.SkillDetailParam;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper
public interface SkillDetailParamMapStruct {
    SkillDetailParamMapStruct INSTANCE = Mappers.getMapper(SkillDetailParamMapStruct.class);


    SkillDetail toEntity(SkillDetailParam skillDetailParam);
}
