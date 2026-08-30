package com.nxin.chatbot.knowledge.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.dao.KnowledgeBaseDao;
import com.nxin.chatbot.digital.dao.KnowledgeBaseEnterpriseDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.digital.domain.KnowledgeBaseEnterprise;
import com.nxin.chatbot.knowledge.zsk.ZskKnowledgeConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnterpriseKbScopeFilterTest {

    @Mock
    private KnowledgeBaseDao knowledgeBaseDao;
    @Mock
    private KnowledgeBaseEnterpriseDao knowledgeBaseEnterpriseDao;

    private EnterpriseKbScopeFilter filter;

    @BeforeEach
    void setUp() {
        filter = new EnterpriseKbScopeFilter(knowledgeBaseDao, knowledgeBaseEnterpriseDao);
    }

    @Test
    void resolveEffective_platformUsesSessionEnterprise() {
        DigitalHuman dh = platformHuman();
        assertEquals(100L, filter.resolveEffectiveEnterpriseId(dh, 100L));
        assertNull(filter.resolveEffectiveEnterpriseId(dh, (Long) null));
    }

    @Test
    void resolveEffective_enterpriseHumanIgnoresSession() {
        DigitalHuman dh = enterpriseHuman(200L);
        assertEquals(200L, filter.resolveEffectiveEnterpriseId(dh, 999L));
    }

    @Test
    void isAllowed_multiEnterpriseKb() {
        assertTrue(filter.isAllowed(Set.of(100L, 200L), 100L));
        assertTrue(filter.isAllowed(Set.of(0L, 200L), null));
        assertEquals(false, filter.isAllowed(Set.of(200L), 100L));
    }

    @Test
    void filterBusinessIds_usesJunctionEnterprises() {
        KnowledgeBase p = kb(1L, "p");
        KnowledgeBase multi = kb(2L, "multi");
        KnowledgeBase onlyB = kb(3L, "b");
        when(knowledgeBaseDao.selectActiveByBusinessIds(anyList())).thenReturn(List.of(p, multi, onlyB));
        when(knowledgeBaseEnterpriseDao.selectByKnowledgeIds(anyList())).thenReturn(List.of(
                rel(1L, 0L),
                rel(2L, 100L),
                rel(2L, 200L),
                rel(3L, 200L)
        ));
        List<String> allowed = filter.filterBusinessIds(List.of("p", "multi", "b", "unknown"), 100L);
        assertEquals(List.of("p", "multi"), allowed);
    }

    @Test
    void filterMsgInput_rewritesKnowledgeBaseIds() {
        KnowledgeBase ok = kb(1L, "ok");
        KnowledgeBase bad = kb(2L, "bad");
        when(knowledgeBaseDao.selectActiveByBusinessIds(anyList())).thenReturn(List.of(ok, bad));
        when(knowledgeBaseEnterpriseDao.selectByKnowledgeIds(anyList())).thenReturn(List.of(
                rel(1L, 100L),
                rel(2L, 200L)
        ));
        JSONObject msg = new JSONObject();
        msg.put(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS, JSONArray.of("ok", "bad"));
        filter.filterMsgInputKnowledgeBaseIds(msg, 100L);
        assertEquals(List.of("ok"), msg.getList(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS, String.class));
    }

    @Test
    void filterV3_usesEnterpriseIdsArray() {
        JSONObject a = new JSONObject();
        a.put("id", "a");
        a.put("enterpriseIds", List.of(100L, 200L));
        JSONObject b = new JSONObject();
        b.put("id", "b");
        b.put("enterpriseIds", List.of(200L));
        JSONObject p = new JSONObject();
        p.put("id", "p");
        p.put("enterpriseIds", List.of(0L));
        List<JSONObject> filtered = filter.filterV3CacheItems(List.of(a, b, p), 100L);
        assertEquals(2, filtered.size());
        assertTrue(filtered.stream().anyMatch(i -> "a".equals(i.getString("id"))));
        assertTrue(filtered.stream().anyMatch(i -> "p".equals(i.getString("id"))));
    }

    @Test
    void filterV3_acceptsStringEnterpriseIds_forJsSafeIds() {
        long big = 634086739144001641L;
        JSONObject a = new JSONObject();
        a.put("id", "a");
        a.put("enterpriseIds", List.of(String.valueOf(big)));
        JSONObject p = new JSONObject();
        p.put("id", "p");
        p.put("enterpriseIds", List.of("0"));
        List<JSONObject> filtered = filter.filterV3CacheItems(List.of(a, p), big);
        assertEquals(2, filtered.size());
    }

    private static DigitalHuman platformHuman() {
        DigitalHuman dh = new DigitalHuman();
        dh.setType((byte) 0);
        dh.setEnterpriseId(0L);
        return dh;
    }

    private static DigitalHuman enterpriseHuman(long enterpriseId) {
        DigitalHuman dh = new DigitalHuman();
        dh.setType((byte) 1);
        dh.setEnterpriseId(enterpriseId);
        return dh;
    }

    private static KnowledgeBase kb(long knowledgeId, String id) {
        KnowledgeBase kb = new KnowledgeBase();
        kb.setKnowledgeId(knowledgeId);
        kb.setBusinessId(id);
        kb.setKnowledgeName(id);
        kb.setBaseType(3);
        return kb;
    }

    private static KnowledgeBaseEnterprise rel(long knowledgeId, long enterpriseId) {
        KnowledgeBaseEnterprise rel = new KnowledgeBaseEnterprise();
        rel.setKnowledgeId(knowledgeId);
        rel.setEnterpriseId(enterpriseId);
        rel.setStatus(true);
        return rel;
    }
}
