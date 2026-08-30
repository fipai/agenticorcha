package com.nxin.chatbot.digital.service;


import com.nxin.chatbot.digital.domain.ExpertMindsetType;
import com.nxin.chatbot.digital.domain.ExpertMindsetTypeParam;
import com.nxin.common.entity.SysResult;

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
