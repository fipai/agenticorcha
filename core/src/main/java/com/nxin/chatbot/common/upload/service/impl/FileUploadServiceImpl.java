package com.nxin.chatbot.common.upload.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.google.gson.Gson;
import com.nxin.chatbot.common.upload.domain.FileType;
import com.nxin.chatbot.common.upload.domain.UploadInfo;
import com.nxin.chatbot.common.upload.service.FileUploadService;
import com.nxin.chatbot.common.utils.FileEncryptionUtil;
import com.nxin.chatbot.common.utils.MD5;
import com.nxin.chatbot.file.dao.UploadFileInfoDao;
import com.nxin.chatbot.file.domain.UploadFileInfo;
import com.nxin.chatbot.file.domain.UploadFileInfoParam;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.ApacheHttpClient5;
import com.nxin.common.utils.HttpClientService;
import com.qiniu.common.QiniuException;
import com.qiniu.common.Zone;
import com.qiniu.http.Response;
import com.qiniu.storage.Configuration;
import com.qiniu.storage.UploadManager;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
public class FileUploadServiceImpl implements FileUploadService {

    @Value(value = "${store.domain:http://127.0.0.1:8080}")
    private String storeDomain;
    @Value("${upload.cert:}")
    private String uploadCert;
    @Value("${local.domain:http://127.0.0.1:8080}")
    private String localDomain;
    @Value("${upload.source:local}")
    private String uploadSource;


    @Resource
    private UploadFileInfoDao uploadFileInfoDao;

    private static final Configuration cfg = new Configuration(Zone.zone2());
    private static final UploadManager uploadManager = new UploadManager(cfg);
    public static final String NX_FILE_SERVER_URL = ConfigService.getAppConfig().getProperty("nxin.file.server.url", null);

    private static final String[] typeSuffix = new String[]{
            ".doc,.docx,.wps",
            ".xls,.xlsx,.et",
            ".ppt,.pptx",
            ".txt",
            ".pdf",
            ".mp3,.wma,.wav,.ape,.acc,.amr",
            ".mkv,.mp4,.avi,.rm,.rmvb,.flv,.3gp",
            ".jpg,.jpeg,.png,.gif",
            ".swf",
            ".mobi.epub.azw3",
            ".csv",
            ".map"
    };


