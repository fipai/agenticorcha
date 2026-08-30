package com.nxin.chatbot.common.upload.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.upload.service.FileUploadService;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/11/01 14:51:33
 **/
@RestController
@RequestMapping("/api/manage/v1/file")
@Slf4j
public class FileManageController extends BaseController {


    @Resource
    private FileUploadService fileUploadService;


    /**
     * 上传
     *
     * @param file
     * @return
     */
    @PostMapping("/upload")
    public SysResult<?> uploadFile(@RequestParam("file")MultipartFile file, HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (StringUtils.isBlank(referer)){
            log.warn("refer is null");
            return SysResult.fail("参数异常！");
        }
        if (!referer.contains("nxin.com")){
            log.warn("refer format is error, refer:【{}】", referer);
            return SysResult.fail("参数异常！");
        }
        return fileUploadService.upload(file);
    }
}



