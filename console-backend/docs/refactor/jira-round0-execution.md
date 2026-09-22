# Jira Refactor Round 0 执行基线

## 1. 目标
- 建立统一分支命名、PR 模板、合并顺序。
- 固定 subagent 写入边界，避免并行冲突。
- 为 Round 1（W1 的 P0）提供可执行入口。

## 2. 分支规范
- 主线分支：`develop`（或当前团队约定主开发分支）。
- 任务分支命名：`refactor/<issueKey>-<short-name>`。
- 同一任务仅允许一个活动分支，禁止并行改同一文件。

示例：
- `refactor/sec-101-secret-injection`
- `refactor/ops-202-threadpool-governance`

## 3. 合并顺序（固定）
1. Security / Runtime
2. Deps / Exception
3. Refactor

每轮合并前必须完成：
- rebase 到最新主线
- PR 模板字段填写完整
- 回滚方案可执行

## 4. Subagent 写入边界
- SA-1 Security（SEC-101, SEC-102）
  - `core/src/main/resources/**`
  - `core/src/main/java/**/config/**`
  - `core/src/main/java/**/properties/**`
  - `core/src/main/java/**/llm/kimi/**`（仅密钥注入相关）
- SA-2 Runtime（OPS-201, OPS-202）
  - `common/src/main/java/**/utils/HttpClientService.java`
  - `core/src/main/java/**/config/**thread*`
  - `core/src/main/java/**/controller/**`（仅调试入口治理）
- SA-3 Deps（BLD-301, DEP-302）
  - `build.gradle`
  - `settings.gradle`
  - `gradle/**`
  - `README.md`
- SA-4 Exception（QLT-401）
  - `core/src/main/java/**/exception/**`
  - `core/src/main/java/**/advice/**`
  - 允许触达调用方文件，但每次 PR 不超过 15 个文件
- SA-5 Refactor-AI（ARC-501）
  - `core/src/main/java/**/digital/service/impl/function/FunctionAIBrainServiceImpl.java`
  - `core/src/main/java/**/digital/service/**`
- SA-6 Refactor-Chat（ARC-502, ARC-503）
  - `core/src/main/java/**/conversation/service/impl/ChatMessageServiceImpl.java`
  - `common/src/main/java/**/utils/HttpClient*`
  - `http/**`

## 5. 质量闸门（每轮必过）
- 密钥扫描结果：0 泄漏
- 生产代码 `System.out/printStackTrace`：0
- 关键链路测试通过
- 核心接口冒烟通过
- 线程池与错误率观测可见

## 6. Round 1 启动清单
- [ ] SEC-101：下线明文密钥并完成配置注入
- [ ] OPS-201：清理调试入口与 stdout/stacktrace
- [ ] OPS-202：线程池参数治理与可观测
- [ ] 当天一次全量回归