    @Override
    public SysResult<?> upload(MultipartFile file) {
        String originalFilename = file.getOriginalFilename();
        log.info("上传文件：【{}】", originalFilename);
        // 类型校验
        FileType fileType = getFileType(originalFilename);
        UploadInfo putRet = new UploadInfo();
        String upToken = findQiNiuToken();
        try {
            if (StringUtils.isBlank(upToken)) {
                log.error("获取七牛云token为空");
                return null;
            }
            String keyName = UUID.randomUUID().toString();
            //解析上传成功的结果
            Response response = uploadManager.put(file.getBytes(), keyName, upToken);
            putRet = new Gson().fromJson(response.bodyString(), UploadInfo.class);
            putRet.setUrl(storeDomain + "/" + putRet.getKey());
            putRet.setFileName(originalFilename);
            putRet.setFileType(fileType.name());
            log.info("UploadInfo result : {}", putRet);
        } catch (QiniuException ex) {
            log.error("upload() 报错", ex);
            return null;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return SysResult.success(putRet);
    }

    @Override
    public SysResult<?> uploadFileToNx(MultipartFile uploadFile, Integer businessType, Long boId, Integer encryptionType) {
        if (encryptionType != null && encryptionType != 1){
            log.warn("不支持的加密类型：{}", encryptionType);
            return SysResult.fail(-1, "不支持的加密类型");
        }
        String response = "";
        String fileName = uploadFile.getOriginalFilename();
        try {
            // 构建上传URL（带签名）
            String uploadUrl = buildUploadUrl();
            log.info("upload url: {}, fileName: {}, businessType: {}", uploadUrl, fileName, businessType);
            // header：增加 Referer（部分网关/文件服务会校验）
            Map<String, String> headers = new HashMap<>();
            headers.put("Referer", localDomain);
            // 构建请求参数
            Map<String, Object> params = new HashMap<>();
            byte[] bytes = uploadFile.getBytes();
            byte[] encryptedBytes = FileEncryptionUtil.encryptBytes(bytes);
            params.put("file",encryptedBytes );
            // 供 ApacheHttpClient5.postMultipartForm 设置 multipart filename，避免服务端误判类型
            params.put("fileName", fileName);
            // 使用 httpclient 上传文件
            response = ApacheHttpClient5.postMultipartForm(uploadUrl, headers, params);
            log.info("upload success, fileName:{}, response:{}", fileName, response);
            if (response == null || response.isEmpty()) {
                log.error("upload error, fileName={}, response is empty", fileName);
                return SysResult.fail(-1, "上传失败：服务器无响应");
            }
        } catch (Exception e) {
            log.error("upload error, fileName={}, error", fileName, e);
            return SysResult.fail(-1, "上传失败：" + e.getMessage());
        }

        // 解析响应
        try {
            JSONObject jsonObject = JSONObject.parseObject(response);
            int ret = jsonObject.getIntValue("ret");
            if (ret != 0) {
                return SysResult.fail(-1, jsonObject.getString("msg"));
            }
            JSONObject data = jsonObject.getJSONObject("data");
            UploadFileInfo uploadFileInfo = new UploadFileInfo();
            uploadFileInfo.setBusinessType(businessType);
            uploadFileInfo.setFileName(fileName);
            uploadFileInfo.setEncryptionType(encryptionType);
            uploadFileInfo.setFileSize(data.getString("filesize"));
            uploadFileInfo.setFileUrl(data.getString("filepath"));
            uploadFileInfo.setBoId(boId);
            uploadFileInfo.setType(data.getString("uploadType"));
            uploadFileInfo.setPreviewUrl(data.getString("smallIcon"));
            uploadFileInfo.setStatus(true);
            uploadFileInfoDao.insertSelective(uploadFileInfo);
            return SysResult.success();
        } catch (Exception e) {
            log.error("parse upload response error, fileName={}, response={}, error", fileName, response, e);
            return SysResult.fail(-1, "解析上传响应失败：" + e.getMessage());
        }
    }


    @Override
    public SysResult<?> addFile(UploadFileInfoParam param) {
        param.setUpdateTime(new Date());
        param.setCreateTime(new Date());
        uploadFileInfoDao.insertSelective(param);
        return SysResult.success(param);
    }
    @Override
    public void downloadFileFromNx(Long fileId, HttpServletResponse response) {
        InputStream encryptedIn = null;
        try {
            UploadFileInfo uploadFileInfo = uploadFileInfoDao.selectByPrimaryKey(fileId);
            if (uploadFileInfo == null) {
                response.sendError(404, "文件不存在");
                return;
            }
            Integer encryptionType = uploadFileInfo.getEncryptionType();
            if (null == encryptionType || encryptionType != 1) {
                response.sendError(400, "不支持的加密类型");
                return;
            }
            // 2. 通过URL获取加密文件的输入流
            encryptedIn = FileEncryptionUtil.getInputStreamFromUrl(uploadFileInfo.getFileUrl());
            // 3. 设置下载响应头（还原原始文件名）
            String originalFileName = uploadFileInfo.getFileName();
            response.setContentType("application/octet-stream");
            // 解决中文文件名乱码
            response.setHeader("Content-Disposition",
                    "attachment; filename=" + URLEncoder.encode(originalFileName, StandardCharsets.UTF_8));
            // 禁止缓存
            response.setHeader("Pragma", "no-cache");
            response.setHeader("Cache-Control", "no-cache");
            response.setDateHeader("Expires", 0);
            // 4. 核心：流式解密并写入响应流（无内存溢出风险）
            FileEncryptionUtil.decryptFileStream(encryptedIn, response.getOutputStream());

        } catch (Exception e) {
            log.error("文件下载/解密失败：{}", fileId, e);
            try {
                response.sendError(500, "文件下载/解密失败：" + e.getMessage());
            } catch (Exception ex) {
                log.error("响应失败时关闭流失败：{}", fileId, ex);
            }
        } finally {
            // 关闭流，释放资源
            if (encryptedIn != null) {
                try {
                    encryptedIn.close();
                } catch (Exception e) {
                    log.error("关闭加密输入流失败：{}", fileId, e);
                }
            }
        }
    }

    @Override
    public JSONObject selectFilePageInfo(UploadFileInfoParam param) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", Collections.emptyList());
        Integer count = uploadFileInfoDao.selectPageCountByBusinessType(param);
        if (count != null && count > 0) {
            resultObj.put("total", count);
            List<UploadFileInfo> list = uploadFileInfoDao.selectPageListByBusinessType(param);
            resultObj.put("list", list);
        }
        return resultObj;
    }

