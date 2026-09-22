# 聊天对话接口调用文档

> **路径 canonical**：相对路径以 [conversation/README.md](../README.md) §4 API 为准。下文 `sse.nxin.com` / `ai.nxin.com` 仅为环境示例域名。

## 接口信息

- **接口路径**: `https://sse.nxin.com/api/con/chat/v1/webhooks/rest/webhook`
- **请求方法**: `POST`
- **Content-Type**: `application/json`
- **返回类型**: `text/event-stream` (SSE流式响应)
- **接口描述**: 核心对话接口-chatBot通道，支持流式返回对话结果

## 请求参数

### 请求体 (WebhookVo)

#### 基础参数 (继承自Webhook)

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| sender | String | 否 | 发送者标识 |
| message | String | 否 | 对话信息（文本消息） |

#### 扩展参数 (WebhookVo特有)

| 参数名 | 类型 | 必填 | 默认值   | 说明 |
|--------|------|------|-------|------|
| ts | String | 否 | 当前时间戳 | 请求时间戳，格式：yyyyMMddHHmmssSSS |
| messages | Messages | 是* | -     | 对话消息对象（messages对象中title和payload不能同时为空） |
| code | String | 是 | -     | 业务code |
| type | Integer | 是 | -     | 业务类型：1-ZNT公众号id，3-数字人 |
| conversationId | String | 否 | -     | 对话id（会话标识） |
| boId | String | 是 | -     | 用户id |
| enterpriseId | String | 否 | -     | 企业id |
| groupId | String | 否 | -     | 集团id |
| farmName | String | 否 | -     | 场名 |
| factoryId | String | 否 | -     | 场ID |
| systems | Integer | 否 | -     | 场类型：1-猪场，2-鸡场，3-羊场，7-兔场，8-鸭场 |
| messageRound | String | 否 | -     | 会话轮次 |
| questionId | String | 否 | "-1"  | 问话id，默认"-1"时会自动生成 |
| locationInfo | String | 否 | ""    | 用户ip所在地址(地址省/市) |
| ipAddress | String | 否 | ""    | 用户ip地址（系统自动填充） |
| msgInput | String | 否 | -     | 扩展消息字段--原数据 |
| systemId | String | 否 | "1"   | 系统id：1-企联网/智农通，164-三智数字人， |


### Messages对象结构

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| title | String | 否* | 消息标题（title和payload不能同时为空） |
| payload | String | 否* | 消息内容（title和payload不能同时为空） |
| fileUrl | String | 否 | 文件URL |
| fileType | String | 否 | 文件类型 |

### 接口请求登录限制
### 1、https://ai.nxin.com/  使用账号登录
测试账号：

### 2、https://open.nxin.com/api/nxin.usercenter.user.get/1.0
{
	"code":0,
	"data":{
		"idStr":"1787161",
		"image":"mobile/yuantu/2020/9/28/1c/efdbdb08-9f63-4060-a58b-91a4c2c8b6f8.jpg",
		"country":7008,
		"unionId":"ff1bb4e8-85e9",
		"address":"",
		"gender":1,
		"city":4329,
		"nickName":"刘二2222",
		"authStatus":{
			"phone":1,
			"jr":0,
			"hr":0,
			"type":[
				
			],
			"email":0
		},
		"realName":"刘二",
		"integrity":1,
		"province":1463,
		"mobilePhone":"182****2222",
		"areaName":"湖南省益阳市市辖区",
		"loginName":"YYN18273702222",
		"grade":2,
		"id":"1787161",
		"nationalIdentifier":"22**************12",
		"email":""
	},
	"msg":""
}
其中 "idStr":"1787161" 为参数boId的值
### 3、请求携带cookie
    _cas_sid=cF2SMMW-8yxThal6JcXElc2m_LGV5KDDNt0f; _cas_uid=16169775528220574755;


## 请求示例

### 示例1：基础对话请求

```json
{
    "sender": "",
    "messages": {
        "title": "你好"
    },
    "boId": "1673225",
    "code": "dh02025022113310001",
    "type": "3",
    "conversationId": "C19f06799c2454a9f93464b9639f5eaeb",
    "systemId": "3",
    "msgInput": "{\"deepThinking\":1,\"fileUrl\":\"\"}"
}
```


