# 企业端爱思 API 落地状态（2026-08-12）

| 项 | 内容 |
| -- | ---- |
| **日期** | 2026-08-12 |
| **权威契约** | `docs/私有化方案/2026-08-06-企业端爱思API接口文档-提炼自§11.md` |
| **方向** | [gap-decisions](./2026-08-12-enterprise-gap-decisions.md) · [implementation-plan](./2026-08-12-enterprise-self-maintain-implementation-plan.md) |
| **说明** | 避免把「Controller 壳已挂」误读为「企业自维护已达标」。状态拆三列。 |

## 图例

| 标记 | 含义 |
| ---- | ---- |
| ✅ | 已达成本迭代目标 |
| ⚠ | 壳/部分能力有，规则或 UI 仍需注意 |
| ⏳ | S6+ / 明确延后 |

## 模块状态（包 1～6 后）

| 模块 | API 壳 | 企业规则 | UI 产品化 | 备注 |
| ---- | ------ | -------- | --------- | ---- |
| BizEnv | ✅ | ✅ 只认 Token | ✅ 无 Token 拒请求 | A-02 / B-02 |
| human | ✅ | ✅ 禁 add、白名单、归属 | ✅ 列表+详情绑解 | C-* / A-07 |
| skill | ✅ | ✅ enterpriseId+groupOrgId | ✅ | D-01 / A-03 |
| tool | ✅ | ✅ | ✅ | D-02 |
| command | ✅ | ✅ group_org_id ≠ group_id | ✅ 分类+指令 | D-03 |
| knowledge | ✅ | ✅ 归属删除 | ✅ 默认引擎 | D-04/D-05 |
| statistics | ✅ 收敛 | ✅ forceOrg + quota | ✅ 汇总/日明细/控额 | E-01～E-03 |
| mcp | ✅ | ✅ 本企业写/平台只读 | ✅ 凭据/探测/绑人 | E-04 |
| agent | ✅ | ✅ info 密钥脱敏 | ✅ 只读+跳转绑定 | F-01 / F-03 |
| model | ✅ | ✅ 只读去重 | ✅ 跳转绑定说明 | F-02 |
| datamodel | stub | — | 占位 | ⏳ S6 |
| config | ✅ | ✅ 按选中企业 | 开通侧消费 | `/api/ent/v1/config` |

## 回归单测（H-01）

包路径：`com.nxin.chatbot.enterprise.*`

覆盖要点：无离散头、归属 IDOR、菜单权限码、human add 403、init 幂等、update 白名单、quota overview 映射、通道密钥脱敏。

```bash
./gradlew :core:test --tests "com.nxin.chatbot.enterprise.*"
```
