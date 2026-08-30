package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.JSONWriter;
import com.nxin.chatbot.digital.dao.DigitalExpertMindsetDao;
import com.nxin.chatbot.digital.dao.ExpertMindsetDetailDao;
import com.nxin.chatbot.digital.domain.*;
import com.nxin.chatbot.digital.service.DigitalExpertMindsetService;
import com.nxin.chatbot.digital.service.ExpertMindsetDetailService;
import com.nxin.chatbot.digital.vo.ExpertMindsetDetailVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.OkHttpClientManager;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;

/**
 * 管理：专家分析
 *
 * @author wyy
 * @date 2024/04/28 14:20:21
 **/
@Service
@Slf4j
public class ExpertMindsetDetailServiceImpl implements ExpertMindsetDetailService {

    @Value("${langflow.domain:http://127.0.0.1}")
    private String langFlowHost;

    @Value("${langflow.folder.id:0}")
    private String folderId;

    @Resource
    private ExpertMindsetDetailDao expertMindsetDetailDao;
    @Resource
    private DigitalExpertMindsetDao digitalExpertMindsetDao;

    @Resource
    private DigitalExpertMindsetService digitalExpertMindsetService;


    @Override
    public SysResult insertExpertMindset(ExpertMindsetDetailParam expertMindsetDetailParam) {
        String mindsetName = expertMindsetDetailParam.getMindsetName();
        ExpertMindsetDetail expertMindsetDetail = expertMindsetDetailDao.selectByName(mindsetName.trim());
        if (expertMindsetDetail!= null){
            return SysResult.fail("专家分析名称不能重复！");
        }
        int i = expertMindsetDetailDao.insertSelective(expertMindsetDetailParam);
        JSONObject resultObj = new JSONObject();
        resultObj.put("id", expertMindsetDetailParam.getId());
        return SysResult.success(resultObj);
    }

    @Override
    public SysResult deleteExpertMindset(ExpertMindsetDetailParam expertMindsetDetailParam) {
        Long id = expertMindsetDetailParam.getId();
        if (null == id) {
            return SysResult.fail("id为空！");
        }
        ExpertMindsetDetail selectByPrimaryKey = expertMindsetDetailDao.selectByPrimaryKey(id);
        Long createrBoId = selectByPrimaryKey.getCreaterBoId();
        if (!createrBoId.equals(expertMindsetDetailParam.getCreaterBoId())){
            log.warn("不是自己创建的不能删除,param:【{}】", selectByPrimaryKey);
            return SysResult.fail("不是自己创建的不能删除！");
        }
        List<DigitalExpertMindset> digitalExpertMindsets = digitalExpertMindsetDao.selectByMindsetId(expertMindsetDetailParam.getId());
        if (!CollectionUtils.isEmpty(digitalExpertMindsets)){
            log.warn("该专家分析已绑定数字人，不能删除！");
            String humanIdStr = String.join(",", digitalExpertMindsets.stream().map(item -> item.getHumanId().toString()).toList());
            String msg  = String.format("该专家分析已绑定数字人%s，不能删除！", humanIdStr);
            return SysResult.fail(msg);
        }
        int num = expertMindsetDetailDao.deleteByPrimaryKey(id);
        if (num > 0) {
            return SysResult.success("删除成功！");
        }
        return SysResult.fail("删除失败！");
    }

    @Override
    public SysResult getDetail(Long mindsetId) {
        return SysResult.success(expertMindsetDetailDao.selectByPrimaryKey(mindsetId));
    }