## 响应说明

### 响应类型

接口返回 `SseEmitter` 对象，响应类型为 `text/event-stream`，采用Server-Sent Events (SSE) 流式传输。

### 响应事件类型

SSE响应包含以下事件类型：

| 事件类型 | 说明 |
|----------|------|
| start | 连接建立/回复开始 |
| caption | 标记类型回复 |
| generating | 流式回复内容（实时推送） |
| reply | 整体回复内容 |
| end | 回复结束/连接移除 |
| finish | 完成事件 |

### 响应数据格式

每个SSE事件为JSON格式，包含以下字段：

```json
{
  "event": "start",
  "time": 1729495776,
  "question_id": "d39ee993638276fafab069dc5022aaea988f41b1",
  "conversation_id": "6e4f7e73-2c68-48d9-90d5-95424757a5ae",
  "human_code": "as-sdi88zk4rf",
  "version": "",
  "type": "text",
  "content": "生成中",
  "position": 6,
  "createTime": 1729495671
}
```

#### 响应字段说明

| 字段名 | 类型 | 说明 |
|--------|------|------|
| event | String | 事件类型：start/caption/generating/reply/end/finish |
| time | Long | 消息产生时间戳（毫秒） |
| question_id | String | 问话id |
| conversation_id | String | 会话id |
| human_code | String | 数字人编码 |
| version | String | 版本号 |
| type | String | 内容类型：text/html/markdown/video/img |
| content | String | 消息内容 |
| position | Integer | 问题在会话中的时序位置 |
| createTime | Long | 问题产生时间（毫秒） |
| boId | String | 用户id |
| table_links | JSONArray | 相关链接 |
| domain | JSONArray | 数据域 |
| constraint | JSONArray | 约束条件 |
| searchResult | JSONArray | 搜索结果 |
| asyncTask | JSONArray | 异步任务参数 |
| asyncCount | Integer | 异步任务数量（用于async-start事件） |
| containsSensitiveWord | Boolean | 是否包含敏感词 |

### 响应示例

#### 1. 开始事件 (start)

```json
{
  "event": "start",
  "time": 1729495776,
  "question_id": "d39ee993638276fafab069dc5022aaea988f41b1",
  "conversation_id": "6e4f7e73-2c68-48d9-90d5-95424757a5ae"
}
```

#### 2. 生成中事件 (generating)

```json
{
  "event": "generating",
  "time": 1729495675,
  "question_id": "d39ee993638276fafab069dc5022aaea988f41b1",
  "conversation_id": "6e4f7e73-2c68-48d9-90d5-95424757a5ae",
  "human_code": "as-sdi88zk4rf",
  "type": "text",
  "content": "很高兴",
  "position": 6,
  "createTime": 1729495671
}
```

#### 3. 回复事件 (reply)

```json
{
  "event": "reply",
  "question_id": "d39ee993638276fafab069dc5022aaea988f41b1",
  "conversation_id": "6e4f7e73-2c68-48d9-90d5-95424757a5ae",
  "human_code": "as-sdi88zk4rf",
  "type": "text",
  "content": "完整的回复内容",
  "position": 6,
  "createTime": 1729495671
}
```

#### 4. 结束事件 (end)

```json
{
  "event": "end",
  "time": 1729495675,
  "question_id": "d39ee993638276fafab069dc5022aaea988f41b1",
  "conversation_id": "6e4f7e73-2c68-48d9-90d5-95424757a5ae"
}
```

## 调用示例

### JavaScript/TypeScript 调用示例

