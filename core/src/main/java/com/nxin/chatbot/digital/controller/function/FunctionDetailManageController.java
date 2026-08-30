package com.nxin.chatbot.digital.controller.function;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.service.DsjService;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.domain.param.SkillMdDescriptionBackfillParam;
import com.nxin.chatbot.digital.enums.FunctionCategoryEnum;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.service.function.FunctionPropertySkillMdService;
import com.nxin.chatbot.digital.domain.function.SkillSaveRequest;
import com.nxin.chatbot.digital.enums.FunctionCreateModeEnum;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.digital.service.function.ManageStandardSkillCreateService;
import com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.ibatis.annotations.Param;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 功能详情
 *
 chat_history* @author wyy
 * @date 2023/12/08 14:14:53
 **/
@RestController
@RequestMapping("/api/manage/v1/function/detail")
public class FunctionDetailManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(FunctionDetailManageController.class);

    @Resource
    private FunctionDetailService functionDetailService;

    @Resource
    private DsjService dsjService;

    @Resource
    private FunctionPropertySkillMdService functionPropertySkillMdService;

    @Resource
    private ManageStandardSkillCreateService manageStandardSkillCreateService;

    @Resource
    private FunctionPortalCreateService functionPortalCreateService;

    @Resource
    private ArchitecturePrivilegesService architecturePrivilegesService;


    /**
     * 管理端标准技能保存/编辑（含 tar 导入）。
     */
    @PostMapping("/standard/saveAndUpdate")
    public SysResult<?> saveStandardSkill(@RequestBody SkillSaveRequest request,
                                          HttpServletRequest httpRequest) {
        Long boId = getLoginUserBoId(httpRequest);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        logger.info("[manage-standard] saveAndUpdate boId={}, code={}", boId, request.getCode());
        return manageStandardSkillCreateService.saveOrUpdate(request, boId, getCookie(httpRequest));
    }

    /**
     * 管理端标准技能详情。
     */
    @GetMapping("/standard/detail/{code}")
    public SysResult<?> getStandardSkillDetail(@PathVariable("code") String code) {
        Long boId = getLoginUserBoId();
        logger.info("[manage-standard] detail code={}, boId={}", code, boId);
        if (StringUtils.isBlank(code)) {
            return SysResult.fail("code不能为空");
        }
        SkillSaveRequest detail = manageStandardSkillCreateService.getDetailByCode(StringUtils.trim(code));
        if (detail == null) {
            return SysResult.fail("技能不存在");
        }
        return SysResult.success(detail);
    }

    /**
     * 管理端标准技能发布。
     */
    @PostMapping("/standard/publish")
    public SysResult<?> publishStandardSkill(@RequestBody JSONObject param, HttpServletRequest httpRequest) {
        Long boId = getLoginUserBoId(httpRequest);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        String skillCode = param == null ? null : param.getString("code");
        logger.info("[manage-standard] publish boId={}, code={}", boId, skillCode);
        // 协助编辑他人创建的 IDEA_GENERATE 技能时须具备协助权限；本人创建的不拦
        if (StringUtils.isNotBlank(skillCode)) {
            FunctionDetail entity = functionDetailService.selectByCode(StringUtils.trim(skillCode));
            if (entity != null && FunctionCreateModeEnum.IDEA_GENERATE.matches(entity.getCreateMode())) {
                Long createBoId = entity.getCreateBoId();
                boolean othersSkill = createBoId != null && !createBoId.equals(boId);
                if (othersSkill && !architecturePrivilegesService.canAssistEditSkillForManage(getCookie(httpRequest))) {
                    return SysResult.fail("无协助编辑权限，无法发布用户端技能");
                }
            }
        }
        return functionPortalCreateService.publishSkill(skillCode, boId, param);
    }

    /**
     * 管理端标准技能创建归属权限（个人默认 true；系统看 Apollo 名单）。
     */
    @GetMapping("/standard/create-permissions")
    public SysResult<?> getStandardCreatePermissions(HttpServletRequest httpRequest) {
        Long boId = getLoginUserBoId(httpRequest);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        return architecturePrivilegesService.getManageSkillCreatePermissions(boId);
    }

    /**
     * 管理端协助编辑用户端技能（仅 createMode=1）：只更新 tar/process_desc。
     */
    @PostMapping("/standard/assist/saveAndUpdate")
    public SysResult<?> assistSaveStandardSkill(@RequestBody SkillSaveRequest request,
                                                HttpServletRequest httpRequest) {
        Long boId = getLoginUserBoId(httpRequest);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        logger.info("[manage-assist] saveAndUpdate boId={}, code={}", boId,
            request == null ? null : request.getCode());
        return manageStandardSkillCreateService.assistSaveOrUpdate(request, boId, getCookie(httpRequest));
    }

    /**
     * 管理端协助编辑详情。
     */
    @GetMapping("/standard/assist/detail/{code}")
    public SysResult<?> getAssistStandardSkillDetail(@PathVariable("code") String code,
                                                     HttpServletRequest httpRequest) {
        Long boId = getLoginUserBoId(httpRequest);
        logger.info("[manage-assist] detail code={}, boId={}", code, boId);
        return manageStandardSkillCreateService.getAssistDetailByCode(code, getCookie(httpRequest));
    }


    /**
     * 管理：分页查询 function detail 列表
     *
     * @param request request
     * @return 列表
     */
    @PostMapping("/pageList")
    public SysResult<?> getDetailPageList(HttpServletRequest request, @RequestBody FunctionDetailParam functionDetailParam) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询function detail page List, functionDetailParam:{}", boId, functionDetailParam);
        return functionDetailService.getManageFunctionDetailPageList(functionDetailParam, boId, getCookie(request));
    }



    /**
     * 管理：分页查询 function detail 列表
     *
     * @param request request
     * @return request
     */
    @PostMapping("/{humanId}/pageList")
    public SysResult<?> getDetailPageListWithHumanId(HttpServletRequest request, @PathVariable("humanId") Long humanId,
                                                     @RequestBody FunctionDetailParam functionDetailParam) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询function detail page List,humanId:[{}] functionDetailParam:{}", boId, humanId, functionDetailParam);
        return functionDetailService.getFunctionDetailPageListWithHuman(functionDetailParam, humanId);
    }

    @RequestMapping("/insert")
    public SysResult<?> insertSkillDetail(@RequestBody FunctionDetailParam param) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("新增functionDetail:{}, boId:{}", param, loginUserBoId);
        Long channelId = param.getChannelId();
        if (null == channelId || channelId <= 0) {
            return SysResult.fail("请绑定通道！");
        }
        param.setHumanId(0L);
        param.setCreateBoId(loginUserBoId);
        param.setUpdateBoId(loginUserBoId);
        return functionDetailService.insertFunction(param, loginUserBoId);
    }

    @RequestMapping("/update")
    public SysResult<?> updateSkillDetail(@RequestBody FunctionDetailParam functionDetailParam) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("更新functionDetail param:{}, boId:{}", functionDetailParam, loginUserBoId);
        Long channelId = functionDetailParam.getChannelId();
        if (null == channelId || channelId == 0) {
            return SysResult.fail("请绑定通道！");
        }
        functionDetailParam.setHumanId(0L);
        functionDetailParam.setUpdateBoId(loginUserBoId);
        return functionDetailService.updateFunction(functionDetailParam, loginUserBoId);
    }

    /**
     * 更改sort
     *
     * @param functionDetail functionDetail
     * @return SysResult<?>
     */
    @PutMapping("/updateSort")
    public SysResult<?> updateSkillDetailSort(@RequestBody FunctionDetail functionDetail) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("铺打他 functionDetail sort:{}, boId:{}", functionDetail, loginUserBoId);
        functionDetail.setUpdateBoId(loginUserBoId);
        return functionDetailService.updateFunctionSort(functionDetail);
    }

    @RequestMapping("/{id}/info")
    public SysResult<?> selectSkillDetail(@PathVariable("id") Long id) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("查询killDetail id:{}, boId:{}", id, loginUserBoId);
        return functionDetailService.detail(id, loginUserBoId);
    }

    @RequestMapping("/{code}/delete")
    public SysResult<?> deleteSkillDetail(@PathVariable("code") String code) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("删除functionDetail code:{}, boId:{}", code, loginUserBoId);
        return functionDetailService.deleteFunction(code, loginUserBoId);
    }

    /**
     * 更改status
     *
     * @param functionDetail functionDetail
     * @return SysResult<?>
     */
    @PutMapping("/updateStatus")
    public SysResult<?> updateSkillDetailStatus(@RequestBody FunctionDetail functionDetail) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("更改functionDetail status param:{}", functionDetail);
        return functionDetailService.updateFunctionStatus(functionDetail, loginUserBoId);
    }

    /**
     * 将选中的function导出为zip
     *
     * @param response response
     * @throws IOException IOException
     */
    @GetMapping("/{ids}/exportZip")
    public void exportData(HttpServletResponse response, @PathVariable("ids") String ids) throws IOException {
        logger.info("导出选中的功能，ids:【{}】", ids);
        List<JSONObject> dataList = functionDetailService.selectByIds(ids);
        // 设置响应头
        response.setContentType("application/zip");
        String fileName = "function_detail_" + System.currentTimeMillis() + ".zip";
        response.setHeader("Content-Disposition", "attachment;filename=" + fileName);
        // 创建一个字节流来保存ZIP文件内容
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        ZipOutputStream zipOut = new ZipOutputStream(byteArrayOutputStream);
        for (JSONObject jsonObject : dataList) {
            String name = jsonObject.getString("name");
            ZipEntry zipEntry = new ZipEntry(name + ".json");
            zipOut.putNextEntry(zipEntry);
            // 将数据写入ZIP文件 设置编码 避免的乱码
            byte[] bytes = jsonObject.toString().getBytes(StandardCharsets.UTF_8);
            zipOut.write(bytes);
        }
        zipOut.closeEntry();
        zipOut.close();
        // 写入响应
        response.getOutputStream().write(byteArrayOutputStream.toByteArray());
        response.getOutputStream().flush();
        response.getOutputStream().close();
    }

    /**
     * 查找下一个
     *
     * @param request request
     * @return SysResult
     */
    @GetMapping("/nextOrder")
    public SysResult<?> getNextOrder(HttpServletRequest request) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询function next order", boId);
        return SysResult.success(functionDetailService.getNextOrder());
    }

    /**
     * 分类选项
     *
     * @return SysResult
     */
    @RequestMapping("/category/options")
    public SysResult<?> getCategoryOptions() {
        return SysResult.success(FunctionCategoryEnum.getList());
    }

    /**
     * 根据省份猪病指数分布
     *
     * @return SysResult
     */
    @RequestMapping("/pigIllnessIndex")
    public SysResult<?> getPigIllnessIndex(@Param("areaName") String areaName) {
        return SysResult.success(dsjService.getPigIllnessIndex(areaName));
    }


      /**
     * 将技能注册到 UniSphere，并写入 {@code function_external_binding}（binding_type=2）。
     * <p>业务域、功能分类取自 Apollo；已存在绑定则失败。</p>
     *
     * @param functionId function_detail 主键
     */
    @PostMapping("/{functionId}/registerUniSphere")
    public SysResult<?> registerSkillToUniSphere(HttpServletRequest request, @PathVariable("functionId") Long functionId) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        logger.info("registerSkillToUniSphere functionId={}, boId={}", functionId, boId);
        return functionDetailService.registerSkillToUniSphere(functionId, boId, getCookie(request));
    }

    /**
     * 从 process_desc（base64 tar）回填 skill_md_description，上线后处理老数据。
     * <p>仅 version_type=2；非 base64 tar 的测试数据会 skip 并打 warn 日志。</p>
     */
    @PostMapping("/backfill-skill-md-description")
    public SysResult<?> backfillSkillMdDescription(HttpServletRequest request,
                                                   @RequestBody SkillMdDescriptionBackfillParam param) {
        Long boId = getLoginUserBoId(request);
        logger.info("backfillSkillMdDescription boId={}, param={}", boId, param);
        return functionPropertySkillMdService.backfillSkillMdDescription(param);
    }


}
