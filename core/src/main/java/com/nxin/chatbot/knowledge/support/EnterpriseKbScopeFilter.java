package com.nxin.chatbot.knowledge.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.dao.KnowledgeBaseDao;
import com.nxin.chatbot.digital.dao.KnowledgeBaseEnterpriseDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.digital.domain.KnowledgeBaseEnterprise;
import com.nxin.chatbot.knowledge.zsk.ZskKnowledgeConstants;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 按有效企业裁剪知识库候选（绑定 ∪ msgInput）。
 * <p>
 * 知识库可归属多个企业（knowledge_base_enterprise）；命中条件为集合含平台 0 或含有效企业。
 */
@Component
public class EnterpriseKbScopeFilter {

    private static final Logger log = LoggerFactory.getLogger(EnterpriseKbScopeFilter.class);

    public static final long PLATFORM_ENTERPRISE_ID = 0L;

    private final KnowledgeBaseDao knowledgeBaseDao;
    private final KnowledgeBaseEnterpriseDao knowledgeBaseEnterpriseDao;

    public EnterpriseKbScopeFilter(KnowledgeBaseDao knowledgeBaseDao,
                                   KnowledgeBaseEnterpriseDao knowledgeBaseEnterpriseDao) {
        this.knowledgeBaseDao = knowledgeBaseDao;
        this.knowledgeBaseEnterpriseDao = knowledgeBaseEnterpriseDao;
    }

    public boolean isPlatformDigitalHuman(DigitalHuman digitalHuman) {
        if (digitalHuman == null) {
            return true;
        }
        if (digitalHuman.getType() != null && digitalHuman.getType() == 0) {
            return true;
        }
        Long enterpriseId = digitalHuman.getEnterpriseId();
        return enterpriseId == null || enterpriseId <= 0L;
    }

    public Long resolveEffectiveEnterpriseId(DigitalHuman digitalHuman, Long sessionEnterpriseId) {
        if (isPlatformDigitalHuman(digitalHuman)) {
            if (sessionEnterpriseId != null && sessionEnterpriseId > 0L) {
                return sessionEnterpriseId;
            }
            return null;
        }
        return digitalHuman.getEnterpriseId();
    }

    public Long resolveEffectiveEnterpriseId(DigitalHuman digitalHuman, String sessionEnterpriseId) {
        return resolveEffectiveEnterpriseId(digitalHuman, parseEnterpriseId(sessionEnterpriseId));
    }

