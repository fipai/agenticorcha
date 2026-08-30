package com.nxin.chatbot.digital.controller.function;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.function.FunctionSkill;
import com.nxin.chatbot.digital.domain.function.FunctionSkillParam;
import com.nxin.chatbot.digital.service.function.FunctionSkillService;
import com.nxin.chatbot.digital.vo.FunctionSkillsVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;

/**
 * 数字人功能管理
 *
 * @author slj
 * @date 2023/10/12 17:25
 **/
@RestController
@RequestMapping("/api/manage/v1/digital/function/")
@Slf4j
@Validated
public class FunctionSkillManageController extends BaseController {

    // 注入 Service 接口（假设已实现该接口）
    @Resource
    private FunctionSkillService functionSkillService;


    @PutMapping("skill") // PUT 请求：更新资源
    public SysResult<?> updateSkill(@RequestBody FunctionSkillParam param) {
        Long loginUserBoId = getLoginUserBoId();
        log.info("更新数字人function skill, param: {}, loginUserBoId: {}", param, loginUserBoId);
        return functionSkillService.updateFunctionSkill(param, loginUserBoId);
    }

    /**
     * 添加功能技能
     *
     * @param functionSkill 功能技能实体（需校验必填字段）
     * @return 统一返回结果（新增的数据或影响行数）
     */
    @PostMapping("skill")// POST 请求：新增资源
    public SysResult<?> add(@RequestBody FunctionSkill functionSkill) {
        // 调用 Service 新增
        Long loginUserBoId = getLoginUserBoId();
        log.info("添加数字人function skill, functionSkill: {}, loginUserBoId: {}", functionSkill, loginUserBoId);
        functionSkill.setCreateBy(loginUserBoId);
        functionSkill.setUpdateBy(loginUserBoId);
        return functionSkillService.addFunctionSkill(functionSkill);
    }

    /**
     * 删除功能技能
     * 两种传参方式可选：路径参数（适合单 id 删除）或请求体（适合多字段匹配删除）
     * 以下实现两种方式，根据实际业务选择
     */

    // 方式1：路径参数（推荐，适合根据 id 单条删除）
    @DeleteMapping("skill") // DELETE 请求：删除资源，id 拼在路径上
    public SysResult<?> deleteById(@RequestBody FunctionSkill param) {
        Long loginUserBoId = getLoginUserBoId();
        log.info("删除数字人function skill, param: {}, loginUserBoId: {}", param, loginUserBoId);
        // 调用 Service 删除
        return functionSkillService.deleteFunctionSkill(param);
    }

    /**
     * 管理：获取数字人的绑定的 skill详情
     *
     * @param request
     * @return
     */
    @PostMapping("skill/bound-vo")
    public SysResult<?> getFunctionBoundSkillVo(HttpServletRequest request, @RequestBody FunctionSkillParam param) {
        List<Integer> skillTypeList = param.getSkillTypeList();
        if (null == skillTypeList) {
            skillTypeList = Arrays.asList(1, 2);
        }
        Long functionId = param.getFunctionId();
        log.info("查询功能绑定的功能列表, param:[{}]", param);
        List<FunctionSkillsVo> functionBoundSkillList = functionSkillService.getFunctionBoundSkillList(functionId, skillTypeList);
        return SysResult.success(functionBoundSkillList);
    }


}
