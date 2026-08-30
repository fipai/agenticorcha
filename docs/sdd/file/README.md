# file — 文件上传

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.file` + `com.nxin.chatbot.common.upload` |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

上传文件元数据、OSS/本地存储。

## 2. API

| 路径 | Controller | 说明 |
|------|------------|------|
| `/api/manage/v1/file/` | UploadFileInfoController | 上传文件元数据（带尾斜杠） |
| `/api/manage/v1/file` | FileManageController（`common.upload`） | 通用文件管理 |
