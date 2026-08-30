package com.nxin.chatbot.common.upload.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.file.domain.UploadFileInfoParam;
import com.nxin.common.entity.SysResult;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

public interface FileUploadService {

    SysResult<?> upload(MultipartFile file);


    /**
     * 上传文件到农信的文件服务器
     * @param uploadFile
     * @param businessType
     * @return
     */
    SysResult<?> uploadFileToNx(MultipartFile uploadFile, Integer businessType, Long loginUserBoId, Integer encryption);


    /**
     * 新增文件
     * @param param
     * @return
     */
    SysResult<?> addFile(UploadFileInfoParam param);


    /**
     * 从农信的文件服务器下载文件
     * @param fileId
     * @param response
     */
    void downloadFileFromNx(Long fileId, HttpServletResponse response);

    /**
     * 根据 businessType 分页查询文件信息
     * @param param
     * @return
     */
    JSONObject selectFilePageInfo(UploadFileInfoParam param);


    /**
     * 删除文件
     * @param fileId
     * @param loginUserBoId
     */
    void deleteFile(Long fileId, Long loginUserBoId);
}
