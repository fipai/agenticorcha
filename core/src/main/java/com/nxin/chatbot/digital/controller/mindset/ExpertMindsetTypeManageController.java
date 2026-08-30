package com.nxin.chatbot.digital.controller.mindset;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.ExpertMindsetTypeParam;
import com.nxin.chatbot.digital.service.ExpertMindsetTypeService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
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
@RequestMapping("/api/manage/v1/expertMindset/type")
public class ExpertMindsetTypeManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(ExpertMindsetTypeManageController.class);

    @Resource
    private ExpertMindsetTypeService expertMindsetTypeService;


    @RequestMapping("/insert")
    public SysResult insertExpertMindsetType(@RequestBody ExpertMindsetTypeParam param) {
        Long loginUserBoId = getLoginUserBoId();
        String name = getName();
        param.setCreaterUserName(name);
        param.setUpdateUserName(name);
        param.setCreaterBoId(loginUserBoId);
        param.setUpdateBoId(loginUserBoId);
        logger.info("新增 Export mindset:{}, boId:{}", param, loginUserBoId);
        return expertMindsetTypeService.insertExpertMindset(param);
    }

    @RequestMapping("/update")
    public SysResult updateExpertMindsetType(@RequestBody ExpertMindsetTypeParam param) {
        Long loginUserBoId = getLoginUserBoId();
        String name = getName();
        param.setCreaterUserName(name);
        param.setUpdateUserName(name);
        param.setCreaterBoId(loginUserBoId);
        param.setUpdateBoId(loginUserBoId);
        logger.info("更新 export mindset detail:{}, boId:{}", param, loginUserBoId);
        return expertMindsetTypeService.updateType(param);
    }


    @RequestMapping("/{id}/info")
    public SysResult selectExpertMindsetType(@PathVariable("id") Long id) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("查询 expertMindsetType id:{}, boId:{}", id, loginUserBoId);
        return expertMindsetTypeService.getType(id);
    }

    @RequestMapping("/{id}/delete")
    public SysResult deleteExpertMindsetType(@PathVariable("id") Long id) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("删除 expertMindsetType id{}, boId:{}", id, loginUserBoId);
        ExpertMindsetTypeParam expertMindsetTypeParam = new ExpertMindsetTypeParam();
        expertMindsetTypeParam.setId(id);
        expertMindsetTypeParam.setCreaterBoId(loginUserBoId);
        return expertMindsetTypeService.deleteExpertMindset(expertMindsetTypeParam);
    }

    @GetMapping("/list")
    public SysResult getTypeList(ExpertMindsetTypeParam param) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("查询 Export mindset:{}, boId:{}", param, loginUserBoId);
        return expertMindsetTypeService.getList(param);
    }

    @GetMapping("/initOptions")
    public SysResult initOptions() {
       return SysResult.success(expertMindsetTypeService.initOptions());
    }

}
