# Middleware Route Archive

This snapshot is archived for decommission tracking.
Middleware is read-only and no new route expansion is allowed.

| App | Route | Kind |
|---|---|---|
| agent_builder | `/api/agent-builder/` | path |
| agent_builder | `/api/agent-builder/module/<str:module_id>/` | path |
| agent_builder | `/api/agent-builder/modules/` | path |
| agents | `/api/agents/` | path |
| agents | `/api/agents/agents/*` | router |
| agents | `/api/agents/knowledge/*` | router |
| agents | `/api/agents/skills/*` | router |
| audit | `/api/audit/` | path |
| audit | `/api/audit/events/*` | router |
| accounts | `/api/auth/login/` | path |
| accounts | `/api/auth/logout/` | path |
| accounts | `/api/auth/register/` | path |
| accounts | `/api/auth/userinfo/` | path |
| channels | `/api/channels/agent/` | path |
| channels | `/api/channels/channels/` | path |
| channels | `/api/channels/chat/` | path |
| channels | `/api/channels/direct/` | path |
| channels | `/api/channels/multi/` | path |
| channels | `/api/channels/route/explain/` | path |
| channels | `/api/channels/skills/` | path |
| channels | `/api/channels/skills/invoke/` | path |
| channels | `/api/channels/workflows/` | path |
| config | `/api/config/channel/` | path |
| config | `/api/config/gateway/` | path |
| config | `/api/config/system/` | path |
| contact | `/api/contact/` | path |
| dashboard | `/api/dashboard/` | path |
| dashboard | `/api/dashboard/stats/` | path |
| models | `/api/models/ai-models/*` | router |
| models | `/api/models/model-quotas/*` | router |
| models | `/api/models/model-usage/*` | router |
| prompt_editor | `/api/prompt-editor/` | path |
| prompt_editor | `/api/prompt-editor/config/` | path |
| prompt_editor | `/api/prompt-editor/runtime/<str:module_name>/` | path |
| prompt_editor | `/api/prompt-editor/template/<str:template_id>/` | path |
| prompt_editor | `/api/prompt-editor/templates/` | path |
| prompt_editor | `/api/prompt-editor/triggers/` | path |
| prompt_editor | `/api/prompt-editor/triggers/<str:trigger_id>/` | path |
| prompt_editor | `/api/prompt-editor/triggers/dispatch/` | path |
| tasks | `/api/tasks/` | path |
| tasks | `/api/tasks/crawl-schedules/*` | router |
| tasks | `/api/tasks/crawl-tasks/*` | router |
| tasks | `/api/tasks/tasks/*` | router |
| tenants | `/api/tenants/` | path |
| tenants | `/api/tenants/usage-summary/` | path |
| tenants | `/api/tenants/usage/*` | router |
| tokens | `/api/tokens/token-balance/*` | router |
| tokens | `/api/tokens/token-packages/*` | router |
| tokens | `/api/tokens/token-transactions/*` | router |
| tokens | `/api/tokens/token-usage/*` | router |
| workflows | `/api/workflows/` | path |
| workflows | `/api/workflows/*` | router |
| workflows | `/api/workflows/api/` | path |
| workflows | `/api/workflows/data/<int:workflow_id>/` | path |
| workflows | `/api/workflows/detail/<int:workflow_id>/` | path |
| workflows | `/api/workflows/editor/` | path |
| workflows | `/api/workflows/editor/<int:workflow_id>/` | path |
| workflows | `/api/workflows/execution/<str:instance_id>/` | path |
| workflows | `/api/workflows/run/` | path |
| workflows | `/api/workflows/save/` | path |

Generated at: `2026-06-20T08:45:08.185473+00:00`
