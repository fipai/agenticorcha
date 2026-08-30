package com.fip.chatbot.digital.service;


import com.fip.chatbot.digital.domain.ExpertMindsetType;
import com.fip.chatbot.digital.domain.ExpertMindsetTypeParam;
import com.fip.common.entity.SysResult;

import java.util.List;


/**
 * 管理：
 */
public interface ExpertMindsetTypeService {


    SysResult insertExpertMindset(ExpertMindsetTypeParam expertMindsetTypeParam);


    SysResult deleteExpertMindset(ExpertMindsetTypeParam expertMindsetTypeParam);


    SysResult getType(Long mindsetId);


    SysResult updateType(ExpertMindsetTypeParam expertMindsetTypeParam);



    SysResult getList(ExpertMindsetTypeParam param);


    List<ExpertMindsetType> initOptions();


}
