package com.nxin.chatbot.knowledge.zsk.support;

import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ZskKnowledgeChunkDeduplicatorTest {

    @Test
    void deduplicate_removesExactDuplicatesAndKeepsHigherScore() {
        List<ZskRetrieveChunk> chunks = List.of(
                ZskRetrieveChunk.of("kb", "d1", "退款规则说明", 0.80, "embedding"),
                ZskRetrieveChunk.of("kb", "d1", "退款规则说明", 0.92, "embedding"),
                ZskRetrieveChunk.of("kb", "d2", "其它内容", 0.70, "embedding")
        );

        List<ZskRetrieveChunk> dedup = ZskKnowledgeChunkDeduplicator.deduplicate(chunks);

        assertEquals(2, dedup.size());
        assertEquals(0.92, dedup.get(0).getScore());
        assertEquals("退款规则说明", dedup.get(0).getContent());
    }

    @Test
    void deduplicate_skipsChunkContainedInHigherScoreChunk() {
        List<ZskRetrieveChunk> chunks = List.of(
                ZskRetrieveChunk.of("kb", "d1", "退款规则：购买后7日内可无理由退款，特殊商品除外。", 0.90, "embedding"),
                ZskRetrieveChunk.of("kb", "d2", "购买后7日内可无理由退款", 0.85, "embedding")
        );

        List<ZskRetrieveChunk> dedup = ZskKnowledgeChunkDeduplicator.deduplicate(chunks);

        assertEquals(1, dedup.size());
        assertEquals("d1", dedup.get(0).getKnowledgeId());
    }
}
