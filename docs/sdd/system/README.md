# system — 系统管理

| 项 | 值 |
|----|-----|
| 源码包 | `com.nxin.chatbot.system`（33 文件） |
| 实现状态 | ✅ 已落地（若依衍生） |
| 最后核对 | 2026-07-06 |

## 1. 目标与边界

CAS 登录、用户/角色/菜单/字典、平台信息、缓存监控、操作日志。

## 2. 核心类

| Controller | 路径 |
|------------|------|
| `SysLoginController` | `/`（登录回调） |
| `SysMenuController` | `/api/system/v1/menu/` |
| `SysDictTypeController` | `/api/system/v1/dict/type` |
| `SysDictDataController` | `/api/system/v1/dict/data` |
| `PlatformInfoController` | `/api/system/v1/platform/` |
| `SysCacheController` | `/api/monitor/v1/cache` |

## 3. 关联

- 管理端前端：`nxin-manage-back-ui`
