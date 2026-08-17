# FIPAI Gateway 测试用例

## 测试方法

### 方式一：Gradio UI（推荐）
```bash
cd /Users/wangsheng/fipai-gateway
pip install gradio
python -m gateway.test_ui
# 访问 http://localhost:7860
```

### 方式二：curl 命令行
```bash
# 1. 先确认 Gateway 在跑
curl http://127.0.0.1:8000/api/v1/health/

# 2. 路由解释
curl "http://127.0.0.1:8000/api/v1/route/explain/?message=帮我搜索AI新闻"

# 3. 自动路由聊天
curl -X POST http://127.0.0.1:8000/api/v1/chat/ \
  -H "Content-Type: application/json" \
  -d '{"message": "什么是量子计算？"}'

# 4. 强制通道一
curl -X POST http://127.0.0.1:8000/api/v1/channels/direct_llm/ \
  -H "Content-Type: application/json" \
  -d '{"message": "你好"}'

# 5. 强制通道二
curl -X POST http://127.0.0.1:8000/api/v1/channels/single_agent/ \
  -H "Content-Type: application/json" \
  -d '{"message": "帮我计算 100+200"}'

# 6. 强制通道三
curl -X POST http://127.0.0.1:8000/api/v1/channels/multi_agent/ \
  -H "Content-Type: application/json" \
  -d '{"message": "帮我分析AI发展趋势", "tenant_id": "1", "user_id": "123"}'
```

---

## 测试用例表

### 通道一（direct_llm）- 简单问答

| 用例 | 消息 | 预期通道 | 验证点 |
|------|------|---------|--------|
| 基础问答 | `你好` | direct_llm | 短消息，无工具意图 |
| 纯知识 | `什么是光合作用？` | direct_llm | 短消息，无工具意图 |
| 纯知识2 | `量子计算是什么？` | direct_llm | 短消息，无工具意图 |
| 强制指定 | `你好` + channel_hint=direct_llm | direct_llm | 强制指定必走 channel1 |
| 超短 | `hi` | direct_llm | 极短消息，走默认 |

**预期不会走的场景（会走 channel2/3）：**
- `帮我搜索...` → single_agent（包含"搜索"关键词）
- `分析一下...` → multi_agent（包含"分析"关键词）
- 长消息（>50字）且含工具意图 → single_agent

---

### 通道二（single_agent）- 技能 + 工作流

| 用例 | 消息 | 预期通道 | 验证点 |
|------|------|---------|--------|
| 搜索技能 | `帮我搜索最新的AI新闻` | single_agent | 含"搜索"关键词 |
| 搜索技能2 | `请搜索Python教程` | single_agent | 含"搜索"关键词 |
| 搜索技能3 | `查询今天的天气` | single_agent | 含"查询"关键词 |
| 计算技能 | `计算 123 * 456` | single_agent | 含"计算"关键词 |
| 天气技能 | `北京今天天气怎么样？` | single_agent | 匹配 weather 技能 |
| 工作流 | `帮我搜索并总结最新AI新闻` | single_agent | 含"搜索并"工作流关键词 |
| 工作流2 | `搜索并计算我的投资回报` | single_agent | 含"搜索并"工作流关键词 |
| 强制指定 | `你好` + channel_hint=single_agent | single_agent | 强制走 channel2 |

**验证点：**
- 单技能调用：检查 metadata.intents 是否正确识别技能名
- 组合技能：检查 metadata.combined=true
- 低置信度：检查 content 是否包含"确认"询问

---

### 通道三（multi_agent）- 多智能体

| 用例 | 消息 | 预期通道 | 验证点 |
|------|------|---------|--------|
| 分析任务 | `帮我分析一下今年的AI发展趋势` | multi_agent | 长消息+含"分析" |
| 规划任务 | `我需要规划一个产品上线任务` | multi_agent | 长消息+含"规划" |
| 拆解任务 | `帮我拆解这个项目的技术难点` | multi_agent | 含"拆解"关键词 |
| 讨论任务 | `讨论一下远程办公的优缺点` | multi_agent | 含"讨论"关键词 |
| 多步骤 | `我需要做市场调研，然后写报告` | multi_agent | 长消息+含"然后" |
| 强制指定 | `你好` + channel_hint=multi_agent | multi_agent | 强制走 channel3 |

