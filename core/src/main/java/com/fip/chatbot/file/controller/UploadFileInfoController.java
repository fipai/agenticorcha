package com.nxin.chatbot.file.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.upload.service.FileUploadService;
import com.nxin.chatbot.file.domain.UploadFileInfoParam;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;


/**
 * 上传文件
 * upload_file_info
 */
@Slf4j
@RestController
@RequestMapping("/api/manage/v1/file/")
public class UploadFileInfoController extends BaseController {
    @Resource
    private FileUploadService fileUploadService;

    /**
     * 管理：保存文件
     *
     * @param request
     * @param param
     * @return
     */
    @PostMapping("add")
    public SysResult<?> addFile(HttpServletRequest request, @RequestBody UploadFileInfoParam param) {
        Long boId = getLoginUserBoId(request);
        param.setBoId(boId);
        return fileUploadService.addFile(param);
    }

    /**
     * 管理：删除文件
     *
     * @param request
     * @param fileId
     * @return
     */
    @DeleteMapping("{fileId}")
    public SysResult<?> deleteFile(HttpServletRequest request, @PathVariable("fileId") Long fileId) {
        Long boId = getLoginUserBoId(request);
        fileUploadService.deleteFile(fileId, boId);
        return SysResult.success();
    }


    /**
     * 管理：上传文件到农信的文件服务器
     *
     * @param uploadFile
     * @return
     */
    @PostMapping("upload/nx")
    public SysResult<?> uploadFileToNx(@RequestParam("file") MultipartFile uploadFile,
                                       @RequestParam(required = false, value = "businessType") Integer businessType,
                                       @RequestParam(required = false, value = "encryption") Integer encryption) {
        Long loginUserBoId = getLoginUserBoId();
        log.info("上传文件到农信的文件服务器，登录用户BoId：{}，业务类型：{}，加密：{}", loginUserBoId, businessType, encryption);
        return fileUploadService.uploadFileToNx(uploadFile, businessType, loginUserBoId, encryption);
    }


    /**
     * 从农信下载文件
     *
     * @param fileId
     * @param response
     */
    @GetMapping("download/nx")
    public void downloadFileFromNx(@RequestParam("fileId") Long fileId, HttpServletResponse response) {
        fileUploadService.downloadFileFromNx(fileId, response);
    }

    /**
     * 管理：根据 businessType 分页查询文件信息
     *
     * 说明：分页字段沿用 {@link com.nxin.common.entity.PageInfo}（pageNum/pageSize）语义，pageNum 为页码（从 1 开始）。
     */
    @PostMapping("pageInfo")
    public SysResult<?> getFilePageInfo(@RequestBody UploadFileInfoParam param) {
        Long boId = getLoginUserBoId();
        log.info("分页查询文件信息，userId:【{}】, businessType:【{}】, param:【{}】", boId, param.getBusinessType(), param);
        JSONObject jsonObject = fileUploadService.selectFilePageInfo(param);
        return SysResult.success(jsonObject);
    }

}