    public static Long parseEnterpriseId(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        try {
            long value = Long.parseLong(raw.trim());
            return value > 0L ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 知识库企业集合是否对有效企业可见。
     */
    public boolean isAllowed(Set<Long> kbEnterpriseIds, Long effectiveEnterpriseId) {
        Set<Long> ents = kbEnterpriseIds == null ? Set.of() : kbEnterpriseIds;
        if (ents.contains(PLATFORM_ENTERPRISE_ID)) {
            return true;
        }
        return effectiveEnterpriseId != null && ents.contains(effectiveEnterpriseId);
    }

    /** 单企业字段兼容；优先使用 {@link #isAllowed(Set, Long)} */
    @Deprecated
    public boolean isAllowed(Long kbEnterpriseId, Long effectiveEnterpriseId) {
        Set<Long> set = new HashSet<>(1);
        set.add(kbEnterpriseId == null ? PLATFORM_ENTERPRISE_ID : kbEnterpriseId);
        return isAllowed(set, effectiveEnterpriseId);
    }

    public List<KnowledgeBase> filterKnowledgeBases(List<KnowledgeBase> list, Long effectiveEnterpriseId) {
        if (CollectionUtils.isEmpty(list)) {
            return List.of();
        }
        Map<Long, Set<Long>> byKbId = loadEnterpriseIdsByKnowledgeIds(list.stream()
                .filter(kb -> kb != null && kb.getKnowledgeId() != null)
                .map(KnowledgeBase::getKnowledgeId)
                .toList());
        List<KnowledgeBase> allowed = new ArrayList<>(list.size());
        for (KnowledgeBase kb : list) {
            if (kb == null) {
                continue;
            }
            Set<Long> ents = resolveEnterpriseSet(kb, byKbId);
            if (isAllowed(ents, effectiveEnterpriseId)) {
                kb.setEnterpriseIds(ents.stream().map(String::valueOf).toList());
                allowed.add(kb);
            }
        }
        return allowed;
    }

    public JSONObject filterMsgInputKnowledgeBaseIds(JSONObject msgInput, Long effectiveEnterpriseId) {
        if (msgInput == null) {
            return null;
        }
        JSONArray rawIds = msgInput.getJSONArray(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS);
        if (rawIds == null || rawIds.isEmpty()) {
            return msgInput;
        }
        List<String> candidates = new ArrayList<>(rawIds.size());
        for (int i = 0; i < rawIds.size(); i++) {
            String id = StringUtils.trimToNull(rawIds.getString(i));
            if (id != null) {
                candidates.add(id);
            }
        }
        List<String> filtered = filterBusinessIds(candidates, effectiveEnterpriseId);
        msgInput.put(ZskKnowledgeConstants.FIELD_KNOWLEDGE_BASE_IDS, filtered);
        return msgInput;
    }

    public List<String> filterBusinessIds(List<String> candidates, Long effectiveEnterpriseId) {
        if (CollectionUtils.isEmpty(candidates)) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>(candidates);
        List<KnowledgeBase> rows = knowledgeBaseDao.selectActiveByBusinessIds(new ArrayList<>(unique));
        Map<Long, Set<Long>> byKbId = loadEnterpriseIdsByKnowledgeIds(rows.stream()
                .filter(kb -> kb != null && kb.getKnowledgeId() != null)
                .map(KnowledgeBase::getKnowledgeId)
                .toList());

        Map<String, Set<Long>> idToEnterprises = new HashMap<>();
        if (!CollectionUtils.isEmpty(rows)) {
            for (KnowledgeBase kb : rows) {
                Set<Long> ents = resolveEnterpriseSet(kb, byKbId);
                String businessId = StringUtils.trimToNull(kb.getBusinessId());
                String name = StringUtils.trimToNull(kb.getKnowledgeName());
                if (businessId != null) {
                    idToEnterprises.put(businessId, ents);
                }
                if (name != null) {
                    idToEnterprises.put(name, ents);
                }
            }
        }
        List<String> allowed = new ArrayList<>();
        List<String> dropped = new ArrayList<>();
        for (String id : unique) {
            Set<Long> ents = idToEnterprises.get(id);
            if (ents == null) {
                dropped.add(id);
                continue;
            }
            if (isAllowed(ents, effectiveEnterpriseId)) {
                allowed.add(id);
            } else {
                dropped.add(id);
            }
        }
        if (!dropped.isEmpty()) {
            log.warn("EnterpriseKbScopeFilter dropped knowledge_base_ids={}, effectiveEnterpriseId={}",
                    dropped, effectiveEnterpriseId);
        }
        return allowed;
    }

    public List<JSONObject> filterV3CacheItems(List<JSONObject> items, Long effectiveEnterpriseId) {
        if (CollectionUtils.isEmpty(items)) {
            return Collections.emptyList();
        }
        List<JSONObject> allowed = new ArrayList<>(items.size());
        List<String> dropped = new ArrayList<>();
        for (JSONObject item : items) {
            if (item == null) {
                continue;
            }
            Set<Long> ents = readEnterpriseIdsFromV3Item(item);
            if (isAllowed(ents, effectiveEnterpriseId)) {
                allowed.add(item);
            } else {
                dropped.add(item.getString("id"));
            }
        }
        if (!dropped.isEmpty()) {
            log.warn("EnterpriseKbScopeFilter dropped V3 knowledge items={}, effectiveEnterpriseId={}",
                    dropped, effectiveEnterpriseId);
        }
        return allowed;
    }

    private Set<Long> readEnterpriseIdsFromV3Item(JSONObject item) {
        Set<Long> ents = new HashSet<>();
        JSONArray arr = item.getJSONArray("enterpriseIds");
        if (arr != null && !arr.isEmpty()) {
            for (int i = 0; i < arr.size(); i++) {
                Long v = parseJsonEnterpriseId(arr.get(i));
                if (v != null) {
                    ents.add(v);
                }
            }
        }
        if (ents.isEmpty()) {
            Long single = parseJsonEnterpriseId(item.get("enterpriseId"));
            ents.add(single == null ? PLATFORM_ENTERPRISE_ID : single);
        }
        return ents;
    }

    private static Long parseJsonEnterpriseId(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            return number.longValue();
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Map<Long, Set<Long>> loadEnterpriseIdsByKnowledgeIds(List<Long> knowledgeIds) {
        Map<Long, Set<Long>> map = new HashMap<>();
        if (CollectionUtils.isEmpty(knowledgeIds)) {
            return map;
        }
        List<KnowledgeBaseEnterprise> rows = knowledgeBaseEnterpriseDao.selectByKnowledgeIds(knowledgeIds);
        if (CollectionUtils.isEmpty(rows)) {
            return map;
        }
        for (KnowledgeBaseEnterprise row : rows) {
            if (row == null || row.getKnowledgeId() == null) {
                continue;
            }
            long ent = row.getEnterpriseId() == null ? PLATFORM_ENTERPRISE_ID : row.getEnterpriseId();
            map.computeIfAbsent(row.getKnowledgeId(), k -> new HashSet<>()).add(ent);
        }
        return map;
    }

    private Set<Long> resolveEnterpriseSet(KnowledgeBase kb, Map<Long, Set<Long>> byKbId) {
        if (kb.getKnowledgeId() != null && byKbId.containsKey(kb.getKnowledgeId())) {
            return byKbId.get(kb.getKnowledgeId());
        }
        if (!CollectionUtils.isEmpty(kb.getEnterpriseIds())) {
            Set<Long> fromStrings = new HashSet<>();
            for (String raw : kb.getEnterpriseIds()) {
                Long id = parseJsonEnterpriseId(raw);
                if (id != null) {
                    fromStrings.add(id);
                }
            }
            if (!fromStrings.isEmpty()) {
                return fromStrings;
            }
        }
        Set<Long> fallback = new HashSet<>(1);
        Long single = parseJsonEnterpriseId(kb.getEnterpriseId());
        fallback.add(single == null ? PLATFORM_ENTERPRISE_ID : single);
        return fallback;
    }
}
