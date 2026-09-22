爱思claw与AI大脑接通智农通APP方案 2026-05-27

> **文档状态**：原始需求备忘。  
> **现行技术方案**：[2026-06-03-znt-channel-revised-design.md](./2026-06-03-znt-channel-revised-design.md)  
> **推送 API**：[2026-06-03-znt-push-proactive-api.md](./2026-06-03-znt-push-proactive-api.md)  
> **说明**：v2 不再开发 OpenClaw `znt-channel` IM 插件；OpenClaw 侧使用 `nxin-znt-push`（`@nxin/znt-push-test` / `@nxin/znt-push`）主动推送。

1、目的
爱思claw与AI大脑接通智农通APP，涉及两类服务。消息同步及推送。
（1）对话聊天
（2）定时任务消息推送
2、涉及两类服务
爱思claw：-------独立服务数字人：  ------- chatbot-sevice

3、方案思考
数字人及爱思claw 共用一套通信channel ；

有此channel  
4、准备工作
(1)智农通设置两个新的公众号
(2)智农通APP：爱思claw、AI大脑公众号入口校验，AI大脑域token。
(3)agenticorcha-console-service 开发插件对接需要的消息转接channel接口
(4)openclaw 插件开发，封装channel接口
(5)插件安装用户、公众号、token、业务参数

好，来给你一个完整的对接方案。要对接自有的 IM 公众号系统，你需要从 平台能力 和 插件开发 两个维度来看。

一、你的 IM 平台需要具备的条件
公众号要顺利接入 OpenClaw，至少需要以下能力：
表格
必要条件	说明
消息回调（Webhook）	用户发消息时，平台能 HTTP POST 到指定 URL，携带消息内容、发送者 ID、群组 ID
发送消息 API	能通过 REST API 向用户/群组发送文本、图片、文件等
用户/群组标识	每个用户有唯一的 userId / openId，每个群组/会话有 chatId / conversationId
认证机制	AppId + AppSecret 或 Token 签名验证，保证 Webhook 和 API 调用安全
回复关联	能支持回复某条消息（replyToId），以便做会话线程追踪
加分能力：
●消息撤回通知（用于流式编辑场景）
●媒体文件上传/下载接口（图片、语音、文件）
●键入指示（typing indicator）API
●话题/子线程（thread）能力
●WebSocket 长连接（替代 Webhook，无需暴露公网端口）

二、插件开发详细方案
整体架构
code

┌─────────────────┐      HTTP/WS       ┌──────────────────────┐
│  你的 IM 平台     │ ◄────────────────► │  OpenClaw Gateway     │
│  (公众号系统)     │                     │  ┌─────────────────┐ │
│                  │                     │  │  channel-plugin  │ │
│  · 消息回调 ──────┼─── POST /webhook ──►│  │  (你的自定义插件) │ │
│  · API 接口      │ ◄── API call ────── │  │                  │ │
└─────────────────┘                     │  └─────────────────┘ │
└──────────────────────┘


项目结构
code

your-im-channel/
├── package.json                # 包信息 + openclaw 入口声明
├── openclaw.plugin.json        # 插件清单（含 configSchema）
├── src/
│   ├── index.ts                # 主入口（defineChannelPluginEntry）
│   ├── channel-plugin-api.ts   # ChannelPlugin 定义（轻量，不含运行时）
│   ├── channel-runtime.ts      # 运行时：客户端、Webhook 服务、生命周期
│   ├── client.ts               # 你的 IM 平台 API 客户端封装
│   ├── inbound.ts              # 入站消息处理（接收 + 转发给 core）
│   ├── outbound.ts             # 出站消息处理（发文本、媒体等）
│   ├── setup.ts                # 安装向导（扫码/配置引导）
│   ├── setup-entry.ts          # 轻量安装入口（status/channels list 用）
│   └── config.ts               # 配置解析 + 多账号支持
└── tsconfig.json


核心文件详解
1. package.json
   json5

{
"name": "@your-org/your-im-channel",
"version": "1.0.0",
"type": "module",
"openclaw": {
"extensions": ["./src/index.ts"],
"setupEntry": "./src/setup-entry.ts",
"channel": {
"id": "your-im",
"name": "Your IM",
"docsPath": "channels/your-im"
},
"install": {
"clawhubSpec": "your-org/your-im-channel"
}
}
}


2. openclaw.plugin.json — 插件清单
   json5

{
"id": "your-im-channel",
"name": "Your IM Channel Plugin",
"description": "Connect Your IM official account platform to OpenClaw",
"channels": ["your-im"],
"activation": { "onStartup": false },
"channelConfigs": {
"your-im": {
"schema": {
"type": "object",
"additionalProperties": false,
"properties": {
"appId": { "type": "string" },
"appSecret": { "type": "string" },
"webhookPath": { "type": "string", "default": "/your-im/events" }
},
"required": ["appId", "appSecret"]
},
"uiHints": {
"appId": { "label": "App ID", "placeholder": "your_app_id" },
"appSecret": { "label": "App Secret", "sensitive": true }
},
"label": "Your IM",
"description": "Your IM official account"
}
},
"configSchema": {
"type": "object",
"additionalProperties": false,
"properties": {}
}
}


3. src/index.ts — 主入口
   typescript

import { defineChannelPluginEntry } from "openclaw/plugin-sdk/channel-entry";
import { channelPluginApi } from "./channel-plugin-api.js";
import { registerFull } from "./channel-runtime.js";

export default defineChannelPluginEntry({
id: "your-im-channel",
name: "Your IM Channel",
channelPlugin: channelPluginApi,  // 注册轻量 plugin api
registerFull,                     // 完整运行时注册
});