**验证点：**
- 检查 metadata.fipai_response.success
- 检查 metadata.loops（agent 循环次数）
- 检查 metadata.steps（执行步骤）

---

### 路由边界测试

| 用例 | 消息 | 预期通道 | 原因 |
|------|------|---------|------|
| 短+分析 | `分析` | multi_agent | 关键词"分析"优先级高 |
| 中+搜索 | `帮我搜索` | single_agent | 中等长度+"搜索" |
| 超短 | `hi` | direct_llm | 默认通道 |
| 长+搜索+分析 | `搜索并分析量子计算最新进展` | multi_agent | 长消息+多关键词 |
| 工作流边界 | `搜索` | direct_llm | "搜索"在排除关键词里 |

---

### 路由决策流程测试

**测试 `/route/explain/` 端点：**

```bash
# 测试1：短消息应该走 channel1
curl "http://127.0.0.1:8000/api/v1/route/explain/?message=你好"

# 测试2：带"搜索"走 channel2
curl "http://127.0.0.1:8000/api/v1/route/explain/?message=帮我搜索新闻"

# 测试3：长消息+分析走 channel3
curl "http://127.0.0.1:8000/api/v1/route/explain/?message=帮我分析一下AI发展趋势"

# 测试4：强制指定 channel3
curl "http://127.0.0.1:8000/api/v1/route/explain/?message=你好&channel_hint=multi_agent"
```

预期返回格式：
```json
{
  "decision": "single_agent",
  "matched_rules": [
    {"name": "skill_intent", "channel": "single_agent", "priority": 30}
  ],
  "message_length": 8,
  "force_channel": null
}
```

---

### 健康检查

```bash
# 检查 Gateway 健康
curl http://127.0.0.1:8000/api/v1/health/

# 预期返回
{
  "status": "ok",
  "service": "fipai-gateway",
  "channels": {
    "direct_llm": true,
    "single_agent": true,
    "multi_agent": true
  }
}
```

---

### 列出资源

```bash
# 列出所有通道
curl http://127.0.0.1:8000/api/v1/channels/

# 列出所有技能
curl http://127.0.0.1:8000/api/v1/skills/

# 列出所有工作流
curl http://127.0.0.1:8000/api/v1/workflows/
```

---

## 预期通道映射表

根据 `router_rules.py` 的规则：

| 规则名 | 通道 | 条件 |
|--------|------|------|
| simple_question | direct_llm | ≤50字，排除工具/工作流关键词 |
| skill_intent | single_agent | 含"搜索"/"查询"/"计算"/"查找"... |
| workflow_intent | single_agent | 含"搜索并"/"查询并"... |
| complex_analysis | multi_agent | ≥20字，含"分析"/"规划"/"拆解"... |
| multi_step | multi_agent | 含"多个"/"协作"/"一起"... |

**优先级**：multi_agent(50) > single_agent(35) > single_agent(30) > direct_llm(10)

---

## 故障排查

### Gateway 无法启动
```bash
cd /Users/wangsheng/fipai-gateway
source venv/bin/activate
python -m gateway.main
```

### 返回 3001 或网络错误
- 检查 Gateway 是否运行在 port 8000
- 检查 RuntimeEngine 是否运行（single/multi agent 需要）

### channel3 失败
- 检查 RuntimeEngine 是否运行：`curl http://127.0.0.1:8011/runtime/health`
- 检查 Gateway 的 RuntimeEngine 配置是否指向正确 `RUNTIME_BASE_URL`

### channel1/2 报 LLM 错误
- 检查 `gateway/settings.py` 里的 `openai_api_key` 是否配置
- 检查网络能否访问 OpenAI API
