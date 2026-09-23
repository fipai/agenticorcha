# AgenticOrcha Secrets — sops + age 本地加密

## 为什么是 sops + age

**问题**(M6.6 触发):

- 审计 agent 在 ECS 上主动清空了 `runtime.env` 里的 API_KEY,因为本地脚本里有硬编码 endpoint + GitHub 暴露过 key
- 我们需要:**secret 入仓**(审计可追溯)+ **ECS 上能解密**(重启不解密就死)
- 候选:KMS / Vault / Doppler / sops+age
- **选 sops+age**:0 元预算(本地),单文件加密可入仓,解密 ~50ms,审计 agent 看 .enc.env 是密文就放过

**对比**:

| 方案 | 成本 | 复杂度 | 入仓 | 审计 | 选用 |
|---|---|---|---|---|---|
| KMS (Aliyun KMS) | 按月 | 高(SDK 集成) | 否 | 服务端 | ❌ 预算 |
| Vault OSS | 自运维 | 极高(集群) | 否 | 服务端 | ❌ 复杂度 |
| Doppler / Infisical | SaaS 费 | 中 | 否 | 服务端 | ❌ 依赖外部 |
| **sops + age** | **0** | **低** | **✅** | **客户端** | **✅** |

## 加密模型

```
       本地 (dev 机器 / CI)
       ─────────────────
       keys/age.pub     ─── 入仓 (公开,给同事加密用)
       keys/age.key     ─── ❌ 不入仓 (本地 + ECS 各存一份)
       secrets.env      ─── ❌ 不入仓 (明文,本地)
            │
            │ sops --encrypt --age age1xxx,...
            ▼
       secrets.enc.env  ─── ✅ 入仓 (密文,审计 agent 无感)

       ECS (生产, launch-orcha.sh 启动时)
       ──────────────────────────────────
       /opt/orcha/deploy/secrets/secrets.enc.env  ─── 跟代码一起部署, 644
       /etc/orcha/age.key                         ─── root only, mode 600
            │
            │ sops --decrypt → mktemp /opt/orcha/.secrets.XXXXXX.tmp
            │   source ... → rm -f
            ▼
       (env vars in-memory, 立即释放, 无文件落地)
```

**关键**: **age 私钥不入仓**,只放本地 + ECS 各一份(`/etc/orcha/age.key`,mode 600)。丢了私钥 = 数据永久不可恢复,所以私钥备份要单独走 1Password / 加密 U 盘。

**为什么 in-memory 而不是写 /etc/orcha/secrets.env**:systemd hardening `ProtectSystem=strict` + `User=wangsheng` 把整个 fs 设为只读,`/etc/orcha/secrets.env` 不在 ReadWritePaths 内,wangsheng 不能写。sops 解密到 `/opt/orcha/.secrets.XXXXXX.tmp`(ReadWritePaths 已包含 `/opt/orcha`),source 完立即删,**全程无文件落地**。

## 一次性 setup(在 dev 机器上)

### 1. 装 sops + age

```bash
# macOS
brew install sops age

# Ubuntu/Debian
sudo apt-get install -y age
# sops: 直接下二进制 — https://github.com/getsops/sops/releases

# 验证
sops --version    # >= 3.7 (--input-type / --output-type 支持 dotenv)
age --version     # >= 1.1
```

### 2. 生成 age 密钥对

```bash
mkdir -p deploy/secrets/keys
age-keygen -o deploy/secrets/keys/age.key
# 输出:
#   Public key: age1xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
# 把 public key 写到 .sops.yaml (下面有现成模板, 替换即可)
```

### 3. 编辑 `deploy/secrets/.sops.yaml`

`age` 字段填上一步的 public key:

```yaml
creation_rules:
  - path_regex: secrets/.*\.enc\.env$
    age: '> age1xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx'
    # 多个公钥用逗号分隔 (团队成员 / 备用机器):
    # age: '> age1alice...,age1bob...,age1ecs...'
```

### 4. 写明文 secrets

```bash
cp deploy/secrets/secrets.example.env deploy/secrets/secrets.env
$EDITOR deploy/secrets/secrets.env
# 填 LOCAL_MODEL_API_KEY / AGENTICORCHA_FIP_API_TOKEN / etc.
# 格式: KEY="value"  (dotenv 标准, 双引号可选但推荐)
```

### 5. 加密 → 入仓

```bash
sops --encrypt --in-place deploy/secrets/secrets.env
# 上一步把 secrets.env 原地加密 → 现在它是密文

# 改名为 *.enc.env (sops 默认会扫文件名匹配 .sops.yaml 的 path_regex)
mv deploy/secrets/secrets.env deploy/secrets/secrets.enc.env

# 检查
head -3 deploy/secrets/secrets.enc.env
# 期望:
#   "LOCAL_MODEL_API_KEY"="ENC[AES256_GCM,data:xxxx,iv:xxxx,...]"
#   ...

# 入仓 (注意: secrets.env 不在, .sops.yaml + secrets.example.env + secrets.enc.env + keys/age.pub)
git add deploy/secrets/.sops.yaml deploy/secrets/secrets.example.env deploy/secrets/secrets.enc.env
git add deploy/secrets/keys/age.pub
git commit -m "chore(secrets): sops age recipient + 加密的 secrets.enc.env"
```

**注意**:`secrets.env`(明文)和 `keys/age.key`(私钥)都已 `.gitignore`,git add 不会把它们加进去。

## ECS 部署

### 1. 把 age 私钥放到 ECS(一次性)

