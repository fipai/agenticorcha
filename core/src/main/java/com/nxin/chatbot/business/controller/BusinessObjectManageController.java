package com.nxin.chatbot.business.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.business.domain.BusinessObject;
import com.nxin.chatbot.business.domain.param.BusinessObjectParam;
import com.nxin.chatbot.business.domain.param.ObjectCommandParam;
import com.nxin.chatbot.business.service.BusinessObjectService;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * businessObject 管理
 */
@RestController
@RequestMapping("/api/manage/v1/businessObject/")
public class BusinessObjectManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(BusinessObjectManageController.class);

    @Resource
    private BusinessObjectService businessObjectService;


    @PostMapping("list")
    public SysResult<?> getBusinessObjectList(HttpServletRequest request, @RequestBody BusinessObjectParam businessObjectParam) {
        Long boId = getLoginUserBoId(request);
        businessObjectParam.getParams().put("userId", boId);
        return businessObjectService.getBusinessObjectList(businessObjectParam);
    }

    /**
     * 2、管理：新增接口
     *
     * @param businessObject 参数
     * @return
     */
    @PostMapping("add")
    public SysResult<?> addBusinessObject(@RequestBody BusinessObjectParam businessObject) {
        UserVo userVo = getCasLoginUser();
        businessObject.getParams().put("userId", userVo.getBoId());
        businessObject.getParams().put("userName", userVo.getShowName());
        try {
            return businessObjectService.addBusinessObject(businessObject);
        } catch (RuntimeException e) {
            logger.error("新增异常：{}", e.getMessage());
            return SysResult.fail("新增异常");
        }
    }

    /**
     * 3、管理：编辑接口
     *
     * @param businessObject 参数
     * @return
     */
    @PutMapping("update")
    public SysResult<?> updateBusinessObject(@RequestBody BusinessObjectParam businessObject) {
        UserVo userVo = getCasLoginUser();
        businessObject.getParams().put("userId", userVo.getBoId());
        businessObject.getParams().put("userName", userVo.getShowName());
        try {
            return businessObjectService.updateBusinessObject(businessObject);
        } catch (RuntimeException e) {
            logger.error("编辑异常", e);
            return SysResult.fail("编辑异常");
        }
    }

    /**
     * 4、管理：删除接口
     *
     * @param request request
     * @param ids     id 列表
     * @return
     */
    @PostMapping("delete")
    public SysResult<?> deleteBusinessObject(HttpServletRequest request, @RequestBody List<Long> ids) {
        UserVo userVo = getCasLoginUser();
        Long boId = getLoginUserBoId(request);
        String userName = userVo.getShowName();

        try {
            return businessObjectService.deleteBusinessObject(ids, boId, userName);
        } catch (RuntimeException e) {
            logger.error("删除异常：{}", e.getMessage());
            return SysResult.fail("删除异常");
        }
    }

    /**
     * 5、管理：详情询接口
     *
     * @param request request
     * @param id      id
     * @return 详情
     */
    @GetMapping("{id}/info")
    public SysResult<?> getBusinessObject(HttpServletRequest request, @PathVariable Long id) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询 id={}", boId, id);
        BusinessObject human = businessObjectService.getBusinessObjectInfo(id);
        if (null == human) {
            return SysResult.fail("不存在此");
        }
        return SysResult.success(human);
    }

    /**
     * 添加常用问题
     * @param param
     * @return
     */
    @PostMapping("command/add")
    public SysResult<?> addBusinessCommand(@RequestBody ObjectCommandParam param) {
        UserVo casLoginUser = getCasLoginUser();
       logger.info("添加常用问题，userId:【{}】,param:【{}】", casLoginUser.getBoId(), param);
        return businessObjectService.addBusinessCommand(param, Long.valueOf(casLoginUser.getBoId()), casLoginUser.getShowName());
    }
    /**
     * 添加常用问题
     * @param param
     * @return
     */
    @PostMapping("command/update")
    public SysResult<?> updateBusinessCommand(@RequestBody ObjectCommandParam param) {
        UserVo casLoginUser = getCasLoginUser();
        logger.info("修改常用问题，userId:【{}】,param:【{}】", casLoginUser.getBoId(), param);
        return businessObjectService.updateBusinessCommand(param, Long.valueOf(casLoginUser.getBoId()), casLoginUser.getShowName());
    }

    /**
     * 删除常用问题
     * @param param
     * @return
     */
    @PostMapping("command/del")
    public SysResult<?> deleteBusinessCommand(@RequestBody ObjectCommandParam param) {
        UserVo casLoginUser = getCasLoginUser();
        logger.info("删除常用问题，userId:【{}】,param:【{}】", casLoginUser.getBoId(), param);
        return businessObjectService.deleteBusinessCommand(param.getId(), Long.valueOf(casLoginUser.getBoId()));
    }

    /**
     * 查询常用问题列表
     * @param param
     * @return
     */
    @PostMapping("command/pageInfo")
    public SysResult<?> getBusinessCommandPageInfo(@RequestBody ObjectCommandParam param) {
        UserVo casLoginUser = getCasLoginUser();
        logger.info("查询常用问题列表，userId:【{}】,param:【{}】", casLoginUser.getBoId(), param);
        JSONObject jsonObject = businessObjectService.selectBusinessCommandPageInfo(param);
        return SysResult.success(jsonObject);
    }


}