```javascript
// 方式1：使用fetch API接收SSE流（推荐，支持POST和自定义headers）
const requestBody = {
  sender: "",
  messages: {
    title: "你好"
  },
  boId: "1673225",
  code: "dh02025022113310001",
  type: "3",
  conversationId: "C19f06799c2454a9f93464b9639f5eaeb",
  systemId: "3",
  msgInput: JSON.stringify({deepThinking: 1, fileUrl: ""})
};

// 设置cookie（从浏览器cookie中获取或手动设置）
const cookies = '_cas_sid=cF2SMMW-8yxThal6JcXElc2m_LGV5KDDNt0f; _cas_uid=16169775528220574755';

fetch('https://sse.nxin.com/api/con/chat/v1/webhooks/rest/webhook', {
  method: 'POST',
  headers: {
    'Content-Type': 'application/json',
    'Cookie': cookies  // 方式1：通过Cookie头传递
  },
  credentials: 'include',  // 方式2：自动携带浏览器cookie（同域请求）
  body: JSON.stringify(requestBody)
})
.then(response => {
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  
  function readStream() {
    reader.read().then(({ done, value }) => {
      if (done) {
        console.log('流结束');
        return;
      }
      
      const chunk = decoder.decode(value);
      const lines = chunk.split('\n');
      
      lines.forEach(line => {
        if (line.startsWith('data: ')) {
          try {
            const data = JSON.parse(line.substring(6));
            console.log('收到消息:', data);
            
            switch(data.event) {
              case 'start':
                console.log('开始接收回复');
                break;
              case 'generating':
                console.log('生成中:', data.content);
                break;
              case 'reply':
                console.log('完整回复:', data.content);
                break;
              case 'end':
                console.log('回复结束');
                break;
            }
          } catch (e) {
            console.error('解析消息失败:', e);
          }
        }
      });
      
      readStream();
    });
  }
  
  readStream();
})
.catch(error => {
  console.error('请求错误:', error);
});

// 方式2：使用EventSource（仅支持GET，需要先通过POST建立连接）
// 注意：EventSource原生不支持POST请求，如需使用需要先通过其他方式建立SSE连接
```

### cURL 调用示例

```bash
# 方式1：通过Cookie头传递（推荐）
curl -X POST "https://sse.nxin.com/api/con/chat/v1/webhooks/rest/webhook" \
  -H "Content-Type: application/json" \
  -H "Cookie: _cas_sid=cF2SMMW-8yxThal6JcXElc2m_LGV5KDDNt0f; _cas_uid=16169775528220574755" \
  -d '{
    "sender": "",
    "messages": {
      "title": "你好"
    },
    "boId": "1673225",
    "code": "dh02025022113310001",
    "type": "3",
    "conversationId": "C19f06799c2454a9f93464b9639f5eaeb",
    "systemId": "3",
    "msgInput": "{\"deepThinking\":1,\"fileUrl\":\"\"}"
  }' \
  --no-buffer \
  -N

# 方式2：使用cookie文件
# 1. 先创建cookie文件（从浏览器导出或手动创建）
# 2. 使用 -b 参数指定cookie文件
curl -X POST "https://ai.nxin.com/api/con/chat/v1/webhooks/rest/webhook" \
  -H "Content-Type: application/json" \
  -b "cookies.txt" \
  -d '{
    "sender": "",
    "messages": {
      "title": "你好"
    },
    "boId": "1673225",
    "code": "dh02025022113310001",
    "type": "3",
    "conversationId": "C19f06799c2454a9f93464b9639f5eaeb",
    "systemId": "3",
    "msgInput": "{\"deepThinking\":1,\"fileUrl\":\"\"}"
  }' \
  --no-buffer \
  -N

# 方式3：先登录获取cookie，再使用cookie
# 先登录获取cookie并保存
curl -c cookies.txt -X POST "https://ai.nxin.com/login" \
  -d "username=your_username&password=your_password"

# 然后使用保存的cookie调用接口
curl -X POST "https://sse.nxin.com/api/con/chat/v1/webhooks/rest/webhook" \
  -H "Content-Type: application/json" \
  -b cookies.txt \
  -d '{...}' \
  --no-buffer \
  -N
```

### Python 调用示例