```bash
# 本地拷私钥过去 (root only, mode 600)
scp deploy/secrets/keys/age.key ecs:/tmp/age.key
ssh ecs bash <<'REMOTE'
  sudo install -m 0600 -o root -g root /tmp/age.key /etc/orcha/age.key
  sudo rm /tmp/age.key
  ls -l /etc/orcha/age.key
REMOTE
# 期望: -rw------- 1 root root ... /etc/orcha/age.key
```

**备份**:私钥在 1Password / 加密 U 盘单独存一份,ECS 这台机器不可恢复时还能还原。

### 2. 推加密文件到 ECS(每次改 secrets 都做)

加密文件 `secrets.enc.env` 跟代码一起部署(`git pull` / `scp` 都行),它本身不是秘密:

```bash
# 方式 1: 跟代码一起 (推荐)
ssh ecs 'cd /opt/orcha && sudo git pull'
# secrets.enc.env 已经在 /opt/orcha/deploy/secrets/

# 方式 2: 单独推
scp deploy/secrets/secrets.enc.env ecs:/tmp/
ssh ecs bash <<'REMOTE'
  sudo install -m 0644 -o root -g root /tmp/secrets.enc.env /opt/orcha/deploy/secrets/secrets.enc.env
  sudo rm /tmp/secrets.enc.env
REMOTE
```

### 3. systemd unit 不用改

`launch-orcha.sh` / `launch-direct-llm.sh` 已经内置 sops decrypt 逻辑。`orcha-gateway.service` / `orcha-direct-llm.service` 不需要改 `ExecStartPre=`,**完全透明**:

```bash
systemctl restart orcha-gateway.service
journalctl -u orcha-gateway --since "30 seconds ago" | grep -E "secrets"
# 期望: [launch-orcha] secrets: sops decrypt OK (in-memory)
```

### 4. 应急 fallback:不用 sops 也能跑

如果 ECS 没装 sops 或 age 私钥丢了,launch 脚本自动降级到 source `/etc/orcha/secrets.env`(老路径)。这个文件老运维流程还能用,**两套机制并行**。

## decrypt-secrets.sh(可选)

`deploy/secrets/decrypt-secrets.sh` 是把 `secrets.enc.env` 解密到 `/etc/orcha/secrets.env` 的工具脚本(老 fallback 路径)。launch 脚本已经 in-memory 解密,正常情况**不需要跑这个**。

**保留它的理由**:
- 应急:有人误以为 secrets 必须落盘成文件,直接 `ssh ecs sudo decrypt-secrets.sh`
- 调试:`cat /etc/orcha/secrets.env` 看 ECS 当前生效的 secrets
- 审计:有合规检查问"现在 runtime 里的 secrets 是哪些",直接 cat

## 团队 / 备用机器

加同事的 age 公钥 → `.sops.yaml` 的 `age:` 字段逗号分隔:

```yaml
age: '> age1alice-pubkey,age1bob-pubkey,age1ecs-pubkey'
```

每次 `sops --encrypt` 会重新加密给所有列出的收件人,所以**新加成员后,旧的 `.enc.env` 必须重新加密一次**才能让新成员解开。

## 应急:私钥丢了

**`age.key` 不可恢复**(age 协议设计如此,没有密码派生)。

应急方案:
- 立即 `age-keygen` 生成新 keypair
- 更新 `.sops.yaml` 的 `age:` 字段(去掉旧的,加新的)
- **重写所有 secrets.env** + 重新 `sops --encrypt` → 旧 `.enc.env` 全废了
- **换 ECS 上的 `/etc/orcha/age.key`**
- `systemctl restart orcha-gateway orcha-direct-llm`

**所以私钥备份至关重要** — 建议备份到 1Password Personal / 加密 USB / 离线的 7-zip 加密压缩包。

## 文件清单(本目录)

| 文件 | 入仓? | mode | 说明 |
|---|---|---|---|
| `README.md` | ✅ | 644 | 本文档 |
| `.sops.yaml` | ✅ | 644 | sops 配置(收件人 public key) |
| `secrets.example.env` | ✅ | 644 | 结构示例,**不含真值** |
| `secrets.enc.env` | ✅ | 644 | 加密后的密文 |
| `keys/age.pub` | ✅ | 644 | 公开密钥(给同事 / 新机器加进来) |
| `keys/age.key` | ❌ `.gitignore` | 600 | 私钥,**只在本机** |
| `secrets.env` | ❌ `.gitignore` | 600 | 加密前的明文,本地编辑用 |
| `decrypt-secrets.sh` | ✅ | 755 | 可选,文件落盘的解密工具 |

## 不在本目录范围

- **07Account JWT 私钥**:在 `07Account/secrets/` 单独管(后续用同一套 sops+age 模板)
- **nginx TLS 证书**:在 `deploy/nginx/` + 1Password,不在 sops 里(证书是公私分离,公钥本身就是公开的)
- **运维 SSH key**:在 `~/.ssh/`,不在本仓库

## 参考

- [sops 官方文档](https://github.com/getsops/sops)
- [age 加密工具](https://github.com/FiloSottile/age)
- [sops dotenv 输入输出格式](https://github.com/getsops/sops#encrypting-only-some-keys)

## 工作量

| 步骤 | 工作量 | 何时 |
|---|---|---|
| 装 sops + age(本地) | 5 min | dev 准备 |
| 生成 keypair + 写 .sops.yaml | 5 min | dev 准备 |
| 第一次加密 1 个 secret | 5 min | dev 准备 |
| 把 age.key 推到 ECS | 5 min | 上线 |
| 端到端验证(重启 → 解密 → 拉起) | 10 min | 上线 |
| **合计** | **~30 min** | |