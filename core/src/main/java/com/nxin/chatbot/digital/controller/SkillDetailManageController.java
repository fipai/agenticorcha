package com.nxin.chatbot.digital.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.domain.SkillDetailParam;
import com.nxin.chatbot.digital.service.SkillDetailService;
import com.nxin.common.entity.SysResult;
import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 技能详情
 *
 * @author wyy
 * @date 2023/12/08 14:14:53
 **/
@RestController
@RequestMapping("/api/manage/v1/skill/detail")
public class SkillDetailManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(SkillDetailManageController.class);

    @Resource
    private SkillDetailService skillDetailService;

    /**
     * 管理：分页查询 skill detail 列表
     *
     * @param request
     * @return
     */
    @PostMapping("/pageList")
    public SysResult<?> getDetailPageList(HttpServletRequest request, @RequestBody SkillDetailParam skillDetailParam) {
        Long boId = getLoginUserBoId(request);
        logger.info("用户 {} 查询skill detail page List, skillDetailParam:{}", boId, skillDetailParam);
        return skillDetailService.getSkillDetailPageList(skillDetailParam, getCookie(request), boId);
    }

    /**
     * 将工具注册到 UniSphere，并写入 tool_external_binding（binding_type=2）。
     */
    @PostMapping("/{skillId}/registerUniSphere")
    public SysResult<?> registerToolToUniSphere(HttpServletRequest request, @PathVariable("skillId") Long skillId) {
        Long boId = getLoginUserBoId(request);
        if (boId == null) {
            return SysResult.fail("用户未登录");
        }
        logger.info("registerToolToUniSphere skillId={}, boId={}", skillId, boId);
        return skillDetailService.registerToolToUniSphere(skillId, boId, getCookie(request));
    }


    @RequestMapping("/insert")
    public SysResult<?> insertSkillDetail(@RequestBody SkillDetailParam skillDetailParam) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("新增skillDetail:{}, boId:{}", skillDetailParam, loginUserBoId);
        skillDetailParam.setCreateBy(loginUserBoId);
        skillDetailParam.setUpdateBy(loginUserBoId);
        if (null == skillDetailParam.getAnalyzeOutputExample()){
            skillDetailParam.setAnalyzeOutputExample("");
        }
        return skillDetailService.insertSkill(skillDetailParam, loginUserBoId);
    }

    @RequestMapping("/update")
    public SysResult<?> updateSkillDetail(@RequestBody SkillDetailParam skillDetailParam) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("更新skillDetail:{}, boId:{}", skillDetailParam, loginUserBoId);
        String skillType = skillDetailParam.getSkillType();
        if (StringUtils.isBlank(skillType)) {
            return SysResult.fail("请选择skill类型！");
        }
        skillDetailParam.setUpdateBy(loginUserBoId);
        if (null == skillDetailParam.getAnalyzeOutputExample()){
            skillDetailParam.setAnalyzeOutputExample("");
        }
        return skillDetailService.updateSkill(skillDetailParam, loginUserBoId);
    }

    /**
     * 更改sort
     * @param skillDetailParam
     * @return
     */
    @PutMapping("/updateSort")
    public SysResult<?> updateSkillDetailSort(@RequestBody SkillDetailParam skillDetailParam) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("铺打他 skillDetail sort:{}, boId:{}", skillDetailParam, loginUserBoId);
        skillDetailParam.setUpdateBy(loginUserBoId);
        return skillDetailService.updateSkillSort(skillDetailParam);
    }

    @RequestMapping("/{id}/info")
    public SysResult<?> selectSkillDetail(@PathVariable("id") Long id) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("查询killDetail id:{}, boId:{}", id, loginUserBoId);
        return skillDetailService.detail(id, loginUserBoId);
    }

    @RequestMapping("/{id}/delete")
    public SysResult<?> deleteSkillDetail(@PathVariable("id") Long id) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("删除skillDetail id{}, boId:{}", id, loginUserBoId);
        return skillDetailService.deleteSkill(id, loginUserBoId);
    }

    /**
     * 更改status
     * @param skillDetailParam
     * @return
     */
    @PutMapping("/updateStatus")
    public SysResult<?> updateSkillDetailStatus(@RequestBody SkillDetailParam skillDetailParam) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("更改skillDetail status param:{}", skillDetailParam);
        return skillDetailService.updateSkillStatus(skillDetailParam, loginUserBoId);
    }

    /**
     * 将选中的skill导出为zip
     *
     * @param response
     * @throws IOException
     */
    @GetMapping("/{ids}/exportZip")
    public void exportData(HttpServletResponse response, @PathVariable("ids") String ids) throws IOException {
        logger.info("导出选中的技能，ids:【{}】", ids);
        List<JSONObject> dataList = skillDetailService.selectByIds(ids);
        // 设置响应头
        response.setContentType("application/zip");
        String fileName = "skill_detail_" + System.currentTimeMillis() + ".zip";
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
     * 通过zip的形式导入skill
     * @param file
     * @return
     */
    @PostMapping(value = "/importZip")
    public SysResult<?> upload(@RequestParam("file") MultipartFile file) {
        try {
            Long loginUserBoId = getLoginUserBoId();
            logger.info("导入skill,boId：【{}】", loginUserBoId);
            ArrayList<JSONObject> dataList = new ArrayList<>();
            InputStream inputStream = file.getInputStream();
            // 更好的兼容性避免名称中含有文字导致的问题
            ZipArchiveInputStream zis = new ZipArchiveInputStream(inputStream);
            ArchiveEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                logger.info("文件名称：【{}】", name);
                StringBuilder stringBuilder = new StringBuilder();
                byte[] buffer = new byte[1024];
                int bytesRead;
                while ((bytesRead = zis.read(buffer)) != -1) {
                    // 处理读取到的内容
                    stringBuilder.append(new String(buffer, 0, bytesRead));
                }
                JSONObject jsonObject = JSONObject.parseObject(stringBuilder.toString());
                dataList.add(jsonObject);

            }
            zis.close();
           return skillDetailService.importSkill(dataList, loginUserBoId);
        } catch (IOException e) {
            logger.error("import skill detail error", e);
            return SysResult.fail("上传失败！");
        }
    }


    /**
     * 获取skill_type options
     * @return
     * @throws IOException
     */
    @GetMapping("/skillType/options")
    public SysResult<?> getSkillTypeOptions() throws IOException {
      return skillDetailService.selectSkillTypeOptions();
    }

    /**
     * 单个导入
     * @param skillDetailParam
     * @return
     */
    @PostMapping(value = "/importSkillSingle")
    public SysResult<?> importSkillSingle(@RequestBody SkillDetailParam skillDetailParam) {
        Long loginUserBoId = getLoginUserBoId();
        logger.info("导入skill importSkillSingle(),boId：【{}】", loginUserBoId);
        return skillDetailService.importSkillV2(skillDetailParam, loginUserBoId);
    }
}
