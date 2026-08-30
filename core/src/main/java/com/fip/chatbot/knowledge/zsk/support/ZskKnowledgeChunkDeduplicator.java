package com.nxin.chatbot.knowledge.zsk.support;

import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveChunk;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 召回分片去冗余：按相关度排序，去除完全重复与被更高分片段包含的冗余内容。
 */
public final class ZskKnowledgeChunkDeduplicator {

    private ZskKnowledgeChunkDeduplicator() {
    }

    public static List<ZskRetrieveChunk> deduplicate(List<ZskRetrieveChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return List.of();
        }
        List<ZskRetrieveChunk> sorted = new ArrayList<>(chunks);
        sorted.sort(Comparator
                .comparing(ZskKnowledgeChunkDeduplicator::scoreOf, Comparator.reverseOrder())
                .thenComparing(chunk -> StringUtils.defaultString(chunk.getContent()).length(), Comparator.reverseOrder()));

        List<ZskRetrieveChunk> accepted = new ArrayList<>();
        List<String> acceptedNormalized = new ArrayList<>();

        for (ZskRetrieveChunk chunk : sorted) {
            String content = StringUtils.trimToNull(chunk.getContent());
            if (content == null) {
                continue;
            }
            String normalized = normalize(content);
            if (normalized.isEmpty()) {
                continue;
            }
            if (isDuplicate(normalized, acceptedNormalized)) {
                continue;
            }
            if (isContainedByAccepted(normalized, acceptedNormalized)) {
                continue;
            }
            accepted.add(chunk);
            acceptedNormalized.add(normalized);
        }
        return accepted;
    }

    private static boolean isDuplicate(String normalized, List<String> acceptedNormalized) {
        for (String existing : acceptedNormalized) {
            if (existing.equals(normalized)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 若当前片段已被已接受片段包含（且长度差距明显），视为冗余。
     */
    private static boolean isContainedByAccepted(String normalized, List<String> acceptedNormalized) {
        if (normalized.length() < 8) {
            return false;
        }
        for (String existing : acceptedNormalized) {
            if (existing.contains(normalized)) {
                return true;
            }
        }
        return false;
    }

    static String normalize(String content) {
        return content.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private static double scoreOf(ZskRetrieveChunk chunk) {
        if (chunk.getScore() == null) {
            return 0D;
        }
        return chunk.getScore();
    }

    /**
     * 同一 knowledgeId 下保留得分最高的一条（可选二次合并，供统计用）。
     */
    public static Map<String, ZskRetrieveChunk> bestByKnowledgeId(List<ZskRetrieveChunk> chunks) {
        Map<String, ZskRetrieveChunk> best = new LinkedHashMap<>();
        for (ZskRetrieveChunk chunk : chunks) {
            String key = StringUtils.defaultIfBlank(chunk.getKnowledgeId(), chunk.getKnowledgeBaseId());
            if (key == null) {
                continue;
            }
            ZskRetrieveChunk existing = best.get(key);
            if (existing == null || scoreOf(chunk) > scoreOf(existing)) {
                best.put(key, chunk);
            }
        }
        return best;
    }
}
