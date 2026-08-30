package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.digital.vo.ReplyTimingMetricSampleVo;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ReplyTimingPercentileSupport {

    private ReplyTimingPercentileSupport() {
    }

    public static Integer percentileMs(List<Integer> samples, double p) {
        if (samples == null || samples.isEmpty()) {
            return null;
        }
        List<Integer> values = samples.stream().sorted().toList();
        int index = (int) Math.ceil(p * values.size()) - 1;
        index = Math.max(0, Math.min(index, values.size() - 1));
        return values.get(index);
    }


    public static Map<String, Integer> p95ByGroupKey(List<ReplyTimingMetricSampleVo> rows) {
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        Map<String, List<Integer>> grouped = new HashMap<>();
        for (ReplyTimingMetricSampleVo row : rows) {
            if (row == null || row.getTotalMs() == null) {
                continue;
            }
            String key = row.getGroupKey();
            if (key == null || key.isBlank()) {
                continue;
            }
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row.getTotalMs());
        }
        return toPercentileMap(grouped);
    }

    public static Map<String, Integer> p95ByStatDate(List<ReplyTimingMetricSampleVo> rows) {
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        Map<String, List<Integer>> grouped = new HashMap<>();
        for (ReplyTimingMetricSampleVo row : rows) {
            if (row == null || row.getTotalMs() == null || row.getStatDate() == null) {
                continue;
            }
            grouped.computeIfAbsent(formatDay(row.getStatDate()), ignored -> new ArrayList<>()).add(row.getTotalMs());
        }
        return toPercentileMap(grouped);
    }

    public static String formatDay(Date date) {
        if (date == null) {
            return "";
        }
        LocalDate localDate;
        if (date instanceof java.sql.Date sqlDate) {
            localDate = sqlDate.toLocalDate();
        } else {
            localDate = date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        }
        return localDate.toString();
    }

    private static Map<String, Integer> toPercentileMap(Map<String, List<Integer>> grouped) {
        if (grouped.isEmpty()) {
            return Map.of();
        }
        Map<String, Integer> result = new HashMap<>(grouped.size());
        for (Map.Entry<String, List<Integer>> entry : grouped.entrySet()) {
            result.put(entry.getKey(), percentileMs(entry.getValue(), 0.95));
        }
        return result;
    }

    public static List<Integer> empty() {
        return Collections.emptyList();
    }
}
