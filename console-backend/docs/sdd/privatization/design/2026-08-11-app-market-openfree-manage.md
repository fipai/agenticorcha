# 应用市场内网开通 openfree.manage 封装

| 项 | 内容 |
|----|------|
| **日期** | 2026-08-11 |
| **状态** | 已落地 |
| **关联** | 归档 v17.9 §5.1（488–520）；[`2026-08-06-platform-open-quota-config-design.md`](./2026-08-06-platform-open-quota-config-design.md) |

---

## 1. 接口

- 路径：`inner/api/nxin.qlwbase.openfree.manage/1.0?open_req_src=qlw-base`
- 基址：Apollo `gateway.inner.url`（测试 `http://open.i.t.nxin.com/`，生产 `http://open.i.nxin.com/`）
- **无签名**：仅网络隔离；本地与服务器均可直连 `HttpClientService.doPostJson`

实现类：`AppMarketOpenFreeClient`

---

## 2. 参数约定

| 字段 | 规则 |
|------|------|
| `numericalOrder` | 规格 ID = 本地 `productCode` |
| `enterpriseId` | 开通对象 = `scopeId`（企业/个人 ID） |
| `customerId` | 开通人：CAS 手机号 → `UserCenterClient.findByAuthorizedPhone` → `UserArchive.id`；查不到回退登录 `boId` |
| `IsFlag` | 固定 `0`（人工） |
| `OpenType` | `0` 企业（GROUP/ENTERPRISE 默认）/ `1` 个人；须与 `enterpriseId` 语义一致 |
| `isFree` | `1` 免费（默认）→ `TrialDay=0`；`0` 非免费 → 须天数，空则 **365** |
| `priceMode` | 空则租赁默认 `2204211417040000109` |

---

## 3. 编排

`POST /api/manage/v1/privatization/open`：

1. 校验 / 补集团  
2. **若无 `externalOrderNo` 且未 `callAppMarket=false`** → 调 openfree.manage → 回填单号  
3. 写本地 `org_product_activation`（失败不落库）

兼容：前端已调市场并传入 `externalOrderNo` 时跳过内网调用。
