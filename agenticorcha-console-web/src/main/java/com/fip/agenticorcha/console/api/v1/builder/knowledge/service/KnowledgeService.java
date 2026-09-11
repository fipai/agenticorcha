package com.fip.agenticorcha.console.api.v1.builder.knowledge.service;

import com.fip.agenticorcha.console.api.v1.builder.knowledge.dto.IndexConfigDto;
import com.fip.agenticorcha.console.api.v1.builder.knowledge.dto.KnowledgeDto;
import com.fip.agenticorcha.console.api.v1.builder.knowledge.dto.RetrievalConfigDto;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipKnowledgeClient;
import com.fip.agenticorcha.console.integration.fip.FipKnowledgeWriteClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Service for the {@code /api/v1/knowledge*} surface.
 *
 * <p>For Phase 4 the read endpoints proxy fip's {@code /api/v1/knowledge}
 * (via {@link FipKnowledgeClient}). Writes are stubbed until fip exposes
 * the corresponding endpoints (PHASE4-PLAN §9 risk register).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class KnowledgeService {

    private final FipKnowledgeClient fipKnowledgeClient;
    private final FipKnowledgeWriteClient fipKnowledgeWriteClient;

    public PageResponse<KnowledgeDto> list(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listKnowledge tenant={} page={} pageSize={}",
                principal != null ? principal.tenantId() : null,
                pageReq.page(), pageReq.pageSize());

        List<Map<String, Object>> raw = safeListKnowledge();
        List<KnowledgeDto> all = new ArrayList<>(raw.size());
        for (Map<String, Object> entry : raw) {
            all.add(toKnowledgeDto(entry));
        }

        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        return PageResponse.of(all.subList(from, to), total, pageReq.page(), pageReq.pageSize());
    }

    public KnowledgeDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "knowledge id is required");
        }
        List<Map<String, Object>> raw = safeListKnowledge();
        for (Map<String, Object> row : raw) {
            Object rowId = row.get("knowledge_id");
            if (rowId == null) rowId = row.get("id");
            if (rowId != null && id.equals(rowId.toString())) {
                return toKnowledgeDto(row);
            }
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "knowledge not found: " + id);
    }

    public KnowledgeDto create(UserPrincipal principal, String name, String description,
                                List<String> datasetIds) {
        if (principal == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "principal missing");
        }
        if (name == null || name.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "knowledge name is required");
        }
        log.info("createKnowledge tenant={} name={}", principal.tenantId(), name);
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("title", name);
        body.put("meta", description == null ? "" : description);
        Map<String, Object> raw = fipKnowledgeWriteClient.createKnowledge(body);
        return toKnowledgeDto(raw);
    }

    /**
     * Update the index configuration for a knowledge base.
     *
     * <p>Forwards to fip's dedicated {@code PUT /api/v1/knowledge/{id}/index-config}
     * so the typed cfg survives the round-trip. fip persists it into the
     * {@code meta} column as a {@code [index]{json}} marker line until the
     * ORM gains a real column.
     */
    public KnowledgeDto updateIndexConfig(UserPrincipal principal, String id, IndexConfigDto cfg) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "knowledge id is required");
        }
        if (cfg == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "index config is required");
        }
        log.info("updateIndexConfig tenant={} id={}", principal.tenantId(), id);
        Map<String, Object> raw = fipKnowledgeWriteClient.updateIndexConfig(id, cfg.toMap());
        return toKnowledgeDto(raw);
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "knowledge id is required");
        }
        log.info("deleteKnowledge tenant={} id={}", principal.tenantId(), id);
        fipKnowledgeWriteClient.deleteKnowledge(id);
    }

    // --- normalization ---

    static KnowledgeDto toKnowledgeDto(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return new KnowledgeDto(null, null, "", Collections.emptyList(),
                    new IndexConfigDto("dense", 512, 50, null),
                    new RetrievalConfigDto("vector", 5, 0.7),
                    Instant.now(), Instant.now());
        }
        Object idRaw = raw.get("knowledge_id");
        if (idRaw == null) idRaw = raw.get("id");

        List<String> datasetIds = Collections.emptyList();
        Object dsRaw = raw.get("dataset_ids");
        if (dsRaw instanceof List<?> list) {
            datasetIds = new ArrayList<>(list.size());
            for (Object o : list) {
                if (o != null) datasetIds.add(o.toString());
            }
        }

        Map<String, Object> idxMap = castMap(raw.get("index_config"));
        IndexConfigDto idx = idxMap == null
                ? new IndexConfigDto("dense", 512, 50, null)
                : new IndexConfigDto(
                        stringOrDefault(idxMap.get("type"), "dense"),
                        intOrDefault(idxMap.get("chunk_size"), 512),
                        intOrDefault(idxMap.get("overlap"), 50),
                        stringOrNull(idxMap.get("embedding_model")));

        Map<String, Object> retrMap = castMap(raw.get("retrieval"));
        RetrievalConfigDto retr = retrMap == null
                ? new RetrievalConfigDto("vector", 5, 0.7)
                : new RetrievalConfigDto(
                        stringOrDefault(retrMap.get("strategy"), "vector"),
                        intOrDefault(retrMap.get("top_k"), 5),
                        doubleOrDefault(retrMap.get("min_score"), 0.7));

        Instant createdAt = toInstant(raw.get("created_at"));
        if (createdAt == null) createdAt = Instant.now();
        Instant updatedAt = toInstant(raw.get("updated_at"));
        if (updatedAt == null) updatedAt = Instant.now();
        return new KnowledgeDto(
                idRaw == null ? null : idRaw.toString(),
                stringOrNull(raw.get("name")),
                stringOrDefault(raw.get("description"), ""),
                datasetIds,
                idx,
                retr,
                createdAt,
                updatedAt
        );
    }

    private List<Map<String, Object>> safeListKnowledge() {
        try {
            return fipKnowledgeClient.listKnowledge();
        } catch (BizException e) {
            log.warn("fip listKnowledge failed; returning empty: {}", e.getMessage());
            return Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object raw) {
        if (raw instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        return null;
    }

    private static Instant toInstant(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) {
            long v = n.longValue();
            if (v < 1_000_000_000_000L) {
                return Instant.ofEpochSecond(v);
            }
            return Instant.ofEpochMilli(v);
        }
        if (raw instanceof String s) {
            if (s.isBlank()) return null;
            try {
                return Instant.parse(s);
            } catch (Exception ignored) {
                try {
                    return Instant.ofEpochMilli(Long.parseLong(s));
                } catch (Exception ignored2) {
                    return null;
                }
            }
        }
        return null;
    }

    private static String stringOrNull(Object raw) {
        if (raw == null) return null;
        String s = raw.toString();
        return s.isEmpty() ? null : s;
    }

    private static String stringOrDefault(Object raw, String def) {
        String s = stringOrNull(raw);
        return s == null ? def : s;
    }

    private static int intOrDefault(Object raw, int def) {
        if (raw instanceof Number n) return n.intValue();
        if (raw instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    private static double doubleOrDefault(Object raw, double def) {
        if (raw instanceof Number n) return n.doubleValue();
        if (raw instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }
}