package com.nxin.chatbot.common.client;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.jwt.JwtPayloadSnapshot;
import com.nxin.chatbot.common.jwt.JwtUnsignedPayloadParser;
import com.nxin.chatbot.digital.domain.function.RegisterOperationItemParam;
import com.nxin.chatbot.digital.domain.function.UniSphereFunctionRegisterParam;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 农信开放平台「架构权限树」接口客户端。
 * <p>
 * Cookie 通道：须门户登录态，由调用方传入完整 {@code Cookie} 请求头。
 * </p>
 * <p>
 * API Key 通道：{@link #(String, String, String, String, int)} 使用请求头
 * {@code X-API-Key}、query 参数 {@code userid}，不携带 Cookie；基址与密钥由 Apollo 配置项
 * {@code open.architecture.privileges.list.api-key.base-url}、{@code open.architecture.privileges.list.api-key} 注入，
 * 对应 {@link ConstantConfig} 中的静态字段。
 * </p>
 * <p>
 * <strong>外发 HTTP</strong>：统一使用项目内 {@link HttpClientService}，禁止在此类中改用 RestTemplate/WebClient/OkHttp 等。
 * </p>
 * <p>
 * JWT：{@link #parseJwtBasicInfo(String)} / {@link #(JwtPayloadSnapshot, String)} 仅解码 payload（不验签），
 * 鉴权请用 {@link com.nxin.chatbot.common.jwt.JwtExternalTokenVerifier}。
 * </p>
 *
 * @see ConstantConfig#OPEN_ARCHITECTURE_PRIVILEGES_LIST
 * @see ConstantConfig#OPEN_ARCHITECTURE_PDPI_PATH
 * @see ConstantConfig#GATEWAY_URL
 */
@Slf4j
@Component
public class ArchitecturePrivilegesClient {


    @Value("${pdp.config:{}}")
    private String pdpConfigStr;

    private static final String PATH_FUNCTION_REGISTER = "/api/function-register";

    /**
     * 开放平台该接口成功时 {@code code} 为 HTTP 风格 200（与 {@link com.nxin.common.constants.Constants#SUCCESS} 的 0 不同）。
     */
    private static final int OPEN_ARCHITECTURE_PDPI_SUCCESS_CODE = 200;

    /**
     * 获取架构 PDPI 访问令牌（GET，须门户 Cookie）。
     * <p>等价于开放平台路径 {@code /api/nxin.architecture.pdpi/1.0}，query：
     * {@code e=0}&amp;{@code m=}&amp;{@code g=}&amp;{@code open_req_src=pdpi}。</p>
     *
     * @param cookieHeader 完整 {@code Cookie} 请求头，须非空
     * @param menuId       query {@code m}
     * @param groupId      query {@code g}
     * @return 解析成功且 {@code code==200} 时返回；参数缺失、配置缺失或接口非成功时 null
     */
    public ArchitecturePdpiToken fetchPdpiAccessToken(String cookieHeader, String menuId, Long groupId, Long enterpriseId) {
        if (StringUtils.isBlank(cookieHeader)) {
            log.warn("[architecture-pdpi] 缺少 Cookie，跳过请求");
            return null;
        }
        if (StringUtils.isBlank(menuId)) {
            log.warn("[architecture-pdpi] 缺少 query m，跳过请求");
            return null;
        }
        if (null == groupId) {
            log.warn("[architecture-pdpi] 缺少 query g，跳过请求");
            return null;
        }
        if (StringUtils.isBlank(ConstantConfig.GATEWAY_URL)) {
            log.warn("[architecture-pdpi] 未配置 gateway.domain");
            return null;
        }
        String base = ConstantConfig.GATEWAY_URL + ConstantConfig.OPEN_ARCHITECTURE_PDPI_PATH;
        if (null == enterpriseId) {
            enterpriseId = 0L;
        }
        String url = base + "?e=" + enterpriseId + "&m=" + urlEncode(menuId) + "&g=" + groupId + "&open_req_src="
            + urlEncode(Constants.PROJECT_NAME);
        Map<String, String> headers = new HashMap<>(2);
        headers.put("Cookie", cookieHeader);
        String response = HttpClientService.doGet(url, headers,
            ConstantsSystem.HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS);
        if (StringUtils.isBlank(response)) {
            log.warn("[architecture-pdpi] 响应为空, url={}", url);
            return null;
        }
        JSONObject root = JSONObject.parseObject(response);
        if (root == null) {
            log.warn("[architecture-pdpi] 响应非 JSON");
            return null;
        }
        int code = root.getIntValue(Constants.CODE, Integer.MIN_VALUE);
        if (code != OPEN_ARCHITECTURE_PDPI_SUCCESS_CODE) {
            log.warn("[architecture-pdpi] 接口返回非成功 code={}, msg={}, url={}", code, root.getString("msg"), url);
            return null;
        }
        JSONObject data = root.getJSONObject(Constants.DATA);
        if (data == null || data.isEmpty()) {
            log.warn("[architecture-pdpi] data 为空, url={}", url);
            return null;
        }
        String token = data.getString("token");
        if (StringUtils.isBlank(token)) {
            log.warn("[architecture-pdpi] token 字段为空");
            return null;
        }
        return new ArchitecturePdpiToken(data.getString("token_type"), data.getLongValue("expires_in"), token);
    }

    /**
     * 仅从 JWT 解码 payload 得到声明键值（<strong>不验签</strong>）。
     * <p>用于读取 {@code user_id}、{@code group_id}、{@code mentu_id}、{@code exp} 等；若需可信身份请使用
     * {@link com.nxin.chatbot.common.jwt.JwtExternalTokenVerifier}。</p>
     *
     * @param jwtOrBearer 紧凑 JWT，或 {@code Bearer eyJ...} 形式
     * @return 解码成功返回快照；否则 null
     */
    public JwtPayloadSnapshot parseJwtBasicInfo(String jwtOrBearer) {
        return JwtUnsignedPayloadParser.parseBasicInfo(jwtOrBearer);
    }

    /**
     *
     * 这个接口先废弃 统一先使用listFirstLevelChildrenByNodeIdWithApiKey 方便维护
     * 拉取权限树后，自指定<strong>层</strong>起（含更深层）按广度优先查找 id 等于 {@code nodeId} 的首个节点，再按其返回规则取列表。
     * <p>
     * 层号 {@code level} 为从 1 开始的整数：第 1 层为 {@code data} 顶层节点；第 2 层为第 1 层各节点的 {@code children}；依此类推。
     * 匹配从第 {@code level} 层开始向子树延伸，不再要求节点必须恰好落在该层。
     * </p>
     * <p>
     * {@code nodeType} 为空或空白时：返回命中节点的<strong>直接</strong>子节点列表；非空时：在命中节点子树中返回所有
     * {@code node_type}（或兼容字段 {@code nodeType}）等于该值的节点集合。
     * </p>
     *
     * @param cookieHeader 完整 {@code Cookie} 请求头，须非空
     * @param groupId      集团 ID（query：group_id）
     * @param domain       域 ID（query：domain）
     * @param nodeId       目标节点 id（与 JSON 中 id 字段一致）
     * @param level        从 1 起的层号，自该层起向下匹配 {@code nodeId}
     * @param nodeType     可选，非空时按节点类型过滤子树并返回扁平列表；见上文
     * @return 子节点或按类型过滤的节点列表；未找到节点、参数非法或接口非成功时返回空列表（不返回 null）
     * @implNote 通过 {@link HttpClientService#doGet(String, Map, long)} 发起 GET。
     */
    @Deprecated
    public List<JSONObject> listFirstLevelChildrenByNodeId(String cookieHeader, String groupId, String domain, String nodeId, int level,
        String nodeType, String categoryId) {
        if (StringUtils.isAnyBlank(cookieHeader, groupId, domain, nodeId)) {
            log.warn("[architecture-privileges] 参数不完整，跳过请求");
            return Collections.emptyList();
        }
        if (level < 1) {
            log.warn("[architecture-privileges] level 须为从 1 开始的正整数，当前={}", level);
            return Collections.emptyList();
        }
        try {
            String base = ConstantConfig.GATEWAY_URL + ConstantConfig.OPEN_ARCHITECTURE_PRIVILEGES_LIST;
            if (StringUtils.isBlank(base)) {
                log.warn("[architecture-privileges] 未配置 open.architecture.privileges.list");
                return Collections.emptyList();
            }
            String url = base + "?group_id=" + urlEncode(groupId) + "&domain=" + urlEncode(domain);
            if (StringUtils.isNotBlank(categoryId)) {
                url += "&category_id=" + urlEncode(categoryId);
            }
            Map<String, String> headers = new HashMap<>(2);
            headers.put("Cookie", cookieHeader);
            String response = HttpClientService.doGet(url, headers,
            ConstantsSystem.HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS);
            return parseFirstLevelChildrenFromPrivilegesListResponse(response, url, nodeId, level,
                nodeType, "[architecture-privileges]");
        } catch (RuntimeException e) {
            log.warn("[architecture-privileges] 开放平台权限树调用异常，降级返回空列表, groupId={}, domain={}, nodeId={}",
                groupId, domain, nodeId, e);
            return Collections.emptyList();
        }
    }

    /**
     * 与 {@link #listFirstLevelChildrenByNodeId(String, String, String, String, int, String)} 语义一致，走 API Key 网关：
     * 请求头 {@code X-API-Key}（Apollo：{@code open.architecture.privileges.list.api-key}）、不携带 Cookie；
     * URL 基址为 {@code open.architecture.privileges.list.api-key.base-url}；query 在 {@code group_id}、
     * {@code domain_id}、{@code user_id} 之外追加 {@code category_id}（与 {@code nodeId} 相同，上游裁切子树减流量）。
     *
     * @param userId  用户 id（query：{@code userid}）
     * @param groupId 集团 ID（query：{@code group_id}）
     * @param domain  域 ID（query：{@code domain}）
     * @param nodeId   目标节点 id
     * @param level    从 1 起的层号
     * @param nodeType 可选节点类型过滤，语义同 {@link #listFirstLevelChildrenByNodeId(String, String, String, String, int, String)}
     * @return 一级子节点或按类型过滤的列表；未找到或失败时返回空列表
     */
    public List<JSONObject> listFirstLevelChildrenByNodeIdWithApiKey(Long userId, String groupId, String domain,
        String nodeId, int level, String nodeType) {
        JSONObject pdpConfig = JSONObject.parseObject(pdpConfigStr);
        if (StringUtils.isAnyBlank(groupId, domain, nodeId)) {
            log.warn("[architecture-privileges-api-key] 参数不完整，跳过请求");
            return Collections.emptyList();
        }
        if (null == userId) {
            log.warn("[architecture-privileges-api-key] userId 不能为空");
            return Collections.emptyList();
        }
        if (level < 1) {
            log.warn("[architecture-privileges-api-key] level 须为从 1 开始的正整数，当前={}", level);
            return Collections.emptyList();
        }
        String apiKey = pdpConfig.getString("X-API-Key");
        if (apiKey == null) {
            log.warn("[architecture-privileges-api-key] 未配置 X-API-Key");
            return Collections.emptyList();
        }
        String baseUrl = pdpConfig.getString("host") + "/api/internal/user-privileges/list";
        try {
            String url = baseUrl + "?group_id=" + urlEncode(groupId) + "&domain_id=" + urlEncode(domain)
                + "&user_id=" + userId + "&category_id=" + urlEncode(nodeId);
            Map<String, String> headers = new HashMap<>(1);
            headers.put("X-API-Key", apiKey);
            String response = HttpClientService.doGet(url, headers,
            ConstantsSystem.HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS);
            return parseFirstLevelChildrenFromPrivilegesListResponse(response, url, nodeId, level,
                nodeType, "[architecture-privileges-api-key]");
        } catch (RuntimeException e) {
            log.warn("[architecture-privileges-api-key] 开放平台权限树调用异常，降级返回空列表, groupId={}, domain={}, nodeId={}",
                groupId, domain, nodeId, e);
            return Collections.emptyList();
        }
    }

    /**
     * 拉取企业功能树（API Key 通道），直接返回下游 {@code data} 树。
     *
     * @param groupId          query {@code group_id}
     * @param businessDomainId query {@code business_domain_id}
     * @param enterpriseId     query {@code enterprise_id}
     * @param categoryId       query {@code category_id}，可为空
     * @param search           query {@code search}，可为空
     * @return 下游 {@code data} 树；参数不完整、配置缺失、接口失败或异常时返回空列表
     */
    public List<JSONObject> listEnterpriseFunctionsTreeWithApiKey(String groupId, String businessDomainId,
        String enterpriseId, String categoryId, String search) {
        JSONObject pdpConfig;
        try {
            pdpConfig = JSONObject.parseObject(pdpConfigStr);
        } catch (RuntimeException e) {
            log.warn("[enterprise-functions-tree-api-key] pdp.config 解析失败", e);
            return Collections.emptyList();
        }
        if (pdpConfig == null) {
            log.warn("[enterprise-functions-tree-api-key] 未配置 pdp.config");
            return Collections.emptyList();
        }
        if (StringUtils.isAnyBlank(groupId, businessDomainId, enterpriseId)) {
            log.warn("[enterprise-functions-tree-api-key] 参数不完整，跳过请求");
            return Collections.emptyList();
        }
        String apiKey = pdpConfig.getString("X-API-Key");
        if (StringUtils.isBlank(apiKey)) {
            log.warn("[enterprise-functions-tree-api-key] 未配置 X-API-Key");
            return Collections.emptyList();
        }
        String host = StringUtils.trimToEmpty(pdpConfig.getString("host"));
        if (StringUtils.isBlank(host)) {
            log.warn("[enterprise-functions-tree-api-key] 未配置 host");
            return Collections.emptyList();
        }

        String url = host + "/api/internal/enterprise-functions/tree"
            + "?group_id=" + urlEncode(groupId)
            + "&business_domain_id=" + urlEncode(businessDomainId)
            + "&enterprise_id=" + urlEncode(enterpriseId);
        if (StringUtils.isNotBlank(categoryId)) {
            url += "&category_id=" + urlEncode(categoryId);
        }
        if (StringUtils.isNotBlank(search)) {
            url += "&search=" + urlEncode(search);
        }
        try {
            Map<String, String> headers = new HashMap<>(1);
            headers.put("X-API-Key", apiKey);
            String response = HttpClientService.doGet(url, headers,
                ConstantsSystem.HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS);
            return parsePrivilegesTreeDataResponse(response, url, "[enterprise-functions-tree-api-key]");
        } catch (RuntimeException e) {
            log.warn("[enterprise-functions-tree-api-key] 企业功能树调用异常，降级返回空列表, groupId={}, businessDomainId={}, enterpriseId={}",
                groupId, businessDomainId, enterpriseId, e);
            return Collections.emptyList();
        }
    }

    private List<JSONObject> parseFirstLevelChildrenFromPrivilegesListResponse(String response, String url, String nodeId, int level, String nodeType, String logTag) {
        List<JSONObject> roots = parsePrivilegesTreeDataResponse(response, url, logTag);
        if (roots.isEmpty()) {
            return Collections.emptyList();
        }
        JSONArray data = new JSONArray();
        data.addAll(roots);
        JSONObject hit = findNodeByIdAtLevelOrBelow(data, nodeId, level);
        if (hit == null) {
            log.info("{} 自第 {} 层起未找到节点 id={}", logTag, level, nodeId);
            return Collections.emptyList();
        }
        String typeFilter = StringUtils.trimToNull(nodeType);
        // 如果传了nodeType会根据nodeType过滤并且平铺开
        if (typeFilter != null) {
            return collectDescendantsWithNodeType(hit, typeFilter);
        }
        JSONArray children = hit.getJSONArray("children");
        if (children == null || children.isEmpty()) {
            return Collections.emptyList();
        }
        List<JSONObject> list = new ArrayList<>(children.size());
        for (int i = 0; i < children.size(); i++) {
            JSONObject c = children.getJSONObject(i);
            if (c != null) {
                list.add(c);
            }
        }
        return list;
    }

    private List<JSONObject> parsePrivilegesTreeDataResponse(String response, String url, String logTag) {
        if (StringUtils.isBlank(response)) {
            log.warn("{} 响应为空, url={}", logTag, url);
            return Collections.emptyList();
        }
        JSONObject root = JSONObject.parseObject(response);
        if (root == null) {
            log.warn("{} 响应非 JSON", logTag);
            return Collections.emptyList();
        }
        boolean success = root.getBooleanValue("success", false);
        if (!success) {
            log.warn("{} 接口返回非成功 success={}, msg={}, url={}", logTag, success, root.getString("msg"), url);
            return Collections.emptyList();
        }
        JSONArray data = root.getJSONArray(Constants.DATA);
        if (data == null || data.isEmpty()) {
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
    }

    private static String urlEncode(String raw) {
        return java.net.URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }

    /**
     * 自第 {@code levelOneBased} 层起（含更深层）广度优先查找 id 等于 {@code targetId} 的<strong>首个</strong>节点；
     * {@code roots} 为 {@code data} 顶层数组。深度从 1 计（顶层为 1）。
     */
    private static JSONObject findNodeByIdAtLevelOrBelow(JSONArray roots, String targetId, int levelOneBased) {
        if (roots == null || roots.isEmpty() || StringUtils.isBlank(targetId) || levelOneBased < 1) {
            return null;
        }
        Deque<JSONObject> queue = new ArrayDeque<>();
        Deque<Integer> depths = new ArrayDeque<>();
        for (int i = 0; i < roots.size(); i++) {
            JSONObject n = roots.getJSONObject(i);
            if (n != null) {
                queue.addLast(n);
                depths.addLast(1);
            }
        }
        while (!queue.isEmpty()) {
            JSONObject node = queue.removeFirst();
            int depth = depths.removeFirst();
            if (depth >= levelOneBased && targetId.equals(idString(node))) {
                return node;
            }
            JSONArray ch = node.getJSONArray("children");
            if (ch == null || ch.isEmpty()) {
                continue;
            }
            int nextDepth = depth + 1;
            for (int i = 0; i < ch.size(); i++) {
                JSONObject c = ch.getJSONObject(i);
                if (c != null) {
                    queue.addLast(c);
                    depths.addLast(nextDepth);
                }
            }
        }
        return null;
    }

    /**
     * 在 {@code subtreeRoot} 的子树中（不含根自身），深度优先收集 {@code node_type} / {@code nodeType} 等于 {@code expectedType} 的节点。
     */
    private static List<JSONObject> collectDescendantsWithNodeType(JSONObject subtreeRoot, String expectedType) {
        List<JSONObject> out = new ArrayList<>();
        if (subtreeRoot == null || StringUtils.isBlank(expectedType)) {
            return out;
        }
        JSONArray children = subtreeRoot.getJSONArray("children");
        if (children == null || children.isEmpty()) {
            return out;
        }
        for (int i = 0; i < children.size(); i++) {
            JSONObject c = children.getJSONObject(i);
            if (c == null) {
                continue;
            }
            String nt = StringUtils.trimToNull(nodeTypeString(c));
            if (expectedType.equals(nt)) {
                out.add(c);
            }
            out.addAll(collectDescendantsWithNodeType(c, expectedType));
        }
        return out;
    }

    private static String idString(JSONObject node) {
        Object id = node.get("id");
        return id == null ? null : String.valueOf(id);
    }

    private static String nodeTypeString(JSONObject node) {
        if (node == null) {
            return null;
        }
        String nt = node.getString("node_type");
        if (StringUtils.isNotBlank(nt)) {
            return nt;
        }
        return node.getString("nodeType");
    }

    /**
     * 新增功能注册（可携带门户架构 PDPI 的 {@code Authorization}，便于下游按用户态鉴权）。
     *
     * @param param                请求体
     * @param authorizationHeader  非空时写入 {@code Authorization}（一般为 {@code Bearer ...}）；为 null 或空白则与 {@link #(UniSphereFunctionRegisterParam)} 行为一致
     * @return 下游原始响应体；未配置、参数非法、HTTP 非成功或异常时为 null
     */
    public String registerFunction(UniSphereFunctionRegisterParam param, String authorizationHeader) {
        if (param == null || StringUtils.isBlank(param.getName())) {
            log.warn("[architecture-privileges] registerFunction 缺少功能名称");
            return null;
        }
        if (!validateOperationItems(param.getOperationItems())) {
            log.warn("[architecture-privileges] operationItems 校验失败：每项须含 name、positional、positionalValue");
            return null;
        }
        //暂时不要功能的功能分类
        param.setFunctionCategoryRels("");
        String url = ConstantConfig.UNISPHERE_BASE_URL.trim() + PATH_FUNCTION_REGISTER;
        Map<String, String> headers = new HashMap<>(1);
        headers.put("Authorization", authorizationHeader);
        String body = JSON.toJSONString(param);
        return doRegisterFunctionPost(url, headers, body);
    }

    private String doRegisterFunctionPost(String url, Map<String, String> headers, String body) {
        try {
            return HttpClientService.doPostJson(url, headers, body,
                ConstantsSystem.HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS);
        } catch (RuntimeException e) {
            log.warn("[unisphere] registerFunction 调用异常: {}", e.getMessage());
            return null;
        }
    }

    private static boolean validateOperationItems(List<RegisterOperationItemParam> items) {
        if (items == null || items.isEmpty()) {
            return true;
        }
        for (RegisterOperationItemParam item : items) {
            if (item == null || StringUtils.isBlank(item.getName())) {
                return false;
            }
            if (item.getPositional() == null || item.getPositionalValue() == null) {
                return false;
            }
        }
        return true;
    }
}
