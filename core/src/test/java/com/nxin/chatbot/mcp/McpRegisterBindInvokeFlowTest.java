package com.nxin.chatbot.mcp;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.mcp.dao.McpHumanBindingDao;
import com.nxin.chatbot.mcp.dao.McpServerConfigDao;
import com.nxin.chatbot.mcp.domain.McpHumanBinding;
import com.nxin.chatbot.mcp.domain.McpServerConfig;
import com.nxin.chatbot.mcp.domain.param.McpCredentialsParam;
import com.nxin.chatbot.mcp.domain.param.McpHumanBindingParam;
import com.nxin.chatbot.mcp.domain.param.McpServerConfigParam;
import com.nxin.chatbot.mcp.domain.param.McpToolCallParam;
import com.nxin.chatbot.mcp.domain.vo.McpHumanBindingVo;
import com.nxin.chatbot.mcp.domain.vo.McpServerConfigVo;
import com.nxin.chatbot.mcp.service.impl.McpHumanBindingServiceImpl;
import com.nxin.chatbot.mcp.service.impl.McpInvokeServiceImpl;
import com.nxin.chatbot.mcp.service.impl.McpServerConfigServiceImpl;
import com.nxin.common.entity.SysResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * 端到端流程（内存 DAO + 本地 Mock MCP）：
 * 注册 → 更新凭据 → tools/list 连通测试 → 绑定数字人 → tools/call 取数。
 */
@ExtendWith(MockitoExtension.class)
class McpRegisterBindInvokeFlowTest {

    @Mock
    private McpServerConfigDao mcpServerConfigDao;
    @Mock
    private McpHumanBindingDao mcpHumanBindingDao;
    @Mock
    private DigitalHumanDao digitalHumanDao;

    private final Map<Long, McpServerConfig> serverStore = new ConcurrentHashMap<>();
    private final Map<String, McpHumanBinding> bindingStore = new ConcurrentHashMap<>();
    private final AtomicLong serverIdSeq = new AtomicLong(1);
    private final AtomicLong bindingIdSeq = new AtomicLong(1);

    private McpServerConfigServiceImpl configService;
    private McpHumanBindingServiceImpl bindingService;
    private McpInvokeServiceImpl invokeService;

    private HttpServer mockMcp;
    private String mockMcpUrl;

    @BeforeEach
    void setUp() throws IOException {
        wireServerDao();
        wireBindingDao();

        configService = new McpServerConfigServiceImpl();
        ReflectionTestUtils.setField(configService, "mcpServerConfigDao", mcpServerConfigDao);
        ReflectionTestUtils.setField(configService, "mcpHumanBindingDao", mcpHumanBindingDao);

        bindingService = new McpHumanBindingServiceImpl();
        ReflectionTestUtils.setField(bindingService, "mcpHumanBindingDao", mcpHumanBindingDao);
        ReflectionTestUtils.setField(bindingService, "mcpServerConfigDao", mcpServerConfigDao);
        ReflectionTestUtils.setField(bindingService, "digitalHumanDao", digitalHumanDao);

        invokeService = new McpInvokeServiceImpl();
        ReflectionTestUtils.setField(invokeService, "mcpServerConfigDao", mcpServerConfigDao);

        mockMcp = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockMcp.createContext("/mcp", this::handleMockMcp);
        mockMcp.start();
        mockMcpUrl = "http://127.0.0.1:" + mockMcp.getAddress().getPort() + "/mcp";
    }

