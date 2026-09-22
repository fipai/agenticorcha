# DEP-302 执行说明（依赖锁定与冲突收敛）

## 1. 目标与范围
- 目标：在不改变业务行为的前提下，建立可回放的依赖基线，降低版本漂移与冲突风险。
- 范围：`Gradle Wrapper`、依赖锁定文件、`HttpClient 4/5` 并存约束、CI/本地验收口径。
- 非目标：不在本任务内推进大规模库升级或跨模块重构。

## 2. 依赖锁定命令（标准执行）

### 2.1 前置
- 必须使用项目 `Wrapper`：`./gradlew`。
- 在仓库根目录执行。

### 2.2 生成/更新锁定文件
1. 打开依赖锁定并写入：
   - `./gradlew --write-locks`
2. 按模块校准（可选，建议在冲突排查时使用）：
   - `./gradlew :common:dependencies --write-locks`
   - `./gradlew :core:dependencies --write-locks`
3. 冲突定位（建议保留输出用于评审）：
   - `./gradlew :common:dependencyInsight --dependency httpclient --configuration compileClasspath`
   - `./gradlew :core:dependencyInsight --dependency httpclient5 --configuration compileClasspath`

### 2.3 提交要求
- 仅提交本次任务相关锁定文件变更。
- 每次变更需附“触发原因”（新增依赖/版本收敛/排冲突）。

## 3. 回滚方式（故障快速止血）

### 3.1 锁定文件回滚
- 方式 A（推荐）：回退指定提交。
  - `git revert <commit_sha>`
- 方式 B：仅回退锁定文件。
  - `git checkout <good_commit_sha> -- **/gradle.lockfile`

### 3.2 构建基线回滚
- 若锁定文件无法快速止血，可回退到上一个可用标签或稳定提交：
  - `git checkout <stable_tag_or_sha>`

### 3.3 回滚后验证
- `./gradlew --version`
- `./gradlew :common:compileJava -x test`
- `./gradlew :core:compileJava -x test`

> 说明：若环境存在私有仓库不可达，需先恢复网络/凭据，再判定是否为依赖锁定问题。

## 4. HttpClient4/5 并存策略

### 4.1 原则
- 保持“并存可控、边界清晰、逐步收敛”。
- 禁止在同一功能链路中混用 `4.x` 与 `5.x` API。

### 4.2 依赖与使用边界
- `HttpClient 4.x`：仅保留在历史存量调用链，不新增新入口。
- `HttpClient 5.x`：新需求默认使用；新增模块优先 `5.x`。
- 通过 `dependencyInsight` 持续确认传递依赖未引入重复实现或版本漂移。

### 4.3 冲突收敛策略
- 优先收敛同大版本内的小版本差异（先 `4.x` 内部、再 `5.x` 内部）。
- 若出现类冲突或传递覆盖，优先使用显式版本声明与 `exclude` 定向裁剪。
- 对临时并存场景，PR 必须注明“保留原因 + 退出条件 + 预计清理时间”。

## 5. 验收标准（DEP-302 Done）
- 锁定文件可稳定生成，且在同环境下可重复构建。
- `dependencyInsight` 输出中无未解释的 `HttpClient` 版本冲突。
- `HttpClient 4/5` 并存边界在 PR 描述中明确，新增代码不引入 `4.x` 新用法。
- 关键模块通过最小编译验收：
  - `./gradlew :common:compileJava -x test`
  - `./gradlew :core:compileJava -x test`
- 回滚演练命令可执行，且回滚后可恢复到上一个稳定状态。

## 6. PR 描述建议模板（DEP-302）
- 变更类型：`依赖锁定 / 冲突收敛 / 并存治理`
- 触发原因：`<新增依赖|冲突修复|基线收敛>`
- 影响范围：`<模块名>`
- 回滚方式：`revert commit` 或 `回退锁定文件`
- 验收结果：`锁定命令 + dependencyInsight + compileJava`
