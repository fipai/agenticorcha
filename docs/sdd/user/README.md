# user — 用户配置

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.user`（10 文件） |
| 实现状态 | ✅ 已落地 |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

用户级配置、管理端用户扩展（与 `system` CAS 用户互补）。

## 2. API

| 路径 | Controller |
|------|------------|
| `/api/manage/v1/user/` | UserManageController |
| `/api/portal/v1/userConfig/` | UserConfigPortalController |

## 3. 关联

- 商城独立用户见 [mall/README.md](../mall/README.md)