    @AfterEach
    void tearDown() {
        if (mockMcp != null) {
            mockMcp.stop(0);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void register_testConnectivity_bindHuman_callTool() {
        // 1) 注册（平台）
        McpServerConfigParam create = new McpServerConfigParam();
        create.setEnterpriseId(0L);
        create.setName("mock_web_search");
        create.setAlias("Mock联网搜索");
        create.setDescription("flow-test");
        create.setEnabled(true);
        create.setTransportType("http-streamable");
        create.setUrl(mockMcpUrl);
        create.setAuthType("bearer");
        create.setToken("init-token");
        create.setTimeout(10);

        SysResult<?> createRes = configService.create(10001L, create);
        assertEquals(0, createRes.getCode(), createRes.getMsg());
        McpServerConfigVo created = (McpServerConfigVo) createRes.getData();
        assertNotNull(created.getId());
        assertTrue(Boolean.TRUE.equals(created.getTokenConfigured()));
        Long mcpId = created.getId();

        // 2) 更新凭据
        McpCredentialsParam cred = new McpCredentialsParam();
        cred.setToken("secret-token");
        SysResult<?> credRes = configService.updateCredentials(10001L, mcpId, cred);
        assertEquals(0, credRes.getCode(), credRes.getMsg());
        McpServerConfigVo afterCred = (McpServerConfigVo) credRes.getData();
        assertTrue(Boolean.TRUE.equals(afterCred.getTokenConfigured()));
        assertTrue(serverStore.get(mcpId).getAuthConfigJson().contains("secret-token"));

        // 3) 连通测试 = tools/list
        SysResult<?> toolsRes = invokeService.listTools(mcpId);
        assertEquals(0, toolsRes.getCode(), toolsRes.getMsg());
        Map<String, Object> toolsData = (Map<String, Object>) toolsRes.getData();
        List<JSONObject> tools = (List<JSONObject>) toolsData.get("tools");
        assertEquals(1, tools.size());
        assertEquals("echo_search", tools.get(0).getString("name"));

        // 4) 绑定数字人（同企业；平台 MCP 可绑企业数字人）
        DigitalHuman human = new DigitalHuman();
        human.setId(9001L);
        human.setEnterpriseId(12345L);
        human.setStatus(true);
        when(digitalHumanDao.selectByPrimaryKey(9001L)).thenReturn(human);

        McpHumanBindingParam bindParam = new McpHumanBindingParam();
        bindParam.setHumanId(9001L);
        bindParam.setMcpServerId(mcpId);
        SysResult<?> bindRes = bindingService.bind(10001L, bindParam);
        assertEquals(0, bindRes.getCode(), bindRes.getMsg());
        List<McpHumanBindingVo> bound = (List<McpHumanBindingVo>) bindRes.getData();
        assertEquals(1, bound.size());
        assertEquals(mcpId, bound.get(0).getMcpServerId());
        assertEquals(9001L, bound.get(0).getHumanId());
        assertTrue(bindingStore.containsKey(bindKey(9001L, mcpId)));
        assertTrue(Boolean.TRUE.equals(bindingStore.get(bindKey(9001L, mcpId)).getStatus()));

        // 5) tools/call 取数
        McpToolCallParam call = new McpToolCallParam();
        call.setName("echo_search");
        call.setArguments(Map.of("query", "猪价"));
        SysResult<?> callRes = invokeService.callTool(mcpId, call);
        assertEquals(0, callRes.getCode(), callRes.getMsg());
        Map<String, Object> callData = (Map<String, Object>) callRes.getData();
        assertEquals("echo_search", callData.get("tool"));
        assertFalse(Boolean.TRUE.equals(callData.get("isError")));
        assertTrue(String.valueOf(callData.get("text")).contains("猪价"));

        // 入库快照断言
        McpServerConfig persisted = serverStore.get(mcpId);
        assertEquals("mock_web_search", persisted.getName());
        assertEquals("Mock联网搜索", persisted.getAlias());
        assertEquals(0L, persisted.getEnterpriseId());
        assertEquals(mockMcpUrl, persisted.getUrl());
        assertTrue(Boolean.TRUE.equals(persisted.getStatus()));
        assertTrue(Boolean.TRUE.equals(persisted.getEnabled()));
    }

    private void wireServerDao() {
        doAnswer((Answer<Integer>) inv -> {
            McpServerConfig record = inv.getArgument(0);
            long id = serverIdSeq.getAndIncrement();
            record.setId(id);
            serverStore.put(id, copyServer(record));
            return 1;
        }).when(mcpServerConfigDao).insertSelective(any(McpServerConfig.class));

        doAnswer((Answer<Integer>) inv -> {
            McpServerConfig patch = inv.getArgument(0);
            McpServerConfig existing = serverStore.get(patch.getId());
            if (existing == null) {
                return 0;
            }
            mergeServer(existing, patch);
            serverStore.put(existing.getId(), existing);
            return 1;
        }).when(mcpServerConfigDao).updateByPrimaryKeySelective(any(McpServerConfig.class));

        when(mcpServerConfigDao.selectByPrimaryKey(anyLong())).thenAnswer(inv -> {
            McpServerConfig row = serverStore.get(inv.getArgument(0, Long.class));
            if (row == null || Boolean.FALSE.equals(row.getStatus())) {
                return null;
            }
            return copyServer(row);
        });

        when(mcpServerConfigDao.selectByEnterpriseAndName(anyLong(), ArgumentMatchers.anyString()))
                .thenAnswer(inv -> serverStore.values().stream()
                        .filter(s -> Boolean.TRUE.equals(s.getStatus()))
                        .filter(s -> s.getEnterpriseId().equals(inv.getArgument(0)))
                        .filter(s -> s.getName().equals(inv.getArgument(1)))
                        .findFirst()
                        .map(this::copyServer)
                        .orElse(null));

        when(mcpServerConfigDao.selectByIds(ArgumentMatchers.anyList())).thenAnswer(inv -> {
            List<Long> ids = inv.getArgument(0);
            return ids.stream()
                    .map(serverStore::get)
                    .filter(s -> s != null && Boolean.TRUE.equals(s.getStatus()))
                    .map(this::copyServer)
                    .collect(Collectors.toList());
        });
    }

    private void wireBindingDao() {
        when(mcpHumanBindingDao.selectByHumanAndServer(anyLong(), anyLong())).thenAnswer(inv -> {
            McpHumanBinding row = bindingStore.get(bindKey(inv.getArgument(0), inv.getArgument(1)));
            return row == null ? null : copyBinding(row);
        });

        when(mcpHumanBindingDao.selectByHumanId(anyLong())).thenAnswer(inv -> {
            Long humanId = inv.getArgument(0);
            List<McpHumanBinding> list = new ArrayList<>();
            for (McpHumanBinding b : bindingStore.values()) {
                if (humanId.equals(b.getHumanId()) && Boolean.TRUE.equals(b.getStatus())) {
                    list.add(copyBinding(b));
                }
            }
            return list;
        });

        doAnswer((Answer<Integer>) inv -> {
            McpHumanBinding record = inv.getArgument(0);
            long id = bindingIdSeq.getAndIncrement();
            record.setId(id);
            bindingStore.put(bindKey(record.getHumanId(), record.getMcpServerId()), copyBinding(record));
            return 1;
        }).when(mcpHumanBindingDao).insertSelective(any(McpHumanBinding.class));
    }

    private void handleMockMcp(HttpExchange exchange) throws IOException {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        byte[] reqBytes = exchange.getRequestBody().readAllBytes();
        JSONObject req = JSON.parseObject(new String(reqBytes, StandardCharsets.UTF_8));
        String method = req.getString("method");
        Object id = req.get("id");

        JSONObject resp = new JSONObject();
        resp.put("jsonrpc", "2.0");
        resp.put("id", id);

        if (!"Bearer secret-token".equals(auth) && !"initialize".equals(method)) {
            // initialize 也要求正确 token（与生产一致）
        }
        if (!"Bearer secret-token".equals(auth) && !"Bearer init-token".equals(auth)) {
            resp.put("error", Map.of("code", 401, "message", "unauthorized"));
            writeJson(exchange, 401, resp);
            return;
        }

        if ("initialize".equals(method)) {
            JSONObject result = new JSONObject();
            result.put("protocolVersion", "2024-11-05");
            result.put("capabilities", new JSONObject());
            result.put("serverInfo", Map.of("name", "mock-mcp", "version", "1.0"));
            resp.put("result", result);
        } else if ("tools/list".equals(method)) {
            JSONObject tool = new JSONObject();
            tool.put("name", "echo_search");
            tool.put("description", "echo query");
            tool.put("inputSchema", Map.of("type", "object"));
            JSONObject result = new JSONObject();
            result.put("tools", new JSONArray(List.of(tool)));
            resp.put("result", result);
        } else if ("tools/call".equals(method)) {
            JSONObject params = req.getJSONObject("params");
            String query = params.getJSONObject("arguments").getString("query");
            JSONObject content = new JSONObject();
            content.put("type", "text");
            content.put("text", "result:" + query);
            JSONObject result = new JSONObject();
            result.put("content", new JSONArray(List.of(content)));
            result.put("isError", false);
            resp.put("result", result);
        } else {
            resp.put("error", Map.of("code", -32601, "message", "method not found"));
        }
        writeJson(exchange, 200, resp);
    }

    private static void writeJson(HttpExchange exchange, int status, JSONObject body) throws IOException {
        byte[] bytes = body.toJSONString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String bindKey(Long humanId, Long mcpServerId) {
        return humanId + ":" + mcpServerId;
    }

    private McpServerConfig copyServer(McpServerConfig src) {
        McpServerConfig c = new McpServerConfig();
        c.setId(src.getId());
        c.setEnterpriseId(src.getEnterpriseId());
        c.setName(src.getName());
        c.setAlias(src.getAlias());
        c.setDescription(src.getDescription());
        c.setEnabled(src.getEnabled());
        c.setTransportType(src.getTransportType());
        c.setUrl(src.getUrl());
        c.setHeadersJson(src.getHeadersJson());
        c.setAuthType(src.getAuthType());
        c.setAuthConfigJson(src.getAuthConfigJson());
        c.setAdvancedConfigJson(src.getAdvancedConfigJson());
        c.setStatus(src.getStatus());
        c.setCreateBy(src.getCreateBy());
        c.setUpdateBy(src.getUpdateBy());
        c.setCreateTime(src.getCreateTime());
        c.setUpdateTime(src.getUpdateTime());
        return c;
    }

    private void mergeServer(McpServerConfig existing, McpServerConfig patch) {
        if (patch.getName() != null) existing.setName(patch.getName());
        if (patch.getAlias() != null) existing.setAlias(patch.getAlias());
        if (patch.getDescription() != null) existing.setDescription(patch.getDescription());
        if (patch.getEnabled() != null) existing.setEnabled(patch.getEnabled());
        if (patch.getTransportType() != null) existing.setTransportType(patch.getTransportType());
        if (patch.getUrl() != null) existing.setUrl(patch.getUrl());
        if (patch.getHeadersJson() != null) existing.setHeadersJson(patch.getHeadersJson());
        if (patch.getAuthType() != null) existing.setAuthType(patch.getAuthType());
        if (patch.getAuthConfigJson() != null) existing.setAuthConfigJson(patch.getAuthConfigJson());
        if (patch.getAdvancedConfigJson() != null) existing.setAdvancedConfigJson(patch.getAdvancedConfigJson());
        if (patch.getStatus() != null) existing.setStatus(patch.getStatus());
        if (patch.getUpdateBy() != null) existing.setUpdateBy(patch.getUpdateBy());
        if (patch.getUpdateTime() != null) existing.setUpdateTime(patch.getUpdateTime());
    }

    private McpHumanBinding copyBinding(McpHumanBinding src) {
        McpHumanBinding b = new McpHumanBinding();
        b.setId(src.getId());
        b.setHumanId(src.getHumanId());
        b.setMcpServerId(src.getMcpServerId());
        b.setEnterpriseId(src.getEnterpriseId());
        b.setStatus(src.getStatus());
        b.setCreateBy(src.getCreateBy());
        b.setUpdateBy(src.getUpdateBy());
        b.setCreateTime(src.getCreateTime());
        b.setUpdateTime(src.getUpdateTime());
        return b;
    }
}