```python
import requests
import json

# 请求参数
request_data = {
    "sender": "",
    "messages": {
        "title": "商品信息*********************"
    },
    "boId": "1673225",
    "code": "dh02026022514150001",
    "type": "3",
    "conversationId": "",
    "systemId": "100",
    "msgInput": json.dumps({"deepThinking": 0, "fileUrl": ""})
}

# 方式1：通过Cookie头传递（推荐）
cookies = {
    '_cas_sid': 'cF2SMMW-8yxThal6JcXElc2m_LGV5KDDNt0f',
    '_cas_uid': '16169775528220574755'
}

headers = {
    'Content-Type': 'application/json'
}

url = 'https://sse.nxin.com/api/con/chat/v1/webhooks/rest/webhook'

# 使用stream=True接收SSE流
response = requests.post(
    url,
    headers=headers,
    cookies=cookies,  # 方式1：通过cookies参数传递
    json=request_data,
    stream=True  # 重要：启用流式接收
)

# 处理SSE流式响应
if response.status_code == 200:
    for line in response.iter_lines():
        if line:
            decoded_line = line.decode('utf-8')
            if decoded_line.startswith('data: '):
                try:
                    data = json.loads(decoded_line[6:])  # 去掉'data: '前缀
                    print(f"收到消息: {data}")
                    
                    event_type = data.get('event')
                    if event_type == 'start':
                        print('开始接收回复')
                    elif event_type == 'generating':
                        print(f'生成中: {data.get("content", "")}')
                    elif event_type == 'reply':
                        print(f'完整回复: {data.get("content", "")}')
                    elif event_type == 'end':
                        print('回复结束')
                        break
                except json.JSONDecodeError as e:
                    print(f'解析JSON失败: {e}, 原始数据: {decoded_line}')
else:
    print(f'请求失败，状态码: {response.status_code}')
    print(f'响应内容: {response.text}')

# 方式2：使用Session自动管理Cookie（推荐用于多次请求）
session = requests.Session()

# 先登录获取Cookie（如果需要）
login_response = session.post(
    'https://ai.nxin.com/login',
    data={
        'username': 'your_username',
        'password': 'your_password'
    }
)

# 然后使用session调用接口，Cookie会自动携带
response = session.post(
    url,
    headers=headers,
    json=request_data,
    stream=True
)

# 方式3：手动设置Cookie头
headers_with_cookie = {
    'Content-Type': 'application/json',
    'Cookie': '_cas_sid=cF2SMMW-8yxThal6JcXElc2m_LGV5KDDNt0f; _cas_uid=16169775528220574755'
}

response = requests.post(
    url,
    headers=headers_with_cookie,
    json=request_data,
    stream=True
)
```

### Java 调用示例

