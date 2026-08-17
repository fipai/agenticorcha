# AgenticOrcha Gateway

Gateway service - FastAPI-based unified entry layer with runtime routing.

## Architecture

```
User Request → Gateway → Simple Message? → Direct LLM (local)
                              ↓ No
                        RuntimeEngine (proxy)
```

- **Simple messages** (≤50 chars, no tool/workflow keywords): handled locally via Direct LLM channel
- **Complex messages**: proxied to RuntimeEngine (`single_agent` / `multi_agent`)

## Quick Start

```bash
cd fipai-gateway
python -m venv venv
source venv/bin/activate
pip install -r requirements.txt

cp .env.example .env
# Edit .env with OPENAI_API_KEY

uvicorn gateway.main:app --reload --port 8000
```

Visit http://localhost:8000/docs for API documentation.

## API Endpoints

### Chat (auto-routing)
```bash
curl -X POST http://localhost:8000/api/v1/chat/ \
  -H "Content-Type: application/json" \
  -d '{"message": "What is photosynthesis?"}'
```

### Force Direct LLM
```bash
curl -X POST http://localhost:8000/api/v1/chat/ \
  -H "Content-Type: application/json" \
  -d '{"message": "Hello", "channel_hint": "direct_llm"}'
```

### Stream Chat
```bash
curl -X POST http://localhost:8000/api/v1/chat/stream \
  -H "Content-Type: application/json" \
  -d '{"message": "Hello"}'
```

### Health Check
```bash
curl http://localhost:8000/api/v1/health/
```

### Route Explanation
```bash
curl "http://localhost:8000/api/v1/route/explain/?message=Hello"
```

### Runtime Module Config (BFF)
```bash
# GET runtime config (tenant-aware)
curl "http://localhost:8000/api/v1/platform/runtime/scheduler/?tenant_id=1"

# PUT runtime config
curl -X PUT "http://localhost:8000/api/v1/platform/runtime/scheduler/" \
  -H "Content-Type: application/json" \
  -H "X-Tenant-Id: 1" \
  -d '{"rules":[{"id":"r1","ruleName":"demo","matchExpression":"*","targetChannel":"singleAgent","priority":1,"enabled":true,"matchCount":0,"avgLatencyMs":0,"createdAt":"2026-06-01"}]}'
```

## Project Structure

```
fipai-gateway/
├── gateway/
│   ├── channels/           # Channel implementations
│   │   ├── channel_base.py    # Base classes
│   │   └── direct_llm.py       # Direct LLM channel (local)
│   ├── api/
│   │   └── views.py            # API endpoints + BFF proxy
│   ├── router.py              # Routing logic
│   ├── llm.py                  # LLM client
│   └── main.py                 # FastAPI app
├── tests/
├── docker-compose.yml
└── requirements.txt
```

Skills and workflows are managed by AgentBuilder/RuntimeEngine; Gateway only proxies API endpoints.

## Configuration

Environment variables in `.env`:
- `OPENAI_API_KEY` - OpenAI API key
- `AGENTBUILDER_BASE_URL` - AgentBuilder URL (default: `http://localhost:8030`)
- `RUNTIME_BASE_URL` - Platform runtime URL (default: http://localhost:8011)
- `CONTROL_BASE_URL` - Platform control URL (default: http://localhost:8010)
- `INFRA_BASE_URL` - Infrastructure URL (default: `http://localhost:8020`)
- `CONTROL_API_TOKEN` - Bearer token for control plane APIs
- `INFRA_INTERNAL_TOKEN` - Internal token for infrastructure verify endpoint
- `INFRA_AUTH_ENABLED` - Enable verify_request_identity to infrastructure (`true|false`)
- `JWT_AUTH_MIDDLEWARE_ENABLED` - Enable direct account JWT middleware (`true|false`)
- `ORCHA_PROXY_BASE_URL` - Product proxy target for AgenticOrcha
- `DATACOGNIS_PROXY_BASE_URL` - Product proxy target for DataCognis
- `DECISIONOPS_PROXY_BASE_URL` - Product proxy target for DecisionOps
