package com.nxin.chatbot.digital.service.impl.function;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * {@link FunctionExternalBindingServiceImpl#parseDatasetBindingsFromRedisCache(Object)} 与 Redis 中 JSONArray 缓存形态对齐。
 */
class FunctionExternalBindingServiceImplDatasetBindingDecodeTest {

    @Test
    void parse_null_isMiss() {
        Assertions.assertNull(FunctionExternalBindingServiceImpl.parseDatasetBindingsFromRedisCache(null));
    }

    @Test
    void parse_emptyJsonArray_isHit() {
        List<FunctionExternalBinding> out =
                FunctionExternalBindingServiceImpl.parseDatasetBindingsFromRedisCache(new JSONArray());
        Assertions.assertNotNull(out);
        Assertions.assertTrue(out.isEmpty());
    }

    @Test
    void parse_jsonArrayFromBeans() {
        FunctionExternalBinding b = new FunctionExternalBinding();
        b.setId(1L);
        b.setFunctionId(10L);
        b.setExternalId("ds1");
        JSONArray ja = JSONArray.parseArray(JSON.toJSONString(List.of(b)));
        List<FunctionExternalBinding> out =
                FunctionExternalBindingServiceImpl.parseDatasetBindingsFromRedisCache(ja);
        Assertions.assertEquals(1, out.size());
        Assertions.assertEquals("ds1", out.getFirst().getExternalId());
    }

    @Test
    void parse_nonJsonArray_isMiss() {
        Assertions.assertNull(
                FunctionExternalBindingServiceImpl.parseDatasetBindingsFromRedisCache(List.of("legacy")));
    }
}
