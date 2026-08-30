package com.nxin.chatbot.openclaw;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 集成测试骨架：在具备 Redis、Apollo（或测试 profile 替代配置）后启用，
 * 覆盖 pending 真实入队/过期、回调 HTTP 幂等与 gatewayUserId 端到端行为。
 */
@Tag("integration")
@SpringBootTest
@Disabled("骨架占位：本地/CI 需 Redis 与 Apollo 或 test profile 后再启用")
class OpenClawIntegrationIT {

    @Test
    void pending_enqueue_then_consume_after_ttl_should_drop() {
        // TODO: Redis 写入 pending，推进时钟或等待 TTL 后 consume，断言无业务副作用
    }

    @Test
    void gateway_callback_duplicate_task_should_be_idempotent() {
        // TODO: 同一 task_id 连续 POST，断言绑定与下游调用次数符合预期
    }

    @Test
    void gateway_user_id_compose_rule_end_to_end() {
        // TODO: 配置 compose.system-ids 后走真实 resolve → 网关请求体 user_id 格式
    }
}