    @Override
    public void deleteFile(Long fileId, Long loginUserBoId) {
        UploadFileInfo uploadFileInfo = uploadFileInfoDao.selectByPrimaryKey(fileId);
        if (uploadFileInfo == null) {
            log.error("文件不存在，fileId={}", fileId);
            throw new RuntimeException("文件不存在");
        }
        if (!uploadFileInfo.getBoId().equals(loginUserBoId)) {
            log.error("用户【{}】没有权限删除文件【{}】", loginUserBoId, fileId);
            throw new RuntimeException("只能删除自己的文件");
        }
        uploadFileInfoDao.deleteByPrimaryKey(fileId);
    }

    /**
     * 构建带签名的上传URL
     * 格式：{uploadDomain}/upload?timestamp={timestamp}&uploadSource={uploadSource}&sign={sign}
     * sign = MD5(timestamp + uploadCert)
     *
     * @return 带签名的上传URL
     */
    private String buildUploadUrl() {
        Long timestamp = System.currentTimeMillis();
        String sign = MD5.encryption(timestamp + uploadCert);
        String urlStr = MessageFormat.format("{0}/upload?timestamp={1}&uploadSource={2}&sign={3}",
                NX_FILE_SERVER_URL, timestamp.toString(), uploadSource, sign);
        return urlStr;
    }

    private static FileType getFileType(String originalFilename) {
        if (StringUtils.isBlank(originalFilename)) {
            throw new RuntimeException("文件名称为空");
        }
        int suffixIndex = originalFilename.lastIndexOf(".");
        if (suffixIndex <= 0) {
            log.error("文件名称【{}】格式不正确！", originalFilename);
            throw new RuntimeException("文件名称格式不正确");
        }
        String suffixString = originalFilename.substring(suffixIndex);
        FileType fileType = FileType.getAttachmentTypeBySuffix(suffixString);
        if (fileType.equals(FileType.undefined)) {
            log.error("不支持的文件类型,fileName【{}】", originalFilename);
            throw new RuntimeException("不支持的文件类型");
        }
        return fileType;
    }

    /**
     * 判断是否可以上传
     *
     * @param suffixString
     * @return
     */
    public static boolean isAllowUpload(String suffixString) {
        for (String suffixStr : typeSuffix) {
            if (suffixStr.contains(suffixString)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 获取七牛云token
     */
    private static String findQiNiuToken() {
        try {
            String url = NX_FILE_SERVER_URL + "/getToken";
            String result = HttpClientService.doGet(url, null, 10000);
            log.info("获取七牛云token返回的结果是【{}】", result);
            if (StringUtils.isBlank(result)) {
                log.error("获取七牛云Token返回结果为空");
                return null;
            }
            JSONObject jsonObject = JSON.parseObject(result);
            int code = jsonObject.getIntValue("code");
            if (code == 0) {
                result = jsonObject.getString("data");
            } else {
                log.error("获取七牛云Token异常");
                return null;
            }
            return result;
        } catch (Exception e) {
            log.error("getQiNiuToken() 获取七牛token报错", e);
            return null;
        }
    }
}
