package com.nxin.chatbot.upload;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.properties.vo.EncryptUploadEntity;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.ApacheHttpClient5;
import com.nxin.common.utils.DateUtils;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

public class TestUpload {
    private static Logger logger = LoggerFactory.getLogger(TestUpload.class);

    @Test
    public void testFileUpload() {
        File file = new File("E:\\workspringboot\\agenticorcha-console-service\\doc\\AI云盒实施教程.pdf");

        //去除base64图片的前缀
        Map<String, String> header = new HashMap<>();
        header.put("Referer", "chatapi.nxin.com");
        Map<String, Object> pd = new HashMap<>();
        pd.put("file", file);
        String key = String.format("echarts/%s/%s", DateUtils.dateTimeNow(DateUtils.YYYY_MM_DD), "nxin-upload");
        pd.put("key", key);
        long start = System.currentTimeMillis();
        String response = ApacheHttpClient5.postMultipartForm( "https://fileserver.nxin.com/persistentUpload", header, pd);
        long end = System.currentTimeMillis();
        String url = "";
        if (null != response) {
            logger.info("【文件上传】上传耗时：【{}ms】,参数key：{}", end - start, key);
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                url = jsonObject.getObject(Constants.DATA, EncryptUploadEntity.class).getUrl();
            }
            else {
                logger.info("【文件上传-异常】 key：{}, response:{}", key, response);
            }
        }
        logger.info("【文件上传-成功】 key：{}, url:{}", key, url);
    }
}
