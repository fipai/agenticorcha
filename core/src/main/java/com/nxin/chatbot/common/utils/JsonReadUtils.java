package com.nxin.chatbot.common.utils;


import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;

/**
 * @author sunlingjun
 */
@Component
public class JsonReadUtils {
    private static final Logger logger = LoggerFactory.getLogger(JsonReadUtils.class);

    public static <T> T readJsonFromClassPath(String path, Type type) {

        ClassPathResource resource = new ClassPathResource(path);
        try {
            if (resource.exists()) {
                return JSON.parseObject(
                        resource.getInputStream(),
                        StandardCharsets.UTF_8,
                        type,
                        //
                        JSONReader.Feature.SupportArrayToBean,
                        //
                        JSONReader.Feature.SupportAutoType,
                        //
                        JSONReader.Feature.AllowUnQuotedFieldNames,
                        //
                        JSONReader.Feature.UseBigDecimalForDoubles);
            }
        } catch (Exception e) {
            logger.error("JSON文件解析异常：{}", e.getMessage());
            return null;
        }

        return null;
    }

}
