package com.nxin.chatbot.label.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.label.domain.LabelFeedback;
import com.nxin.chatbot.label.domain.UserFeedback;
import com.nxin.chatbot.label.service.LabelService;
import com.nxin.chatbot.label.vo.CategoryParamDetailVo;
import com.nxin.chatbot.label.vo.LabelDetailVo;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 反馈标签管理
 *
 * @author slj
 * @date 2023/08/10 14:16
 **/
@RestController
@RequestMapping("/api/manage/v1/label")
@Slf4j
public class LabelManageController  extends BaseController {
    @Resource
    private LabelService labelService;

    /**
     * 查询所有类别
     *
     * @param systemId
     * @return
     */
    @GetMapping("/category/all")
    public SysResult<?> findAll(@RequestParam("systemId") String systemId) {
        Long userId = getLoginUserBoId();
        log.info("获取所有的类别，userId:【{}】，systemId：【{}】", userId, systemId);
        return labelService.selectAllWithFill(systemId);
    }

    /**
     * 更新所有类别
     *
     * @param labelParamDetailVo
     * @return
     */
    @PostMapping("/allCategory/Update")
    public SysResult<?> updateAll(@RequestBody CategoryParamDetailVo labelParamDetailVo) {
        Long userId = getLoginUserBoId();
        log.info("更新所有分类，userId:【{}】，labelParamDetailVo：【{}】", userId, labelParamDetailVo);
        return labelService.updateAll(labelParamDetailVo, userId);
    }


    /**
     * 通过parentId查询所有类别
     *
     * @param parentId
     * @return
     */
    @GetMapping("/secondCategoryByParentId")
    public SysResult<?> findSecondCategoryByParentId(@RequestParam("parentId") Long parentId) {
        Long userId = getLoginUserBoId();
        log.info("通过parentId查询类别列表，userId:【{}】，parentId：【{}】", userId, parentId);
        return labelService.findSecondCategoryByParentId(parentId);
    }


    /**
     * 新增标签
     *
     * @param labelFeedback
     * @return
     */
    @PostMapping("/insert")
    public SysResult<?> insert(@RequestBody LabelFeedback labelFeedback, HttpServletRequest request) {
        Long loginUserBoId = getLoginUserBoId(request);
        log.info("获取的用户id:[{}]", loginUserBoId);
        return labelService.insertFeedback(labelFeedback, loginUserBoId);
    }

    /**
     * 查询标签列表
     *
     * @param
     * @param systemId
     * @return
     */
    @GetMapping("/list")
    public SysResult<?> findList(@RequestParam("systemId") String systemId, LabelDetailVo labelDetailVo) {
        Long loginUserBoId = getLoginUserBoId();
        log.info("获取标签，userId:【{}】，systemId：【{}】,labelDetailVo:【{}】", loginUserBoId, systemId, labelDetailVo);
        return labelService.findLabelList(systemId, labelDetailVo);
    }
    /**
     * 查询标签详情
     *
     * @param
     * @param systemId
     * @return
     */
    @GetMapping("/info")
    public SysResult<?> findLabelInfo(@RequestParam("systemId") String systemId, Long labelId) {
        Long loginUserBoId = getLoginUserBoId();
        log.info("获取标签详情，userId:【{}】，systemId：【{}】,labelId:【{}】", loginUserBoId, systemId, labelId);
        LabelDetailVo labelInfo = labelService.findLabelInfo(systemId, labelId);
        if (null == labelInfo) {
            log.warn("通过id:【{}】查询的标签信息为空！", labelId);
            return SysResult.fail("标签信息为空！");
        }
        return SysResult.success(labelInfo);
    }

    /**
     * 更新标签
     *
     * @param labelFeedback
     * @return
     */
    @PutMapping("/update")
    public SysResult<?> update(@RequestBody LabelFeedback labelFeedback) {
        Long userId = getLoginUserBoId();
        log.info("更新标签，userId:【{}】，labelFeedback：【{}】", userId, labelFeedback);
        return labelService.updateFeedback(labelFeedback, userId);
    }

    /**
     * 用户反馈列表
     *
     * @param userFeedback
     * @return
     */
    @GetMapping("/userFeedback/pageList")
    public SysResult<?> findUserFeedbackPageList(UserFeedback userFeedback) {
        Long userId = getLoginUserBoId();
         log.info("分页获取用户反馈列表.userId:【{}】,userFeedback:【{}】", userId, userFeedback);
        return labelService.findUserFeedbackPageList(userId, userFeedback);
    }

}