4. src/channel-plugin-api.ts — 通道核心定义
   这是最核心的部分，定义通道的行为方式：
   typescript

import {
createChatChannelPlugin,
createChannelPluginBase,
} from "openclaw/plugin-sdk/channel-core";

interface ResolvedAccount {
appId: string;
appSecret: string;
// 你的平台 client 实例
client: YourImClient;
}

export const channelPluginApi = createChatChannelPlugin<ResolvedAccount>({
base: createChannelPluginBase({
id: "your-im",
label: "Your IM",
description: "Your IM Official Account",

    // 配置解析：从 channels.your-im 拿到 appId/appSecret
    async resolveAccount(config, ctx) {
      const { appId, appSecret } = config;
      const client = new YourImClient(appId, appSecret);
      await client.authenticate(); // 验证凭证有效性
      return { appId, appSecret, client };
    },

    async inspectAccount(account) {
      return {
        label: `Your IM (${account.appId})`,
        status: "healthy",
      };
    },
}),

// 安全策略 —— 类似飞书的 DM 策略
security: {
dm: {
resolveDmPolicy(account) {
return "pairing"; // 默认 pairing 模式，或 allowlist / open
},
resolveAllowFrom(account, config) {
return config.allowFrom ?? [];
},
},
},

// 配对码认证
pairing: {
text: {
sendPairingCode: async (account, target, code) => {
await account.client.sendMessage({
to: target.userId,
text: `🔐 Your pairing code: ${code}`,
});
},
},
},

// 会话映射 —— 把平台 conversationId 转成 OpenClaw session
messaging: {
resolveSessionConversation(rawId) {
// rawId 可能是 "user:xxx" 或 "group:xxx"
const [kind, id] = rawId.split(":");
return {
conversationId: id,
baseConversationId: id,
parentConversationCandidates:
kind === "group" ? [{ conversationId: id }] : [],
};
},
},

// 入站消息路由
inbound: {
async resolveAccountForInbound(config, envelope) {
// 多账号场景：根据消息的 appId 选择 account
return config.accounts?.[envelope.metadata?.targetAppId] ?? null;
},
},

// 出站消息
outbound: {
base: {
async sendText(account, target, { text, replyToId }) {
await account.client.sendMessage({
to: target.conversationId,
text,
replyTo: replyToId,
});
},

      async sendMedia(account, target, { media, replyToId }) {
        // 根据 media.type 调用平台的图片/文件/语音接口
        await account.client.sendMedia(...);
      },
    },

    // 消息分块
    chunk: {
      maxLength: 2000,   // 你的平台单条消息长度限制
      mode: "length",
    },
},

// 流式输出（可选）
streaming: {
type: "edit",  // 支持的消息编辑模式
async startEdit(account, target, metadata) {
// 发送一条初始消息，记录 messageId 用于后续编辑
const msg = await account.client.sendMessage({
to: target.conversationId,
text: "▊",
});
return { editId: msg.messageId };
},
async edit(account, target, { editId, text }) {
await account.client.editMessage(editId, text);
},
async finishEdit(account, target, { editId, text }) {
await account.client.editMessage(editId, text);
},
},
});


5. src/channel-runtime.ts — 运行时注册
   typescript

import type { PluginApi } from "openclaw/plugin-sdk/plugin-api";

export function registerFull(api: PluginApi) {
// 注册 HTTP 路由 —— 接收平台的消息回调
api.registerHttpRoute({
method: "POST",
path: "/your-im/events",
async handler(req, res) {
const signature = req.headers["x-signature"];
const body = req.body;

      // 1. 验签
      if (!verifySignature(signature, body)) {
        res.writeHead(403);
        res.end("invalid signature");
        return;
      }

      // 2. 解析消息 -> 构造 InboundEnvelope
      const envelope = parseInboundEnvelope(body);

      // 3. 交给 OpenClaw 的 inbound 引擎处理
      //    内部会找到对应的 channel plugin，触发代理会话
      await api.runtime.inbound.process({
        channel: "your-im",
        envelope,
      });

      res.writeHead(200);
      res.end("ok");
    },
});

// 注册 setup/runtime 客户端（按需）
// ...
}


6. src/setup-entry.ts — 轻量安装入口
   typescript

import { createOptionalChannelSetupSurface } from "openclaw/plugin-sdk/channel-setup";

// 让 openclaw channels login --channel your-im 可用
export default createOptionalChannelSetupSurface({
channel: "your-im",
async setup(api) {
// 交互式引导：输入 appId / appSecret
const { appId, appSecret } = await api.prompt([
{ name: "appId", message: "Your IM App ID" },
{ name: "appSecret", message: "Your IM App Secret", secret: true },
]);

    // 写入 config
    await api.setConfig({
      channels: {
        "your-im": { appId, appSecret },
      },
    });

    api.print("✅ Your IM channel configured! Restart gateway to apply.");
},
});



三、接入后的配置方式
安装插件后，用户在 openclaw.config.json5 中配置：
json5

{
plugins: {
entries: {
"your-im-channel": {
enabled: true,
},
},
},
channels: {
"your-im": {
appId: "xxx",
appSecret: "xxx",
webhookPath: "/your-im/events",
dmPolicy: "pairing",
groupPolicy: "allowlist",
groupAllowFrom: ["group_xxx"],
},
},
}


然后：
bash

# 安装插件
openclaw plugins install clawhub:@your-org/your-im-channel

# 或者本地开发调试
openclaw plugins install /path/to/your-im-channel

# 启动安装向导
openclaw channels login --channel your-im

# 重启生效
openclaw gateway restart



