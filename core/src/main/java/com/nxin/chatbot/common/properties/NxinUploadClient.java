package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.properties.vo.EncryptUploadEntity;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.ApacheHttpClient5;
import com.nxin.common.utils.DateUtils;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * 农信文件上传
 *
 * @author slj
 * @date 2023/12/13 17:02
 **/
@Component
@ConfigurationProperties(prefix = "nxinupload")
@Data
public class NxinUploadClient {
    private static Logger logger = LoggerFactory.getLogger(NxinUploadClient.class);
    private String host;
    private String persistentUpload;


    /**
     * 1、上传图片文件
     *
     * @param base64Image 图片base64编码
     * @param prefix      图片名前缀
     * @return 七牛地址
     */
    public String uploadBase64Image(String base64Image, String prefix) {
        //去除base64图片的前缀
        base64Image = base64Image.replaceFirst("data:(.+?);base64,", "");
        byte[] imageBytes = Base64.getDecoder().decode(base64Image);
        Map<String, String> header = new HashMap<>();
        header.put("Referer", "chatapi.nxin.com");
        Map<String, Object> pd = new HashMap<>();
        pd.put("file", imageBytes);
        String key = String.format("echarts/%s/%s", DateUtils.dateTimeNow(DateUtils.YYYY_MM_DD), prefix);
        pd.put("key", key);
        long start = System.currentTimeMillis();
        String response = ApacheHttpClient5.postMultipartForm(host + persistentUpload, header, pd);
        long end = System.currentTimeMillis();
        String url = "";
        if (null != response) {
            logger.info("【文件上传】图片上传耗时：【{}ms】,参数key：{}", end - start, key);
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                url = jsonObject.getObject(Constants.DATA, EncryptUploadEntity.class).getUrl();
            }
            else {
                logger.info("【文件上传-异常】 key：{}, response:{}", key, response);
            }
        }
        return url;
    }
}
