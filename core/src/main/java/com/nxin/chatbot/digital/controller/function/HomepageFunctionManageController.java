package com.nxin.chatbot.digital.controller.function;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.param.HomepageFunctionParam;
import com.nxin.chatbot.digital.service.function.HomepageFunctionService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

/**
 * 首页功能管理
 */
@RestController
@RequestMapping("/api/manage/v1/homepage/function")
public class HomepageFunctionManageController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(HomepageFunctionManageController.class);

    @Resource
    private HomepageFunctionService homepageFunctionService;

    /**
     * 分页列表
     */
    @PostMapping("/pageList")
    public SysResult<?> getPageList(HttpServletRequest request, @RequestBody HomepageFunctionParam param) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询首页功能列表, param:{}", boId, param);
        return homepageFunctionService.getManageHomepageFunctionPageList(param);
    }

    /**
     * 新增
     */
    @PostMapping("/insert")
    public SysResult<?> insert(@RequestBody HomepageFunctionParam param) {
        Long boId = getLoginUserBoId();
        logger.info("用户 {} 新增首页功能, param:{}", boId, param);
        return homepageFunctionService.insertHomepageFunction(param, boId);
    }

    /**
     * 更新
     */
    @PostMapping("/update")
    public SysResult<?> update(@RequestBody HomepageFunctionParam param) {
        Long boId = getLoginUserBoId();
        logger.info("用户 {} 更新首页功能, param:{}", boId, param);
        return homepageFunctionService.updateHomepageFunction(param, boId);
    }

    /**
     * 详情
     */
    @RequestMapping("/{id}/info")
    public SysResult<?> detail(@PathVariable("id") Long id) {
        Long boId = getLoginUserBoId();
        logger.info("用户 {} 查询首页功能详情, id:{}", boId, id);
        return homepageFunctionService.detail(id);
    }

    /**
     * 删除
     */
    @RequestMapping("/{code}/delete")
    public SysResult<?> delete(@PathVariable("code") String code) {
        Long boId = getLoginUserBoId();
        logger.info("用户 {} 删除首页功能, code:{}", boId, code);
        return homepageFunctionService.deleteByCode(code, boId);
    }
}

