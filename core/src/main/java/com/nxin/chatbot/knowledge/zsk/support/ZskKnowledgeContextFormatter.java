package com.nxin.chatbot.knowledge.zsk.support;

import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveChunk;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Locale;

/**
 * 将去重后的召回分片格式化为 LLM 可读的参考知识块（带清晰标识，不含原始 UUID）。
 */
public final class ZskKnowledgeContextFormatter {

    public static final String SECTION_HEADER = "【参考知识库】";
    public static final String SECTION_FOOTER = "【参考知识库结束】";
    public static final String EMPTY_HINT = "（本次未检索到与问题相关的知识库内容，请基于通用能力作答。）";

    private ZskKnowledgeContextFormatter() {
    }

    /**
     * @param chunks           去重后的分片
     * @param maxInjectChars   注入上下文总字符上限（含标题行）
     */
    public static String format(List<ZskRetrieveChunk> chunks, int maxInjectChars) {
        if (chunks == null || chunks.isEmpty()) {
            return "";
        }
        int limit = maxInjectChars > 0 ? maxInjectChars : Integer.MAX_VALUE;
        StringBuilder sb = new StringBuilder();
        sb.append(SECTION_HEADER).append('\n');
        sb.append("以下内容由知识库检索生成，仅供作答参考；请勿向用户罗列来源编号、UUID 或内部标识。\n");

        int index = 1;
        int used = sb.length();
        for (ZskRetrieveChunk chunk : chunks) {
            String block = formatChunk(index, chunk);
            if (used + block.length() > limit) {
                if (index == 1) {
                    block = truncateBlock(block, limit - used);
                    sb.append(block);
                }
                sb.append("\n（后续片段因长度限制已省略）");
                break;
            }
            sb.append(block);
            used += block.length();
            index++;
        }
        sb.append('\n').append(SECTION_FOOTER);
        return sb.toString();
    }

    public static String formatEmptyNotice() {
        return SECTION_HEADER + "\n" + EMPTY_HINT + "\n" + SECTION_FOOTER;
    }

    private static String formatChunk(int index, ZskRetrieveChunk chunk) {
        StringBuilder block = new StringBuilder();
        block.append("\n[片段-").append(index);
        if (chunk.getScore() != null) {
            block.append(" | 相关度 ").append(formatScore(chunk.getScore()));
        }
        block.append("]\n");
        block.append(StringUtils.trimToEmpty(chunk.getContent())).append('\n');
        return block.toString();
    }

    static String formatScore(double score) {
        return String.format(Locale.ROOT, "%.2f", score);
    }

    private static String truncateBlock(String block, int maxLen) {
        if (maxLen <= 0 || block.length() <= maxLen) {
            return block;
        }
        return block.substring(0, maxLen) + "…";
    }
}
