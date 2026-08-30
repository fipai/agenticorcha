package com.nxin.chatbot.common.client;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.constants.RedisExpireConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.digital.enums.SkillsContentTypeEnum;
import com.nxin.chatbot.digital.enums.SkillsMethodType;
import com.nxin.common.utils.HttpClientService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 农信 RS / 养猪大脑 ED 侧「ApiSet」开放接口客户端（批量查询）。
 * <p>
 * 接口须携带 Bearer JWT（RS256），见 doc/apiset-fetch-batch-api.md 第 2 节。
 * </p>
 * <p>
 * <strong>外发 HTTP</strong>：统一使用 {@link HttpClientService}，勿在此类中改用 RestTemplate/WebClient 等。
 * </p>
 *
 * @see ConstantConfig#APISET_BASE_URL
 * @see #toSkillDetailMetaFormat(java.util.List)
 */
@Slf4j
@Component
public class ApiSetClient {

    private static final String PATH_BATCH = "/apiset/batch";

    private static final String PATH_MOCK_CHECK = "/apiset/mock/check";

    /** 技能 meta {@code url} 经网关代理时的 path 段，见 {@link #resolveSkillMetaUrl(JSONObject)}。 */
    private static final String PATH_PROXY_PREFIX = "/proxy/";

    /**
     * ApiSet 入参转技能 meta 时，命中该集合的字段名强制 {@code required=true}（与 {@code key} 精确匹配）。
     * Apollo：{@code apiset.in-parameter.required-field-names}，支持 JSON 数组或英文逗号分隔。
     * 运行时读 Apollo，支持配置热更新。
     */
    private static final String APOLLO_IN_PARAMETER_REQUIRED_FIELD_NAMES = "apiset.in-parameter.required-field-names";

    @Resource
    private RedisCache redisCache;

    /**
     * 开放平台该接口业务成功时 {@code status} 为 1（与 {@link com.nxin.common.constants.Constants#SUCCESS} 的 0 不同）。
     */
    private static final int APISET_SUCCESS_STATUS = 1;

    /**
     * 开放平台文档：{@code data[].type}，{@code 2} 表示文件夹节点，无独立调用元数据时可跳过。
     */
    private static final int APISET_NODE_TYPE_FOLDER = 2;

    /** 与 ApiSet {@code _id} 一致，供数据集 meta 缓存命中后按 id 组 Map（见 {@link #loadDatasetInnerJsonByIdsWithPerItemCache}）。 */
    private static final String SKILL_META_JSON_KEY_EXTERNAL_ID = "external_id";

