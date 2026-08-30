package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanAffiliate;
import com.nxin.chatbot.digital.service.DigitalHumanAffiliateService;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.digital.vo.DigitalHumanAffiliateVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理: 数字人附属关系管理接口
 *
 * @author slj
 * @date 2023/08/08 16:32
 **/
@RestController
@RequestMapping("/api/manage/v1/digital/affiliate/")
public class DigitalHumanAffiliateManageController extends BaseController {
    private static Logger logger = LoggerFactory.getLogger(DigitalHumanAffiliateManageController.class);

    @Resource
    private DigitalHumanAffiliateService digitalHumanAffiliateService;

    /**
     * 1、管理：附属列表查询接口
     * @param request request
     * @param code 数字人code
     * @return 数字人列表
     */
    @GetMapping("human/{code}/list")
    public SysResult<?> getDigitalHumanAffiliateList(HttpServletRequest request, @PathVariable String code) {
        return digitalHumanAffiliateService.getDigitalHumanAffiliateList(code);
    }

    /**
     * 2、管理：新增附属数字人
     * @param request request
     * @param code 数字人code
     * @param affiliateCodes 附属数字人code列表
     * @return 数字人
     */
    @PostMapping("human/{code}/add/affiliate")
    public SysResult<?> addAffiliateDigitalHuman(HttpServletRequest request, @PathVariable String code, @RequestBody List<String> affiliateCodes) {
        UserVo userVo = getCasLoginUser();
        try {
            return digitalHumanAffiliateService.addAffiliateDigitalHuman(code, affiliateCodes, userVo);
        } catch (RuntimeException e) {
            logger.error("新增附属数字人异常：{}", e.getMessage());
            return SysResult.fail("新增附属数字人异常");
        }
    }

    /**
     * 3、管理：编辑附属数字人排序
     * @param request request
     * @param digitalHumanAffiliate 关系参数
     * @return 数字人
     */
    @PutMapping("human/affiliate/update/sort")
    public SysResult<?> updateDigitalHumanAffiliate(HttpServletRequest request, @RequestBody DigitalHumanAffiliate digitalHumanAffiliate) {
        UserVo userVo = getCasLoginUser();
        digitalHumanAffiliate.getParams().put("userId",userVo.getBoId());
        digitalHumanAffiliate.getParams().put("userName",userVo.getShowName());
        try {
            return digitalHumanAffiliateService.updateDigitalHumanAffiliate(digitalHumanAffiliate);
        } catch (RuntimeException e) {
            logger.error("编辑数字人异常：{}", e.getMessage());
            return SysResult.fail("编辑数字人异常");
        }
    }

    /**
     * 4、管理：删除附属数字人接口
     * @param request request
     * @param ids 数字人id 列表
     * @return 数字人
     */
    @PostMapping("human/{code}/relation/delete")
    public SysResult<?> deleteDigitalHumanAffiliate(HttpServletRequest request, @PathVariable String code, @RequestBody List<Long> ids) {
        UserVo userVo = getCasLoginUser();
        try {
            return digitalHumanAffiliateService.deleteDigitalHumanAffiliate(code, ids, userVo);
        } catch (RuntimeException e) {
            logger.error("删除数字人异常：{}", e.getMessage());
            return SysResult.fail("删除数字人异常");
        }
    }
    /**
     * 5、管理：获取可用数字人接口：返回绑定状态
     * @return 数字人列表
     */
    @GetMapping("human/{code}/enabled/list")
    public SysResult<?> getDigitalHumanListForAffiliate(@PathVariable("code") String code, String name) {
        List<DigitalHumanAffiliateVo> list = digitalHumanAffiliateService.getDigitalHumanListForAffiliate(code, name);
        return SysResult.success(list);
    }



}
