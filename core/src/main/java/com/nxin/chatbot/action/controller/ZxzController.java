package com.nxin.chatbot.action.controller;

import com.nxin.chatbot.action.domain.ZxzParams;
import com.nxin.chatbot.action.service.ZxzService;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.net.URISyntaxException;


/**
 * 猪小智接口
 *
 * @author wenyongyuan
 * @date 2024/07/31 10:38:27
 **/
@RestController
@RequestMapping("/api/zxz/v1/")
public class ZxzController extends BaseController {

    @Resource
    private ZxzService zxzService;

    private static final Logger logger = LoggerFactory.getLogger(ZxzController.class);


    /**
     * 获取异常具体人员
     *
     * @param zxzParams
     * @return
     */
    @RequestMapping(value = "exception/person")
    public SysResult<?> getExceptionPerson(@RequestBody ZxzParams zxzParams) {
        logger.info("获取异常具体人员：【{}】", zxzParams);
        String enterpriseId = zxzParams.getEnterpriseId();
        String exceptionKeywords = zxzParams.getExceptionKeywords();
        String pigFarmId = zxzParams.getPigFarmId();
        if (StringUtils.isBlank(enterpriseId)){
            logger.warn("getExceptionPerson() 企业id为空！");
            return SysResult.fail("企业id为空！");
        }
        if (StringUtils.isBlank(exceptionKeywords)){
            logger.warn("getExceptionPerson() 异常信息描述为空！");
            return SysResult.fail("异常信息描述为空!");
        }
        if (StringUtils.isBlank(pigFarmId)){
            logger.warn("getExceptionPerson()猪场id为空！");
            return SysResult.fail("猪场id为空！");
        }
        return zxzService.getExceptionPerson(zxzParams);
    }



    /**
     * 获取异常具体人员
     *
     * @param zxzParams
     * @return
     */
    @RequestMapping(value = "warningTask/save")
    public SysResult<?> saveWarningTask(@RequestBody ZxzParams zxzParams) {
        logger.info("预警转任务：【{}】", zxzParams);
        String enterpriseId = zxzParams.getEnterpriseId();
        String userId = zxzParams.getUserId();
        String pigFarmId = zxzParams.getPigFarmId();
        String warningName = zxzParams.getWarningName();
        if (StringUtils.isBlank(enterpriseId)){
            logger.warn("saveWarningTask() 企业id为空！");
            return SysResult.fail("企业id为空！");
        }
        if (StringUtils.isBlank(userId)){
            logger.warn("saveWarningTask() 用户id为空！");
            return SysResult.fail("用户id为空！");
        }
        if (StringUtils.isBlank(pigFarmId)){
            logger.warn("saveWarningTask()猪场id为空！");
            return SysResult.fail("猪场id为空！");
        }
        if (StringUtils.isBlank(warningName)){
            logger.warn("saveWarningTask()猪场id为空！");
            return SysResult.fail("warningName为空！");
        }
        return zxzService.saveWarningTask(zxzParams);
    }


    /**
     * 获取猪场或者栋舍的负责人
     * 为了适配大模型 必须返[]这种格式
     *
     * @param zxzParams
     * @return
     */
    @RequestMapping(value = "principals")
    public SysResult<?> getFieldPrincipals(@RequestBody ZxzParams zxzParams) throws URISyntaxException {
        logger.info("获取猪场或者栋舍的负责人：【{}】", zxzParams);
        String enterpriseId = zxzParams.getEnterpriseId();
        String userId = zxzParams.getUserId();
        String pigFarmId = zxzParams.getPigFarmId();
        if (StringUtils.isBlank(enterpriseId)){
            logger.warn("getFieldPrincipals() 企业id为空！");
            return SysResult.fail("企业id为空！");
        }
        if (StringUtils.isBlank(userId)){
            logger.warn("getFieldPrincipals() 用户id为空！");
            return SysResult.fail("用户id为空！");
        }
        if (StringUtils.isBlank(pigFarmId)){
            logger.warn("getFieldPrincipals()猪场id为空！");
            return SysResult.fail("猪场id为空！");
        }
        return zxzService.getFieldPrincipals(zxzParams);
    }



}
