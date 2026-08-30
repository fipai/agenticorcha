package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.SpecificationInfo;
import com.nxin.chatbot.digital.service.SpecificationService;
import com.nxin.chatbot.digital.vo.ManageSpecificationParam;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 规格管理
 *
 * @author wyy
 * @date 2024/05/13 14:16:24
 **/
@RestController
@RequestMapping("/api/manage/v1/specification")
@Slf4j
public class SpecificationManageController extends BaseController {

    @Resource
    private SpecificationService specificationService;

    /**
     * 新增版本
     *
     * @param info
     * @return
     */
    @PostMapping("/add")
    public SysResult<?> addSpecification(@RequestBody @Validated SpecificationInfo info) {
        UserVo casLoginUser = getCasLoginUser();
        log.info("用户:【{}】创建版本：【{}】", casLoginUser.getBoId(), info);
        String name = StringUtils.isNoneBlank(casLoginUser.getName()) ? casLoginUser.getName() : casLoginUser.getLoginName();
        return specificationService.add(Long.valueOf(casLoginUser.getBoId()), name, info);
    }

    /**
     * 更新版本
     *
     * @param Specification
     * @return
     */
    @PutMapping("/update")
    public SysResult<?> updateSpecification(@RequestBody SpecificationInfo Specification) {
        UserVo casLoginUser = getCasLoginUser();
        log.info("用户:【{}】更新版本：【{}】", casLoginUser.getBoId(), Specification);
        String name = StringUtils.isNoneBlank(casLoginUser.getName()) ? casLoginUser.getName() : casLoginUser.getLoginName();
        return specificationService.update(Long.valueOf(casLoginUser.getBoId()), name, Specification);
    }

    /**
     * 删除
     *
     * @param id
     * @return
     */
    @DeleteMapping("/{id}/delete")
    public SysResult<?> addSpecification(@PathVariable Long id) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】删除版本：【{}】", userId, id);
        return specificationService.delete(userId, id);
    }


    /**
     * 查询版本分页列表
     *
     * @param manageSpecificationParam
     * @return
     */
    @GetMapping("/pageList")
    public SysResult<?> selectSpecificationPageList(ManageSpecificationParam manageSpecificationParam) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】查询版本分页列表：【{}】", userId, manageSpecificationParam);
        return specificationService.selectPageList(userId, manageSpecificationParam);
    }


}