    @Override
    public SysResult updateDetail(ExpertMindsetDetailParam expertMindsetDetailParam) {
        String mindsetName = expertMindsetDetailParam.getMindsetName();
        ExpertMindsetDetail expertMindsetDetail = expertMindsetDetailDao.selectByName(mindsetName);
        if (expertMindsetDetail!= null && !expertMindsetDetailParam.getId().equals(expertMindsetDetail.getId())){
            return SysResult.fail("专家分析名称不能重复！");
        }
        List<DigitalExpertMindset> digitalExpertMindsets = digitalExpertMindsetDao.selectByMindsetId(expertMindsetDetailParam.getId());
        expertMindsetDetailDao.updateByPrimaryKeySelective(expertMindsetDetailParam);
        digitalExpertMindsetService.deleteHumanExpertMindsetCache(digitalExpertMindsets);
        return SysResult.success("更新成功！");
    }

    @Override
    public SysResult<?> getExpertMindsetDetailPageList(ExpertMindsetDetailParam expertMindsetDetailParam) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        int amount = expertMindsetDetailDao.selectTotalAmount(expertMindsetDetailParam);
        if (amount < 1) {
            return SysResult.success(resultObj);
        }
        resultObj.put("total", amount);
        List<ExpertMindsetDetailVo> details = expertMindsetDetailDao.selectPageList(expertMindsetDetailParam);
        resultObj.put("list", details);
        return SysResult.success(resultObj);
    }

    @Override
    public SysResult getWorkFlowId(ExpertMindsetDetailParam expertMindsetDetailParam) throws Exception {
        //{
        //    "name": "Untitled document (7)",
        //    "data": {
        //        "nodes": [],
        //        "edges": [],
        //        "viewport": {
        //            "zoom": 1,
        //            "x": 0,
        //            "y": 0
        //        }
        //    },
        //    "description": "Innovation in Interaction with Langflow.",
        //    "is_component": false,
        //    "folder_id": "615ec417-2a5a-4cdd-bb1c-8b63a3c6840a",
        //    "icon": null,
        //    "gradient": null,
        //    "endpoint_name": null
        //}
        String url =  langFlowHost + "/api/v1/flows/";
        JSONObject paramBody = new JSONObject();
        String mindsetName = expertMindsetDetailParam.getMindsetName();
        ExpertMindsetDetail expertMindsetDetail = expertMindsetDetailDao.selectByName(mindsetName.trim());
        if (expertMindsetDetail!= null && !expertMindsetDetail.getId().equals(expertMindsetDetailParam.getId())){
            return SysResult.fail("分析名称重复");
        }
        paramBody.put("name", mindsetName);
        JSONObject data = new JSONObject();
        data.put("nodes", new JSONArray());
        data.put("edges", new JSONArray());
        JSONObject viewport = new JSONObject();
        viewport.put("zoom", 1);
        viewport.put("x", 0);
        viewport.put("y", 0);
        data.put("viewport", viewport);
        paramBody.put("data", data);
        String questionCharacteristic = expertMindsetDetailParam.getQuestionCharacteristic();
        if (questionCharacteristic.length() > 100) {
            questionCharacteristic = questionCharacteristic.substring(0, 100) + "...";
        }
        paramBody.put("description", questionCharacteristic);
        paramBody.put("is_component", false);
        paramBody.put("folder_id", folderId);
        paramBody.put("icon", null);
        paramBody.put("gradient", null);
        paramBody.put("endpoint_name", null);
        // 配置 JSONWriter 以保留 null 值
        String jsonString = JSON.toJSONString(paramBody, JSONWriter.Feature.WriteNulls);
        String s = OkHttpClientManager.postRequest(url, jsonString, null, 6000);
        JSONObject jsonObject = JSONObject.parseObject(s);
        String id = jsonObject.getString("id");
        log.info("name：【{}】生成id是：【{}】", mindsetName, id);
        JSONObject resultObj = new JSONObject();
        resultObj.put("id", id);
        resultObj.put("folder_id", folderId);
        // `http://10.221.252.142:7860/flow/${data.id}/folder/${data.folder_id}`
        String returnUrl = langFlowHost + "/flow/" + id + "/folder/" + folderId;
        resultObj.put("returnUrl", returnUrl);
        return SysResult.success(resultObj);
    }
}
