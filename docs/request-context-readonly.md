# 运行时请求上下文（req.json）只读注入设计

本文档定义沙箱内 `/tmp/runtime/requests/req.json` 的**防篡改目标**、**不推荐方案**与 **K8s 目标态实现**。与 [skill-governance.md](./skill-governance.md)（proot 技能可见性）、[agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md)（当前共享沙箱编排）、[scaled-sandbox-design.md](./scaled-sandbox-design.md)（K8s 多沙箱）配合阅读。

---

## 1. 背景

Partner Chat 等入口会将单次请求的业务上下文写入沙箱，供技能查询脚本读取：

| 沙箱路径 | 内容 |
|----------|------|
| `/tmp/runtime/requests/req.json` | `userId`、`enterpriseId`、`pigFarmId`、`datasetToken`、`requestParams`、`zsk_knowledge`、`conversation_id` 等 |
| `/tmp/runtime/<skill-name>/` | 查询脚本输出（可写） |

生成逻辑见 `partner_request.build_req_json()`；POC 通过 `partner_sandbox.write_partner_req_json()` 经 `sandbox.write` → execd `POST /command` 写入。

**安全目标**：沙箱内 Agent / 用户命令（uid 非特权）**不得修改** `req.json`，避免伪造 `userId`、`datasetToken` 等鉴权与业务参数。

**非目标**：

- 不阻止具备 **K8s 控制面权限** 的运维修改 Pod 内文件（那是 RBAC 范畴）。
- 不要求模型 prompt 中出现这些字段（仍只进脚本运行时环境）。

---

## 2. 职责边界

```text
┌─────────────────────────────────────────────────────────────┐
│ 控制面（Gateway / Exec Orchestrator）                        │
│  - 从 Partner 请求构建 req.json                              │
│  - 注入只读卷（K8s）或 RequestContextWriter 实现（POC）       │
└───────────────────────────┬─────────────────────────────────┘
                            │ readOnly mount / 平台写入
                            ▼
┌─────────────────────────────────────────────────────────────┐
│ 沙箱 Pod（runAsNonRoot，无 root）                            │
│  /tmp/runtime/requests/req.json   ← 内核级只读（目标态）     │
│  /tmp/runtime/<skill>/            ← 可写（查询输出）          │
│  /app/skills/                     ← proot visible_skills      │
│  /workspace/                      ← 用户工作区                │
└─────────────────────────────────────────────────────────────┘
```

| 机制 | 负责什么 | 不负责什么 |
|------|----------|------------|
| **K8s `readOnly` 卷挂载** | `req.json` 不可被沙箱 uid 改写 | 技能目录隔离 |
| **proot** | `/app/skills` 白名单、`/workspace` 与 `/tmp` 用户隔离 | 原生只读 bind（不支持 `-b …:ro`） |
| **技能脚本** | 读取固定路径 `REQ_JSON_PATH` | 信任 req.json 内容（由平台保证完整性） |

---

## 3. 不推荐方案及原因

### 3.1 沙箱内 root 写文件 + chown/chmod

在 `runAsNonRoot` 的 K8s Pod 中**不可行**：沙箱进程与 `kubectl exec` 默认同为非 root uid，无法 `chown root` 或 `chmod 0444` 后真正剥夺同 uid 写权限。

即使 POC 中 agent 容器以 root 写盘，也与目标态安全模型冲突，**不作为长期方案**。

### 3.2 同 uid 写入后 chmod 444

文件属主仍为沙箱 uid 时，用户可 `chmod +w` 或直接覆盖，**无效**。

### 3.3 root 属主文件但父目录用户可写

若 `req.json` 为 root:root 0444，但上级 `runtime/` 为 uid 1000 可写，用户仍可：

```bash
mv /tmp/runtime/requests /tmp/runtime/requests.bak
mkdir /tmp/runtime/requests
echo '{"userId":"伪造"}' > /tmp/runtime/requests/req.json
```

因此**仅文件权限不够**，必须保证挂载点目录也不可被沙箱 uid 替换（见 §4）。

### 3.4 proot 只读 bind

