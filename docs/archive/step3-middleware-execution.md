# Step 3: Middleware Execution-Only Refactor

> Archived migration note: middleware execution ownership has been superseded by RuntimeEngine in the active baseline.

## Objective

Remove routing ownership from Middleware channels and keep only execution responsibility.

## Changes

1. Replaced middleware `channels/router.py` from auto-router to explicit `ExecutionDispatcher`.
2. `ChatView` now:
   - executes explicit `channel_hint` when provided
   - defaults to `single_agent` execution when no hint is provided
   - does **not** inspect message content to route channels
3. `ChannelDirectView`, `ChannelAgentView`, `ChannelMultiView` now call explicit channel executors.
4. `RouteExplainView` now reports execution decision source and states routing owner is gateway.

## Current Behavior

- `direct_llm` in middleware returns a deprecation-style execution error and metadata indicating ownership is gateway.
- `single_agent` uses skill-based execution for weather/search/translation/calculation intents.
- `multi_agent` wraps single-agent execution with orchestration metadata.

## Ownership Boundary

- Gateway: routing decision owner.
- Middleware: execution owner.
