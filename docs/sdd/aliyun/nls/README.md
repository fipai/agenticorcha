# aliyun/nls — 语音（阿里云 NLS）

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.aliyun.nls`（3 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

阿里云 NLS Token 签发，供多模态语音客户端使用。

## 2. API

| 路径 | Controller | 说明 |
|------|------------|------|
| `/api/v1/alibaba/nls/` | TokenController | 前缀 |
| `GET .../{accessKeyID}/access/token` | 同上 | 获取 NLS Token（需登录态） |

## 3. 关联 API 文档

- [portal-api 多模态接口](../integration/portal-api/2026-01-21厦门多模态AI接口合规测试接口文档.md)
