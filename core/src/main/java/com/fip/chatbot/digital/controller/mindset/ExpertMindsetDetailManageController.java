package com.nxin.chatbot.digital.controller.mindset;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.ExpertMindsetDetailParam;
import com.nxin.chatbot.digital.service.ExpertMindsetDetailService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

/**
 * 专家分析
 *
 * @author wyy
 * @date 2023/12/08 14:14:53
 **/
@RestController
@RequestMapping("/api/manage/v1/expertMindset/detail")
public class ExpertMindsetDetailManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(ExpertMindsetDetailManageController.class);

    @Resource
    private ExpertMindsetDetailService expertMindsetDetailService;

    /**
     * 管理：分页查询 export mindset detail 列表
     *
     * @param request
     * @return
     */
    @PostMapping("/pageList")
    public SysResult<?> getDetailPageList(HttpServletRequest request, @RequestBody ExpertMindsetDetailParam param) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询export mindset detail page List, param:{}", boId, param);
        return expertMindsetDetailService.getExpertMindsetDetailPageList(param);
    }


    @RequestMapping("/insert")
    public SysResult insertExpertMindsetDetail(@RequestBody ExpertMindsetDetailParam param) {
        Long loginUserBoId = getLoginUserBoId();
        String name = getName();
        param.setCreaterUserName(name);
        param.setUpdateUserName(name);
        param.setCreaterBoId(loginUserBoId);
        param.setUpdateBoId(loginUserBoId);
        logger.info("新增 Export mindset:{}, boId:{}", param, loginUserBoId);
        return expertMindsetDetailService.insertExpertMindset(param);
    }

    @RequestMapping("/update")
    public SysResult updateExpertMindsetDetail(@RequestBody ExpertMindsetDetailParam param) {
        Long loginUserBoId = getLoginUserBoId();
        String name = getName();
        param.setCreaterUserName(name);
        param.setUpdateUserName(name);
        param.setCreaterBoId(loginUserBoId);
        param.setUpdateBoId(loginUserBoId);
        logger.info("更新 export mindset detail:{}, boId:{}", param, loginUserBoId);
        Long mindsetType = param.getMindsetType();
        if (null == mindsetType) {
            return SysResult.fail("请选择类型！");
        }
        return expertMindsetDetailService.updateDetail(param);
    }


    @RequestMapping("/{id}/info")
    public SysResult selectExpertMindsetDetail(@PathVariable("id") Long id) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("查询 expertMindsetDetail id:{}, boId:{}", id, loginUserBoId);
        return expertMindsetDetailService.getDetail(id);
    }

    @RequestMapping("/{id}/delete")
    public SysResult deleteExpertMindsetDetail(@PathVariable("id") Long id) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("删除 expertMindsetDetail id{}, boId:{}", id, loginUserBoId);
        ExpertMindsetDetailParam expertMindsetDetailParam = new ExpertMindsetDetailParam();
        expertMindsetDetailParam.setId(id);
        expertMindsetDetailParam.setCreaterBoId(loginUserBoId);
        return expertMindsetDetailService.deleteExpertMindset(expertMindsetDetailParam);
    }

    @RequestMapping("/flow/id")
    public SysResult getWorkFlowId(@RequestBody ExpertMindsetDetailParam param) throws Exception {
        logger.info("获取工作流id,param:【{}】", param);
        String mindsetName = param.getMindsetName();
        if (StringUtils.isBlank(mindsetName)){
            return SysResult.fail("专家分析名称！");
        }
        String questionCharacteristic = param.getQuestionCharacteristic();
        if (StringUtils.isBlank(questionCharacteristic)){
            return SysResult.fail("问题特征为空！");
        }
        return expertMindsetDetailService.getWorkFlowId(param);
    }


}
