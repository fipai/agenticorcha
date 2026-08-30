package com.nxin.chatbot.digital.controller.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.param.FunctionSquareParam;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.service.function.FunctionSquareService;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.digital.vo.HomepageFunctionDetailVo;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.util.List;


@RestController
@RequestMapping("/api/portal/v1/function/square")
public class FunctionSquarePortalController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(FunctionSquarePortalController.class);


    @Resource
    private FunctionDetailService functionDetailService;
    @Resource
    private FunctionSquareService functionSquareService;


    /**
     * 根据数字人查询支持的功能列表(企业已经开通的功能)
     *
     * @param humanId
     * @return
     */
    @RequestMapping("/list/{humanId}")
    public SysResult<?> getHumanFunctionSquareList(@PathVariable("humanId") Long humanId, @RequestBody FunctionSquareParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId){
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getHumanFunctionSquareList() humanId:[{}],param:[{}]", humanId, param);
        List<FunctionDetailVo> humanFunctionSquareList = functionDetailService.getHumanFunctionSquareList(humanId, param);
        return SysResult.success(humanFunctionSquareList);
    }
   /**
     * 根据数字人查询支持的爱思首页功能列表
     *  会根据分类展示
     * @param humanId
     * @return
     */
    @RequestMapping("/as/homePage")
    public SysResult<?> getASHomepageFunctionList(@RequestParam("humanId") Long humanId, @RequestBody FunctionSquareParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId){
            return SysResult.fail("用户未登录");
        }
        Long enterpriseId = param.getEnterpriseId();
        if (null == enterpriseId){
            return SysResult.fail("企业id不能为空");
        }
        param.setBoId(loginUserBoId);
        logger.info("getASHomepageFunctionList() humanId:[{}],param:[{}]", humanId, param);
        List<HomepageFunctionDetailVo> asHomepageFunctionList = functionDetailService.getASHomepageFunctionList(humanId, param);
        return SysResult.success(asHomepageFunctionList);
    }

    /**
     * 根据爱思首页功能id查询关联的功能列表
     *
     * @param humanId 爱思首页功能id
     * @param param   查询参数
     * @return 详情
     */
    @RequestMapping("/as/homePage/associate/function")
    public SysResult<?> getASHomepageAssociateFunctionList(@RequestParam("humanId") Long humanId, @RequestBody FunctionSquareParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        Long homepageFunctionId = param.getHomepageFunctionId();
        if (null == homepageFunctionId) {
            return SysResult.fail("爱思首页功能id不能为空");
        }
        param.setBoId(loginUserBoId);
        logger.info("getASHomepageAssociateFunctionList() humanId:[{}],param:[{}]", humanId, param);
        List<FunctionDetailVo> asHomepageFunctionDetail = functionDetailService.getASHomepageAssociateFunctionList(humanId, param);
        return SysResult.success(asHomepageFunctionDetail);
    }



    /**
     * 查询功能广场首页
     *
     * @param param
     * @return
     */
    @PostMapping("/homePage")
    public SysResult<?> getFunctionSquareHomePageByTab(@RequestBody FunctionSquareParam param, @RequestParam(value = "tab", required = false) Integer tab) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId){
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getFunctionSquareHomePageOfBusinessType() param:[{}]", param);
        return functionSquareService.getFunctionSquareHomePageByTab(tab, param);
    }

    /**
     * 根据业务分类查询功能广场列表
     * @param param
     * @return
     */
    @PostMapping("/page")
    public SysResult<?> getFunctionSquarePageInfo(@RequestBody FunctionSquareParam param, @RequestParam(value = "tab", required = false) Integer tab) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId){
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getFunctionSquarePage() tab:[{}], param:[{}]", tab, param);
        JSONObject functionSquarePageInfo = functionSquareService.getFunctionSquarePageInfo(tab,param);
        return SysResult.success(functionSquarePageInfo);
    }
    /**
     * 根据业务分类查询功能广场列表
     * @param param
     * @return
     */
    @PostMapping("/my/page")
    public SysResult<?> getFunctionSquareMyPageInfo(@RequestBody FunctionSquareParam param, @RequestParam(value = "tab", required = false) Integer tab) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId){
            logger.warn("getFunctionSquareMyPageInfo() loginUserBoId is null");
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getFunctionSquareMyPageInfo() tab:[{}], param:[{}]", tab, param);
        JSONObject functionSquarePageInfo = functionSquareService.getFunctionSquareMyPageInfo(tab,param);
        return SysResult.success(functionSquarePageInfo);
    }



    /**
     * 查询所有的业务分类
     * @return
     */
    @GetMapping("/business-type/all")
    public SysResult<?> getSquareAllType(@RequestParam(value = "tab", required = false) Integer tab) {
        logger.info("getAllBusinessType() tab:[{}]", tab);
        List<SysDictData> sysDictData = functionSquareService.selectSquareTypeList(tab);
        return SysResult.success(sysDictData);
    }

    /**
     * 查询技能广场功能详情
     * @param functionId
     * @return
     */
    @PostMapping("/{id}/detail")
    public SysResult<?> getUserFunctionSquareDetail(@PathVariable("id") Long functionId, @RequestBody FunctionSquareParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId){
            return SysResult.fail("用户未登录");
        }
        logger.info("getUserFunctionSquareDetail() loginUserBoId:[{}],functionId:[{}],param:[{}]", loginUserBoId, functionId, param);
        Long enterpriseId = param.getEnterpriseId();
        Integer type = param.getType();
        FunctionDetailVo functionSquareDetail = functionSquareService.getUserFunctionSquareDetail(functionId, enterpriseId, type);
        return SysResult.success(functionSquareDetail);
    }

    /**
     * 获取数据权限
     * @param param
     * @return
     */
    @PostMapping("/permission/page")
    public SysResult<?> getDataPermissionPageInfo(@RequestBody FunctionSquareParam param) {
        Long loginUserBoId = getLoginUserBoId();
        if (null == loginUserBoId) {
            return SysResult.fail("用户未登录");
        }
        param.setBoId(loginUserBoId);
        logger.info("getDataPermissionPageInfo() param:[{}]", param);
        JSONObject dataPermissionPageInfo = functionSquareService.getDataPermissionPageInfo(param);
        return SysResult.success(dataPermissionPageInfo);
    }


}