```java
// 使用Spring WebClient
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;

// 方式1：通过Cookie头传递
WebhookVo webhookVo = new WebhookVo();
webhookVo.setSender("");
Messages messages = new Messages();
messages.setTitle("你好");
webhookVo.setMessages(messages);
webhookVo.setBoId("1673225");
webhookVo.setCode("dh02025022113310001");
webhookVo.setType(3);
webhookVo.setConversationId("C19f06799c2454a9f93464b9639f5eaeb");
webhookVo.setSystemId("3");
webhookVo.setMsgInput("{\"deepThinking\":1,\"fileUrl\":\"\"}");

String cookies = "_cas_sid=cF2SMMW-8yxThal6JcXElc2m_LGV5KDDNt0f; _cas_uid=16169775528220574755";

WebClient webClient = WebClient.builder()
    .baseUrl("https://sse.nxin.com")
    .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
    .defaultHeader(HttpHeaders.COOKIE, cookies)  // 设置Cookie头
    .build();

webClient.post()
    .uri("/api/con/chat/v1/webhooks/rest/webhook")
    .bodyValue(webhookVo)
    .retrieve()
    .bodyToFlux(String.class)
    .subscribe(
        data -> {
            // 处理SSE数据流
            System.out.println("收到数据: " + data);
        },
        error -> {
            System.err.println("错误: " + error.getMessage());
        },
        () -> {
            System.out.println("流结束");
        }
    );

// 方式2：使用CookieStore（支持多个cookie和自动管理）
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import reactor.netty.http.client.HttpClient;
import io.netty.handler.codec.http.cookie.DefaultCookie;

HttpClient httpClient = HttpClient.create()
    .cookie(cookie -> {
        cookie.domain("sse.nxin.com")
              .path("/")
              .name("_cas_sid")
              .value("cF2SMMW-8yxThal6JcXElc2m_LGV5KDDNt0f");
    })
    .cookie(cookie -> {
        cookie.domain("sse.nxin.com")
              .path("/")
              .name("_cas_uid")
              .value("16169775528220574755");
    });

WebClient webClientWithCookieStore = WebClient.builder()
    .baseUrl("https://sse.nxin.com")
    .clientConnector(new ReactorClientHttpConnector(httpClient))
    .build();

// 方式3：使用OkHttp（如果需要更精细的cookie控制）
import okhttp3.*;
import java.io.IOException;

OkHttpClient client = new OkHttpClient.Builder()
    .cookieJar(new CookieJar() {
        private final List<Cookie> cookies = new ArrayList<>();
        
        @Override
        public void saveFromResponse(HttpUrl url, List<Cookie> cookies) {
            this.cookies.addAll(cookies);
        }
        
        @Override
        public List<Cookie> loadForRequest(HttpUrl url) {
            // 返回保存的cookies
            return cookies;
        }
    })
    .build();

// 手动添加cookie
Cookie cookie1 = new Cookie.Builder()
    .domain("sse.nxin.com")
    .path("/")
    .name("_cas_sid")
    .value("cF2SMMW-8yxThal6JcXElc2m_LGV5KDDNt0f")
    .build();

Cookie cookie2 = new Cookie.Builder()
    .domain("sse.nxin.com")
    .path("/")
    .name("_cas_uid")
    .value("16169775528220574755")
    .build();

Request request = new Request.Builder()
    .url("https://sse.nxin.com/api/con/chat/v1/webhooks/rest/webhook")
    .post(RequestBody.create(
        MediaType.parse("application/json"),
        objectMapper.writeValueAsString(webhookVo)
    ))
    .addHeader("Cookie", cookie1.toString() + "; " + cookie2.toString())
    .build();

try (Response response = client.newCall(request).execute()) {
    // 处理响应流
    if (response.body() != null) {
        BufferedReader reader = new BufferedReader(
            new InputStreamReader(response.body().byteStream())
        );
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.startsWith("data: ")) {
                String jsonData = line.substring(6);
                // 解析JSON并处理
                System.out.println("收到数据: " + jsonData);
            }
        }
    }
}
```

## 参数校验规则

1. **必填参数校验**：
   - `boId`、`code`、`type` 不能为空
   - `messages` 对象不能为空
   - `messages.title` 和 `messages.payload` 不能同时为空

2. **业务类型校验**：
   - `type` 必须为 1（ZNT公众号）或 3（数字人）

3. **自动填充字段**：
   - `ipAddress`：系统自动从请求中提取
   - `reqUrl`：系统自动填充请求URL
   - `questionId`：如果为"-1"，系统会自动生成
   - `createTime`：系统自动填充当前时间戳

## 注意事项

1. **SSE连接**：
   - 当 `async=1` 时，会创建异步SSE通道
   - 客户端需要保持连接打开以接收流式数据
   - 连接超时时间由服务器配置决定

2. **认证和Cookie**：
   - 接口需要用户认证（通过`getCasLoginUser()`获取用户信息）
   - **必须携带Cookie**：`_cas_sid` 和 `_cas_uid`
   - Cookie获取方式：
     - 方式1：通过浏览器登录 https://ai.nxin.com/ 后，从浏览器开发者工具中复制Cookie
     - 方式2：通过登录接口获取Cookie后保存使用
   - Cookie格式：`_cas_sid=xxx; _cas_uid=xxx`
   - 注意：Cookie有时效性，过期后需要重新登录获取

3. **错误处理**：
   - 如果参数校验失败，接口可能返回null或抛出异常
   - 客户端应处理连接中断和错误情况

4. **性能考虑**：
   - SSE连接会保持打开状态直到回复完成
   - 建议设置合理的超时时间
   - 对于长时间对话，考虑使用异步模式（async=1）

## 错误码说明

| 错误情况 | 说明 |
|----------|------|
| 参数缺失 | boId、code、type不能为空 |
| 消息为空 | messages对象或title/payload不能同时为空 |
| 类型不支持 | type必须为1或3 |
| 连接超时 | SSE连接超时，需要重新发起请求 |

## 更新日志

- 2025-02-22: 新增messageChannel和sseChannel字段支持
- 2023-06-26: 初始版本发布
