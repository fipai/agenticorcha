package com.nxin.chatbot.schedule.support;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 兼容 JSON 数组元素为 number / string，以及单值 number / string。
 */
public class FlexibleLongListDeserializer extends JsonDeserializer<List<Long>> {

    @Override
    public List<Long> deserialize(JsonParser parser, DeserializationContext ctxt) throws IOException {
        JsonNode node = parser.getCodec().readTree(parser);
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isArray()) {
            List<Long> out = new ArrayList<>();
            for (JsonNode item : node) {
                Long id = ScheduleExecutorUserIdsResolver.coerceLong(item);
                if (id != null) {
                    out.add(id);
                }
            }
            return out;
        }
        Long single = ScheduleExecutorUserIdsResolver.coerceLong(node);
        return single != null ? List.of(single) : List.of();
    }
}
