package com.nxin.chatbot.business.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.business.domain.BusinessObject;
import com.nxin.chatbot.business.domain.param.BusinessObjectParam;
import com.nxin.chatbot.business.domain.param.ObjectCommandParam;
import com.nxin.chatbot.digital.vo.CommandVo;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface BusinessObjectService {

    /**
     * 1、管理：列表查询接口
     *
     * @param businessObjectParam 参数
     * @return 列表
     */
    SysResult<?> getBusinessObjectList(BusinessObjectParam businessObjectParam);

    /**
     * 2、管理：新增接口
     *
     * @param param 参数
     * @return 成功/失败
     */
    SysResult<?> addBusinessObject(BusinessObjectParam param);

    /**
     * 3、管理：编辑接口
     *
     * @param param 参数
     * @return 成功/失败
     */
    SysResult<?> updateBusinessObject(BusinessObjectParam param);

    /**
     * 4、管理：删除接口
     *
     * @param ids      数字人id
     * @param boId     用户id
     * @param userName userName
     * @return 删除信息
     */
    SysResult<?> deleteBusinessObject(List<Long> ids, Long boId, String userName);


    /**
     * 获取详情
     * @param id
     * @return
     */
    BusinessObject getBusinessObjectInfo(Long id);


    /**
     * 添加常用问题
     * @param param
     * @param userId
     * @param userName
     * @return
     */
    SysResult<?> addBusinessCommand(ObjectCommandParam param, Long userId, String userName);

    /**
     * 编辑常用问题
     * @param param
     * @param userId
     * @param userName
     * @return
     */
    SysResult<?> updateBusinessCommand(ObjectCommandParam param, Long userId, String userName);


    /**
     * 删除绑定的常用问题
     * @param id
     * @param userId
     * @return
     */
    SysResult<?> deleteBusinessCommand(Long id, Long userId);


    /**
     * 查询绑定的常用问题列表
     * @param param
     * @return
     */
    JSONObject selectBusinessCommandPageInfo(ObjectCommandParam param);


    /**
     * 返回的业务对象信息
     * @param param
     * @return
     */
    SysResult<?> getBusinessObjectPortalInfo(BusinessObjectParam  param);


}