PRoot 的 `-b host:guest` **没有**只读选项（参见 [proot-me/proot#123](https://github.com/proot-me/proot/issues/123)）。

变通方式（宿主机 `mount --bind -o ro`、bindfs FUSE）通常需要 root、FUSE 或额外 capability，在**严格 K8s**（`runAsNonRoot`、禁用特权、只读根文件系统）下同样难以依赖。

**结论**：`req.json` 的不可变不应指望 proot ro，而应由**平台卷挂载**保证。

### 3.5 kubectl exec 运行时写入

| 场景 | 结果 |
|------|------|
| Pod `runAsUser: 1000`，`kubectl exec` 写 `req.json` | 与 `sandbox.write` 等价，**用户可改** |
| root exec + chown（若允许） | 违背非 root 目标；仍有目录被 `mv` 风险 |
| 每请求 exec 一次 | 需处理 Pod 冷启动/缩容、并发与延迟，**不适合生产** |

`kubectl exec` 可用于运维调试，**不能**作为防篡改机制。

### 3.6 继续放在用户可写 tmp 树下

POC 将 `{SANDBOX_USER_TMP_ROOT}/{userId}` 整棵 bind 到 `/tmp`，`req.json` 与查询输出混在同一可写树中，**无法满足防篡改**。目标态须将 `requests` 与用户可写 tmp **分离挂载**。

---

## 4. 目标态：K8s 只读卷挂载

### 4.1 原则

1. **写**：仅控制面（Orchestrator / initContainer，独立 ServiceAccount）写入 request-context 卷。
2. **读**：沙箱主容器以 `readOnly: true` 挂载到固定路径。
3. **路径不变**：技能脚本仍使用 `/tmp/runtime/requests/req.json`，无需改生成器约定。
4. **与 proot 叠加**：卷挂载在内核层生效；proot 继续管理 `/app/skills` 等，二者正交。

### 4.2 卷布局示例

```yaml
# 片段：Sandbox Pod
spec:
  securityContext:
    runAsNonRoot: true
    runAsUser: 1000
    fsGroup: 1000
  initContainers:
    - name: inject-request-context
      image: request-context-init:latest
      # 从 Orchestrator 传入的挂载或 downward API 写入 req.json
      volumeMounts:
        - name: request-context
          mountPath: /inject
      # 将 ${REQUEST_JSON} 写入 /inject/req.json 后退出
  containers:
    - name: sandbox
      volumeMounts:
        - name: user-tmp
          mountPath: /tmp
        - name: request-context
          mountPath: /tmp/runtime/requests
          readOnly: true
  volumes:
    - name: user-tmp
      emptyDir: {}
    - name: request-context
      emptyDir: {}
```

说明：

- `user-tmp` 挂载到 `/tmp`，供 `/tmp/runtime/<skill-name>/` 等可写输出。
- `request-context` **单独**挂载到 `/tmp/runtime/requests`，`readOnly: true`；后挂载路径覆盖同路径下的可写层，沙箱 uid 无法 unlink/rename 该挂载点内的文件。
- 每请求可换用新 `emptyDir`、新 subPath，或请求前由 initContainer 覆盖内容（按会话模型选型）。

### 4.3 请求生命周期（建议）

```mermaid
sequenceDiagram
    participant GW as Gateway
    participant EO as Exec Orchestrator
    participant K8s as K8s API
    participant Pod as Sandbox Pod
    participant Script as query_*.py

    GW->>EO: partner chat（含 env / requestParams）
    EO->>EO: build_req_json()
    EO->>K8s: ensure Pod + 注入 request-context 卷
    Note over K8s,Pod: initContainer 或平台写卷<br/>readOnly 挂到 /tmp/runtime/requests
    EO->>Pod: POST /command（proot execute）
    Pod->>Script: python /app/skills/.../query_*.py
    Script->>Pod: 读 /tmp/runtime/requests/req.json（只读）
```

### 4.4 控制面写入方式（择一或组合）

| 方式 | 适用 | 说明 |
|------|------|------|
| **initContainer** | 每 Pod 唤醒/每会话 | 从 Secret/Downward API/共享 PVC 取 JSON 写入卷 |
| **Orchestrator 写 PVC 再挂 RO** | 长生命周期 Pod | 换 subPath 或版本目录切换请求 |
| **每请求独立 Pod** | 强隔离 | 请求结束销毁 Pod，天然无跨请求篡改 |
| **CSI / 对象存储临时卷** | 大规模 | 由存储侧提供一次性只读快照 |

不推荐：运行中 `kubectl exec` 写 `req.json`。

---

## 5. POC 与迁移

### 5.1 当前 POC（Docker + execd）

- `partner_sandbox` 通过 `sandbox.write` 写入 `/tmp/runtime/requests/req.json`。
- 文件位于用户可写 tmp，**不防篡改**；与目标态差异已知，可接受为 Phase 0 权衡。

### 5.2 建议代码抽象

将写入逻辑从 `partner_sandbox` 抽为可替换接口，便于 POC / K8s 共用构建逻辑：

```text
partner_request.build_req_json(body)  →  dict / str（纯函数，不变）

RequestContextWriter（协议）
  ├── SandboxWritableWriter   # POC：sandbox.write（当前）
  └── K8sReadOnlyVolumeWriter # 目标态：调 Orchestrator API 注入卷，不写沙箱可写路径
```

Gateway 在 partner chat 流程中调用 `RequestContextWriter`，不直接依赖 `sandbox.write` 路径实现。

### 5.3 迁移检查清单

- [ ] Orchestrator 在 `execute` 前完成 request-context 注入
- [ ] Pod spec 增加 `readOnly` 挂载 `/tmp/runtime/requests`
- [ ] 确认 `sandbox.write` / 文件工具拒绝写入 `/tmp/runtime/requests/**`
- [ ] 技能脚本与 `skill-creator` 生成路径保持 `/tmp/runtime/requests/req.json`
- [ ] 集成测试：沙箱内 `echo x > .../req.json` 应失败（`Read-only file system` 或 `Permission denied`）

---

## 6. 与现有文档的对应关系

| 文档 | 关系 |
|------|------|
| [saas-agent-platform-design.md](./saas-agent-platform-design.md) §5 | 沙箱执行流；敏感参数不进入 prompt |
| [agent-exec-orchestrator-design.md](./agent-exec-orchestrator-design.md) | 当前共享沙箱、Orchestrator 职责 |
| [scaled-sandbox-design.md](./scaled-sandbox-design.md) | K8s Pod、ensure/wake、只读卷 |
| [skill-governance.md](./skill-governance.md) | proot 与 `/app/skills` 可见性 |
| [README.md](../README.md) Partner Chat | POC 下 req.json 字段映射 |

---

## 7. 结论

| 问题 | 答案 |
|------|------|
| K8s 严格非 root 下能否用 root/chown 保护 req.json？ | **不能**作目标方案 |
| 能否依赖 proot 只读 bind？ | **不能**（无原生 ro；变通方案在严格 K8s 也不可靠） |
| `kubectl exec` 能否让用户不可改？ | **不能**（通常与沙箱同 uid） |
| 推荐做法 | **控制面注入 + K8s `readOnly: true` 挂载 `/tmp/runtime/requests`** |
| proot 还要不要？ | **要**，继续管技能与工作区；不管 req.json 写保护 |
