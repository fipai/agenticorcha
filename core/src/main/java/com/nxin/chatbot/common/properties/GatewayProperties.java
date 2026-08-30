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
 * 农信网关配置属性
 * #网关外网
 * wg.url = <a href="https://open.t.nxin.com">https://open.t.nxin.com</a>
 * #网关内网
 * wg.innerurl = <a href="http://open.i.t.nxin.com">http://open.i.t.nxin.com</a>
 */
@Component
@ConfigurationProperties(prefix = "gateway")
@Data
public class GatewayProperties {

    private static final Logger logger = LoggerFactory.getLogger(GatewayProperties.class);

    private String url;

    /**
     * 获取指标历史数据
     *
     * @return
     */
    public JSONObject reqMetricTreadHttp(JSONObject pd) {
        long start = System.currentTimeMillis();
        String  reqUrl = url  + "api/nxin.dsjapi.imp.getIndexMiddlePlatform.list/1.0?open_req_src=chatbot&code=d3";
        String response = HttpClientService.doPostJson(reqUrl, null, JSON.toJSONString(pd));
        long end = System.currentTimeMillis();
        logger.info("【metricLineage】请求获取指标血缘接口result：耗时：【{}ms】,参数：{}, response:{}", end - start, pd.toString(), response);
        JSONObject result = new JSONObject();
        if (null != response) {
            JSONObject jsonObject = JSON.parseObject(response);
            if (0 == jsonObject.getIntValue(Constants.CODE)) {
                return jsonObject;
            } else {
                logger.info("【结果异常】【metricTread】请求获取指标趋势接口：【{}】", reqUrl);
            }
        }
        return result;
    }


}
