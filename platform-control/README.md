# platform-control

控制面子项目骨架（Phase A）。

## 目标职责
- 租户与权限
- Agent/Workflow/Prompt/Trigger 配置管理
- 发布管理与审计
- 向 runtime 提供配置快照

## 本阶段
- 仅提供最小可运行 FastAPI stub，不接入现网流量。

## 本地启动
```bash
cd services/platform-control
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8010 --reload
```