    /**
     * {@link ConstantConfig#APISET_BASE_URL} 去首尾空白并去掉尾部 {@code /}；未配置时返回空串。
     */
    private static String normalizeApiSetBaseUrlTrimmed() {
        String base = StringUtils.trimToEmpty(ConstantConfig.APISET_BASE_URL);
        while (StringUtils.isNotBlank(base) && base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    /**
     * 技能 meta 中的调用地址：已配置 apiset base 且 ApiSet 有 {@code _id} 时为 {@code base + "/proxy/" + _id}；
     * 否则使用开放平台返回的 {@code url}（可能为空）。
     */
    private static String resolveSkillMetaUrl(JSONObject apiset) {
        if (apiset == null) {
            return "";
        }
        String base = normalizeApiSetBaseUrlTrimmed();
        String id = StringUtils.trimToEmpty(apiset.getString("_id"));
        if (StringUtils.isNotBlank(base) && StringUtils.isNotBlank(id)) {
            return base + PATH_PROXY_PREFIX + id;
        }
        String raw = apiset.getString("url");
        return raw == null ? "" : raw;
    }

    private static JSONObject buildSkillMetaJsonObject(JSONObject apiset) {
        JSONObject json = new JSONObject();
        json.put("type", 1);
        json.put(SKILL_META_JSON_KEY_EXTERNAL_ID, StringUtils.trimToEmpty(apiset.getString("_id")));
        String name = StringUtils.trimToEmpty(apiset.getString("name"));
        json.put("name", name);
        String code = apiset.getString("code");
        json.put("caption", code == null ? "" : code);
        String remarks = apiset.getString("remarks");
        String description = remarks == null ? "" : remarks;
        json.put("description", description);
        String summary = description;
        if (StringUtils.isBlank(summary)) {
            summary = name;
        }
        if (summary.length() > 20) {
            summary = summary.substring(0, 20) + "...";
        }
        json.put("summary", summary);
        json.put("is_async", normalizeAsync(apiset.get("is_async")));
        JSONObject parameters = new JSONObject();
        JSONArray inParameters = buildInParametersFromApiSet(apiset);
        enrichInParametersWithRequired(inParameters);
        parameters.put("in_parameters", inParameters);
        parameters.put("out_parameters", buildOutParametersFromFields(apiset.getJSONArray("fields")));
        json.put("parameters", parameters);
        json.put("first_classify", new JSONArray());
        json.put("second_classify", new JSONArray());
        json.put("analyze_output_example", "");
        JSONArray tags = apiset.getJSONArray("tag");
        if (tags == null || tags.isEmpty()) {
            json.put("tags", new JSONArray());
        } else {
            json.put("tags", tags);
        }
        json.put("dify_token", "");
        json.put("url", resolveSkillMetaUrl(apiset));
        json.put("method", mapApiSetMethodToSkillMethodName(apiset.getIntValue("method", 2)));
        Integer bodyClassify = apiset.getInteger("body_classify");
        json.put("content_type", mapBodyClassifyToContentTypeName(bodyClassify));
        return json;
    }

    private static Object normalizeAsync(Object raw) {
        if (raw == null) {
            return 0;
        }
        if (raw instanceof Boolean) {
            return Boolean.TRUE.equals(raw) ? 1 : 0;
        }
        if (raw instanceof Number) {
            return ((Number) raw).intValue() != 0 ? 1 : 0;
        }
        if (raw instanceof String s) {
            String t = s.trim();
            if ("1".equals(t) || "true".equalsIgnoreCase(t)) {
                return 1;
            }
            return 0;
        }
        return 0;
    }

    private static JSONArray buildInParametersFromApiSet(JSONObject apiset) {
        Set<String> requiredFieldNames = resolveInParameterRequiredFieldNames();
        JSONArray merged = new JSONArray();
        // 对齐 OpenAPI in / ApiSet：params→query、headers→header、form_data→formData、json_desc→body
        appendKvAsInParameters(merged, apiset.getJSONArray("params"), "query", requiredFieldNames);
        appendKvAsInParameters(merged, apiset.getJSONArray("headers"), "header", requiredFieldNames);
        appendKvAsInParameters(merged, apiset.getJSONArray("form_data"), "formData", requiredFieldNames);
        appendJsonDescAsInParameters(merged, apiset.getJSONArray("json_desc"), requiredFieldNames);
        return merged;
    }

    private static void appendKvAsInParameters(JSONArray target, JSONArray kvArray, String location,
        Set<String> requiredFieldNames) {
        if (kvArray == null || kvArray.isEmpty()) {
            return;
        }
        for (int i = 0; i < kvArray.size(); i++) {
            JSONObject kv = kvArray.getJSONObject(i);
            if (kv == null) {
                continue;
            }
            String key = StringUtils.trimToEmpty(kv.getString("key"));
            if (StringUtils.isBlank(key)) {
                continue;
            }
            JSONObject p = new JSONObject();
            p.put("name", key);
            String desc = kv.getString("desc");
            p.put("display_name", StringUtils.isNotBlank(desc) ? desc.trim() : key);
            p.put("location", location);
            p.put("type", "string");
            String value = kv.getString("value");
            boolean hasDefault = StringUtils.isNotBlank(value);
            boolean required = !hasDefault || requiredFieldNames.contains(key);
            p.put("required", required);
            if (hasDefault) {
                p.put("default", value);
            }
            target.add(p);
        }
    }

    private static void appendJsonDescAsInParameters(JSONArray target, JSONArray jsonDesc,
        Set<String> requiredFieldNames) {
        if (jsonDesc == null || jsonDesc.isEmpty()) {
            return;
        }
        for (int i = 0; i < jsonDesc.size(); i++) {
            JSONObject row = jsonDesc.getJSONObject(i);
            if (row == null) {
                continue;
            }
            String keyPath = StringUtils.trimToEmpty(row.getString("key"));
            if (StringUtils.isBlank(keyPath)) {
                continue;
            }
            JSONObject p = new JSONObject();
            p.put("name", keyPath);
            String desc = row.getString("desc");
            p.put("display_name", StringUtils.isNotBlank(desc) ? desc.trim() : keyPath);
            p.put("location", "body");
            p.put("type", "string");
            String value = row.getString("value");
            boolean hasDefault = StringUtils.isNotBlank(value);
            boolean required = !hasDefault || requiredFieldNames.contains(keyPath);
            p.put("required", required);
            if (hasDefault) {
                p.put("default", value);
            }
            target.add(p);
        }
    }

    private static JSONArray buildOutParametersFromFields(JSONArray fields) {
        if (fields == null || fields.isEmpty()) {
            return new JSONArray();
        }
        JSONArray out = new JSONArray();
        for (int i = 0; i < fields.size(); i++) {
            JSONObject f = fields.getJSONObject(i);
            if (f == null) {
                continue;
            }
            String fieldName = f.getString("name");
            if (StringUtils.isBlank(fieldName)) {
                continue;
            }
            JSONObject o = new JSONObject();
            o.put("name", fieldName);
            String text = f.getString("text");
            o.put("display_name", StringUtils.isNotBlank(text) ? text : fieldName);
            o.put("type", mapApiSetFieldTypeToMetaType(f.getString("type")));
            String desc = f.getString("desc");
            o.put("description", desc == null ? "" : desc);
            out.add(o);
        }
        return out;
    }

    private static String mapApiSetFieldTypeToMetaType(String apiSetType) {
        if (StringUtils.isBlank(apiSetType)) {
            return "string";
        }
        return switch (apiSetType.trim()) {
            case "1" -> "string";
            case "2" -> "number";
            case "3" -> "date";
            default -> "string";
        };
    }

    /**
     * 开放平台：{@code method} 1=GET，2=POST（见 apiset 文档）；部分环境存在 3=PUT（见 apiset-说明）。与库表技能 method 存值
     * （{@link SkillsMethodType}）对齐后再转名称。
     */
    private static String mapApiSetMethodToSkillMethodName(int apiSetMethod) {
        return switch (apiSetMethod) {
            case 1 -> {
                String n = SkillsMethodType.getMethodName(2);
                yield StringUtils.isNotBlank(n) ? n : "GET";
            }
            case 2 -> {
                String n = SkillsMethodType.getMethodName(1);
                yield StringUtils.isNotBlank(n) ? n : "POST";
            }
            case 3 -> "PUT";
            default -> {
                String n = SkillsMethodType.getMethodName(1);
                yield StringUtils.isNotBlank(n) ? n : "POST";
            }
        };
    }


    private static String mapBodyClassifyToContentTypeName(Integer bodyClassify) {
        if (bodyClassify == null) {
            return SkillsContentTypeEnum.getContentTypeName(0);
        }
        return switch (bodyClassify) {
            case 2 -> SkillsContentTypeEnum.getContentTypeName(2);
            case 3 -> SkillsContentTypeEnum.getContentTypeName(1);
            default -> SkillsContentTypeEnum.getContentTypeName(0);
        };
    }

    /**
     * 与 {@link com.nxin.chatbot.digital.service.impl.SkillDetailServiceImpl#getSkillDetailMetaByIdList} 中
     * {@code enrichInParametersWithRequired} 行为一致：数组元素补全 {@code required}，缺省为 true。
     */
    private static void enrichInParametersWithRequired(JSONArray inParameters) {
        if (inParameters == null || inParameters.isEmpty()) {
            return;
        }
        for (int i = 0; i < inParameters.size(); i++) {
            Object el = inParameters.get(i);
            if (el instanceof JSONObject jo) {
                applyInParameterRequiredDefault(jo);
            }
        }
    }

    private static void applyInParameterRequiredDefault(JSONObject obj) {
        if (obj == null) {
            return;
        }
        if (!obj.containsKey("required") || obj.get("required") == null) {
            obj.put("required", true);
            return;
        }
        Object v = obj.get("required");
        if (v instanceof Boolean) {
            return;
        }
        if (v instanceof Number) {
            obj.put("required", ((Number) v).intValue() != 0);
            return;
        }
        if (v instanceof String s) {
            String t = s.trim();
            if ("0".equals(t) || "false".equalsIgnoreCase(t)) {
                obj.put("required", false);
            } else {
                obj.put("required", true);
            }
        }
    }

    /**
     * 批量获取接口集详情（POST {@code /apiset/batch}，JSON body 字段 {@code ids} 为英文逗号分隔的 ObjectId 字符串）。
     *
     * @param authorizationHeader 写入 {@code Authorization}，一般为 {@code Bearer eyJ...}；与
     *                            {@link ArchitecturePrivilegesClient#registerFunction(com.nxin.chatbot.digital.domain.function.UniSphereFunctionRegisterParam, String)} 传入方式一致
     * @param ids                 ApiSet 的 {@code _id} 列表，至少一项非空
     * @return {@code status == 1} 且 {@code data} 为数组时，逐项解析为 {@link JSONObject}（保留开放平台原始字段，含
     * {@code url}）；参数缺失、配置缺失、业务失败或非 JSON 时返回空列表（不返回 null）
     * @implNote 通过 {@link HttpClientService#doPostJson(String, Map, String, long)} 发起 POST JSON。
     */
    public List<JSONObject> fetchBatch(String authorizationHeader, List<String> ids) {
        if (StringUtils.isBlank(authorizationHeader)) {
            log.warn("[apiset-batch] 缺少 Authorization，跳过请求");
            return Collections.emptyList();
        }
        if (ids == null || ids.isEmpty()) {
            log.warn("[apiset-batch] ids 为空，跳过请求");
            return Collections.emptyList();
        }
        String idsParam = ids.stream()
            .filter(StringUtils::isNotBlank)
            .map(String::trim)
            .collect(Collectors.joining(","));
        if (StringUtils.isBlank(idsParam)) {
            log.warn("[apiset-batch] ids 无有效项，跳过请求");
            return Collections.emptyList();
        }
        String base = normalizeApiSetBaseUrlTrimmed();
        if (StringUtils.isBlank(base)) {
            log.warn("[apiset-batch] 未配置 apiset.base-url");
            return Collections.emptyList();
        }
        String url = base + PATH_BATCH;
        JSONObject requestBody = new JSONObject();
        requestBody.put("ids", idsParam);
        String bodyJson = requestBody.toJSONString();
        Map<String, String> headers = new HashMap<>(2);
        headers.put("Authorization", authorizationHeader.trim());
        try {
            String response = HttpClientService.doPostJson(url, headers, bodyJson,
                ConstantsSystem.HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS);
            if (StringUtils.isBlank(response)) {
                log.warn("[apiset-batch] 响应为空, url={}", url);
                return Collections.emptyList();
            }
            JSONObject root = JSONObject.parseObject(response);
            if (root == null) {
                log.warn("[apiset-batch] 响应非 JSON");
                return Collections.emptyList();
            }
            int status = root.getIntValue("status", Integer.MIN_VALUE);
            if (status != APISET_SUCCESS_STATUS) {
                log.warn("[apiset-batch] 接口返回非成功 status={}, message={}, url={}", status, root.getString("message"),
                    url);
                return Collections.emptyList();
            }
            Object dataNode = root.get("data");
            if (!(dataNode instanceof JSONArray)) {
                log.warn("[apiset-batch] data 非数组, url={}", url);
                return Collections.emptyList();
            }
            JSONArray data = (JSONArray) dataNode;
            if (data.isEmpty()) {
                return Collections.emptyList();
            }
            List<JSONObject> list = new ArrayList<>(data.size());
            for (int i = 0; i < data.size(); i++) {
                JSONObject item = data.getJSONObject(i);
                if (item != null) {
                    list.add(item);
                }
            }
            return list;
        } catch (RuntimeException e) {
            log.warn("[apiset-batch] 调用异常, url={}", url, e);
            return Collections.emptyList();
        }
    }

    /**
     * 批量检查数据集是否配置了 mock 数据（POST {@code /apiset/mock/check}，JSON body 字段 {@code ids} 为英文逗号分隔的 ObjectId 字符串）。
     *
     * @param authorizationHeader 写入 {@code Authorization}，一般为 {@code Bearer eyJ...}
     * @param ids                 数据集 ApiSet {@code _id} 列表，至少一项非空
     * @return 成功时 {@link Optional#of} 含 mock 数据集 id 列表（允许为空列表）；失败或跳过时 {@link Optional#empty}，调用方勿当作「均无 mock」
     * @implNote 通过 {@link HttpClientService#doPostJson(String, Map, String, long)} 发起 POST JSON。
     */
    public Optional<List<String>> checkMockData(String authorizationHeader, List<String> ids) {
        if (StringUtils.isBlank(authorizationHeader)) {
            log.warn("[apiset-mock-check] 缺少 Authorization，跳过请求");
            return Optional.empty();
        }
        if (ids == null || ids.isEmpty()) {
            log.warn("[apiset-mock-check] ids 为空，跳过请求");
            return Optional.empty();
        }
        String idsParam = ids.stream()
            .filter(StringUtils::isNotBlank)
            .map(String::trim)
            .collect(Collectors.joining(","));
        if (StringUtils.isBlank(idsParam)) {
            log.warn("[apiset-mock-check] ids 无有效项，跳过请求");
            return Optional.empty();
        }
        String base = normalizeApiSetBaseUrlTrimmed();
        if (StringUtils.isBlank(base)) {
            log.warn("[apiset-mock-check] 未配置 apiset.base-url");
            return Optional.empty();
        }
        String url = base + PATH_MOCK_CHECK;
        JSONObject requestBody = new JSONObject();
        requestBody.put("ids", idsParam);
        String bodyJson = requestBody.toJSONString();
        Map<String, String> headers = new HashMap<>(2);
        headers.put("Authorization", authorizationHeader.trim());
        try {
            String response = HttpClientService.doPostJson(url, headers, bodyJson,
                ConstantsSystem.HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS);
            if (StringUtils.isBlank(response)) {
                log.warn("[apiset-mock-check] 响应为空, url={}", url);
                return Optional.empty();
            }
            JSONObject root = JSONObject.parseObject(response);
            if (root == null) {
                log.warn("[apiset-mock-check] 响应非 JSON");
                return Optional.empty();
            }
            int status = root.getIntValue("status", Integer.MIN_VALUE);
            if (status != APISET_SUCCESS_STATUS) {
                log.warn("[apiset-mock-check] 接口返回非成功 status={}, message={}, url={}", status,
                    root.getString("message"), url);
                return Optional.empty();
            }
            Object dataNode = root.get("data");
            if (!(dataNode instanceof JSONArray)) {
                log.warn("[apiset-mock-check] data 非数组, url={}", url);
                return Optional.empty();
            }
            JSONArray data = (JSONArray) dataNode;
            if (data.isEmpty()) {
                return Optional.of(new ArrayList<>());
            }
            List<String> list = new ArrayList<>(data.size());
            for (int i = 0; i < data.size(); i++) {
                String id = StringUtils.trimToEmpty(data.getString(i));
                if (StringUtils.isNotBlank(id)) {
                    list.add(id);
                }
            }
            return Optional.of(list);
        } catch (RuntimeException e) {
            log.warn("[apiset-mock-check] 调用异常, url={}", url, e);
            return Optional.empty();
        }
    }

    /**
     * 与 {@link #getDatasetMetaListForSkillMetabase} 同源转换，但以数据集 {@code _id} 为 key 便于批量场景按 id 回填。
     * <p>按「单数据集 id」读/写 Redis（key 不含 token），未命中的一次 {@link #fetchBatch}；与列表接口共用缓存条目。</p>
     *
     * @param datasetIdList 数据集 ObjectId 列表
     * @param token         Bearer 后的 JWT
     * @return key 为 trim 后的 {@code _id}，value 为渠道用的 inner json；请求失败或空时为不可变空 Map
     */
    public Map<String, JSONObject> getDatasetMetaInnerJsonMapByIds(List<String> datasetIdList, String token) {
        if (CollectionUtils.isEmpty(datasetIdList)) {
            log.warn("[apiset-batch] datasetIdList 为空，跳过请求");
            return Collections.emptyMap();
        }
        if (StringUtils.isEmpty(token)) {
            log.warn("[apiset-batch] 缺少 token，跳过请求");
            return Collections.emptyMap();
        }
        List<String> orderedIds = normalizeDatasetIdsOrdered(datasetIdList);
        if (orderedIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, JSONObject> byId = loadDatasetInnerJsonByIdsWithPerItemCache(token, orderedIds);
        LinkedHashMap<String, JSONObject> map = new LinkedHashMap<>(byId.size());
        for (String id : orderedIds) {
            JSONObject j = byId.get(id);
            if (j != null) {
                map.put(id, j);
            }
        }
        return map;
    }

    /**
     * 批量根据数据集 ID 获取元信息并转为技能详情 metabase 形态。
     * <p>每条数据集单独缓存（Redis key 仅含数据集 id，与 token 无关）；读取时对去重后的 id 列表一次
     * {@link RedisCache#multiGetCacheObject}，未命中再批量 HTTP，命中率高。</p>
     *
     * @param datasetIdList 数据集 ObjectId 列表（trim、去空后按首次出现顺序；重复 id 只保留一条）
     * @param token         Bearer 后的 JWT
     * @return 与入参顺序一致的 JSONArray；某 id 拉取失败则该位不出现
     */
    public JSONArray getDatasetMetaListForSkillMetabase(List<String> datasetIdList, String token) {
        if (CollectionUtils.isEmpty(datasetIdList)) {
            log.warn("[apiset-batch] datasetIdList 为空，跳过请求");
            return new JSONArray();
        }
        if (StringUtils.isEmpty(token)) {
            log.warn("[apiset-batch] 缺少 token，跳过请求");
            return new JSONArray();
        }
        List<String> orderedIds = normalizeDatasetIdsOrdered(datasetIdList);
        if (orderedIds.isEmpty()) {
            return new JSONArray();
        }
        Map<String, JSONObject> byId = loadDatasetInnerJsonByIdsWithPerItemCache(token, orderedIds);
        JSONArray result = new JSONArray(orderedIds.size());
        for (String id : orderedIds) {
            JSONObject j = byId.get(id);
            if (j != null) {
                result.add(j);
            }
        }
        return result;
    }

    /** trim、去空串，按首次出现顺序去重。 */
    private static List<String> normalizeDatasetIdsOrdered(List<String> datasetIdList) {
        List<String> out = new ArrayList<>(datasetIdList.size());
        Set<String> seen = new HashSet<>();
        for (String id : datasetIdList) {
            if (StringUtils.isBlank(id)) {
                continue;
            }
            String t = id.trim();
            if (seen.add(t)) {
                out.add(t);
            }
        }
        return out;
    }

    /** 首次出现顺序去重，用于 Map 结果与 MGET key 列表对齐。 */
    private static List<String> distinctIdsPreserveOrder(List<String> orderedIds) {
        List<String> unique = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String id : orderedIds) {
            if (seen.add(id)) {
                unique.add(id);
            }
        }
        return unique;
    }

    private static String buildPerDatasetMetaCacheKey(String datasetId) {
        return RedisConstants.APISET_DATASET_META_SKILL_METABASE_ITEM + datasetId;
    }

    /**
     * 删除数据集 metabase 片段缓存（绑定变更等）；key 不含 token，按 external_id（datasetId）精确删除。
     *
     * @param datasetIds ApiSet 数据集 {@code _id}，允许 null；空串跳过
     */
    public void deleteDatasetMetabaseItemCacheForIds(Iterable<String> datasetIds) {
        if (datasetIds == null) {
            return;
        }
        for (String raw : datasetIds) {
            if (StringUtils.isBlank(raw)) {
                continue;
            }
            String id = raw.trim();
            redisCache.deleteObject(buildPerDatasetMetaCacheKey(id));
        }
    }

    /**
     * 按数据集 id 粒度的缓存（与 token 无关）：对去重 id 一次 MGET，未命中 id 合并一次 {@link #fetchBatch}，再逐条 set 缓存。
     *
     * @return key 为数据集 id（与 ApiSet {@code _id} 一致），value 为 inner json；未拉取到的 id 不在 map 中
     */
    private Map<String, JSONObject> loadDatasetInnerJsonByIdsWithPerItemCache(String token, List<String> orderedNonBlankIds) {
        Map<String, JSONObject> resultMap = new HashMap<>();
        List<String> uniqueIds = distinctIdsPreserveOrder(orderedNonBlankIds);
        List<String> cacheKeys = new ArrayList<>(uniqueIds.size());
        for (String id : uniqueIds) {
            cacheKeys.add(buildPerDatasetMetaCacheKey(id));
        }
        List<String> missIds = new ArrayList<>();
        List<JSONObject> mgetVals = redisCache.multiGetCacheObject(cacheKeys);
        if (CollectionUtils.isEmpty(mgetVals)) {
            missIds.addAll(uniqueIds);
        } else {
            Map<String, JSONObject> cacheResultMap = mgetVals.stream()
                .filter(Objects::nonNull)
                .filter(json -> StringUtils.isNotBlank(json.getString(SKILL_META_JSON_KEY_EXTERNAL_ID)))
                .collect(Collectors.toMap(
                    json -> json.getString(SKILL_META_JSON_KEY_EXTERNAL_ID).trim(),
                    json -> json,
                    (a, b) -> b));
            for (String orderedNonBlankId : orderedNonBlankIds) {
                JSONObject v = cacheResultMap.get(orderedNonBlankId);
                if (v != null) {
                    resultMap.put(orderedNonBlankId, v);
                } else {
                    missIds.add(orderedNonBlankId);
                }
            }
            missIds = distinctIdsPreserveOrder(missIds);
        }
        if (missIds.isEmpty()) {
            return resultMap;
        }
        List<JSONObject> raw = fetchBatch("Bearer " + token, missIds);
        if (CollectionUtils.isEmpty(raw)) {
            return resultMap;
        }
        for (JSONObject item : raw) {
            if (item == null) {
                continue;
            }
            if (item.getIntValue("type", 0) == APISET_NODE_TYPE_FOLDER) {
                continue;
            }
            String metaBaseId = StringUtils.trimToEmpty(item.getString("_id"));
            if (StringUtils.isBlank(metaBaseId)) {
                continue;
            }
            JSONObject inner = buildSkillMetaJsonObject(item);
            resultMap.put(metaBaseId, inner);
            redisCache.setCacheObject(
                    buildPerDatasetMetaCacheKey(metaBaseId),
                    inner,
                    RedisExpireConstants.APISET_DATASET_META_SKILL_METABASE_ITEM_CACHE_TTL_MINUTES,
                    TimeUnit.MINUTES);
        }
        return resultMap;
    }

    private static Set<String> resolveInParameterRequiredFieldNames() {
        String raw = ConfigService.getAppConfig().getProperty(APOLLO_IN_PARAMETER_REQUIRED_FIELD_NAMES, "");
        Set<String> names = parseCommaSeparatedFieldNames(raw);
        if (log.isDebugEnabled()) {
            log.debug("[apiset] {}={}, parsed={}", APOLLO_IN_PARAMETER_REQUIRED_FIELD_NAMES, raw, names);
        }
        return names;
    }

    private static Set<String> parseCommaSeparatedFieldNames(String raw) {
        if (StringUtils.isBlank(raw)) {
            return Collections.emptySet();
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            try {
                JSONArray array = JSONArray.parseArray(trimmed);
                if (array != null && !array.isEmpty()) {
                    Set<String> set = new HashSet<>();
                    for (int i = 0; i < array.size(); i++) {
                        String name = StringUtils.trimToNull(array.getString(i));
                        if (name != null) {
                            set.add(name);
                        }
                    }
                    return Collections.unmodifiableSet(set);
                }
            } catch (RuntimeException e) {
                log.warn("[apiset] 解析 {} 为 JSON 数组失败，回退逗号分隔: {}",
                    APOLLO_IN_PARAMETER_REQUIRED_FIELD_NAMES, e.getMessage());
            }
        }
        Set<String> set = new HashSet<>();
        for (String part : trimmed.split(",")) {
            String name = StringUtils.trimToNull(part);
            if (name != null) {
                set.add(name);
            }
        }
        return Collections.unmodifiableSet(set);
    }
}
