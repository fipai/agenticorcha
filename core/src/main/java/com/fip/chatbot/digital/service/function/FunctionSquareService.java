package com.nxin.chatbot.digital.service.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;
import com.nxin.chatbot.digital.domain.param.FunctionSquareParam;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface FunctionSquareService {

    /**
     * 查询技能广场业务类型列表
     *
     * @return 业务类型列表
     */
    List<SysDictData> selectSquareTypeList(Integer tab);


    /**
     * 查询技能广场首页数据
     * @param param
     * @return
     */
    SysResult<?> getFunctionSquareHomePageOfBusinessType(FunctionSquareParam param);


     /**
     * 查询技能广场首页数据
     * @param tab
     * @param param
     * @return
     */
    SysResult<?> getFunctionSquareHomePageByTab(Integer tab, FunctionSquareParam param);



    /**
     * 查询技能广场我已经开通的功能列表
     * @param param
     * @return
     */
    JSONObject getFunctionSquareMyPageInfo(Integer tab, FunctionSquareParam param);




    /**
     * 查询技能广场功能列表
     * @param param
     * @return
     */
    JSONObject getFunctionSquarePageInfo(Integer tab, FunctionSquareParam param);



    /**
     * 查询技能广场功能详情
     * @param functionId
     * @return
     */
    FunctionDetailVo getUserFunctionSquareDetail(Long functionId, Long enterpriseId, Integer type);

    /**
     * 分页查询用户数据权限
     * @param param
     * @return
     */
    JSONObject getDataPermissionPageInfo(FunctionSquareParam param);
}
