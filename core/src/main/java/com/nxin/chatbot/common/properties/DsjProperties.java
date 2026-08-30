package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;


/**
 * 农信网关：大数据
 *
 * @author sunlingjun
 * @date 2023/07/05 10:42
 **/
@Component
@ConfigurationProperties(prefix = "dsj")
@Data
public class DsjProperties {

    private Logger logger = LoggerFactory.getLogger(this.getClass());
    private String host;


    /**
     * 获取猪病分布
     *
     * @param timeout
     * @return
     */
    public JSONObject getPigIllnessDistribution(long timeout) {
        long start = System.currentTimeMillis();
        String url = host + "zhu/getZhuIllnessMap";
        String response = HttpClientService.doGet(url, null, timeout);
        long end = System.currentTimeMillis();
        logger.info("【getPigIllnessDistribution】请求大数据接口：耗时：【{}ms】", end - start);
        JSONObject result = new JSONObject();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject;
            } else {
                logger.info("【结果异常】【getPigIllnessDistribution】请求大数据接口：【{}】", url);
            }
        }
        return result;
    }


}
