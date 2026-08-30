package com.nxin.chatbot.digital.integration;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.ChatServiceApplication;
import com.nxin.chatbot.common.client.SkillSyncRemoteClient;
import com.nxin.chatbot.common.config.AiAbilityConfigAccessor;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.FunctionSkillSyncMappingDao;
import com.nxin.chatbot.digital.domain.function.FunctionSkillSyncMapping;
import com.nxin.chatbot.digital.service.function.SkillSyncService;
import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 技能同步联调：通过 Spring Boot 上下文读取 Apollo {@code ai.ability.config}，验证 get-range / push / 映射表。
 * <p>
 * 依赖：本机可连 Apollo（默认 dev）、数据源、接收方 HTTP。密钥不落日志。
 */
@SpringBootTest(classes = ChatServiceApplication.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SkillSyncLiveIntegrationTest {

    private static final String ENSURE_MAPPING_TABLE_SQL = """
        CREATE TABLE IF NOT EXISTS `function_skill_sync_mapping` (
          `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
          `function_id` BIGINT NOT NULL DEFAULT 0 COMMENT 'function_detail.id',
          `function_code` VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'function_detail.code',
          `source_system` VARCHAR(64) NOT NULL DEFAULT 'agenticorcha-console-service' COMMENT '来源系统',
          `local_skill_id` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '接收方技能主键',
          `last_action` VARCHAR(32) NOT NULL DEFAULT '' COMMENT 'created/updated/skipped/failed',
          `last_source_updated_at` DATETIME(3) NOT NULL DEFAULT '1970-01-01 00:00:00.000',
          `last_synced_at` DATETIME(3) NOT NULL DEFAULT '1970-01-01 00:00:00.000',
          `last_error_message` VARCHAR(512) NOT NULL DEFAULT '',
          `last_permission_center_function_id` VARCHAR(128) NOT NULL DEFAULT '',
          `create_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
          `update_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
          PRIMARY KEY (`id`),
          UNIQUE KEY `uk_source_code` (`source_system`, `function_code`),
          KEY `idx_function_id` (`function_id`),
          KEY `idx_last_synced_at` (`last_synced_at`)
        ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能同步第三方映射'
        """;

    @Resource
    private DataSource dataSource;

    @Resource
    private AiAbilityConfigAccessor aiAbilityConfigAccessor;

    @Resource
    private SkillSyncRemoteClient skillSyncRemoteClient;

    @Resource
    private SkillSyncService skillSyncService;

    @Resource
    private FunctionSkillSyncMappingDao functionSkillSyncMappingDao;

    @BeforeAll
    void ensureMappingTableExists() {
        new JdbcTemplate(dataSource).execute(ENSURE_MAPPING_TABLE_SQL);
    }

    @Test
    @Order(1)
    void case01_apolloConfig_shouldLoadFromSpring() {
        String apolloRaw = ConfigService.getAppConfig()
            .getProperty(AiAbilityConfigAccessor.APOLLO_AI_ABILITY_CONFIG_KEY, "");
        Assumptions.assumeTrue(StringUtils.isNotBlank(apolloRaw),
            "Apollo 未配置 " + AiAbilityConfigAccessor.APOLLO_AI_ABILITY_CONFIG_KEY);

        Assertions.assertTrue(aiAbilityConfigAccessor.isSyncEnabled(),
            "ai.ability.config.enabled 应为 true");
        Assertions.assertTrue(StringUtils.isNotBlank(aiAbilityConfigAccessor.getBaseUrlTrimmed()),
            "baseUrl 未配置");
        Assertions.assertTrue(StringUtils.isNotBlank(aiAbilityConfigAccessor.getApiKeyTrimmed()),
            "apiKey 未配置");
        Assertions.assertTrue(aiAbilityConfigAccessor.validateForSync().isEmpty(),
            () -> "配置校验失败: " + aiAbilityConfigAccessor.validateForSync().orElse(""));

        Set<String> whitelist = aiAbilityConfigAccessor.getSyncCodeWhitelistOrEmpty();
        System.out.printf("[skill-sync-it] Apollo loaded, enabled=true, baseUrl=%s, whitelist=%s%n",
            aiAbilityConfigAccessor.getBaseUrlTrimmed(), whitelist);
    }

    @Test
    @Order(2)
    void case02_getRange_shouldReachRemote() {
        assumeSyncReady();

        JSONObject response = skillSyncRemoteClient.getRange(
            aiAbilityConfigAccessor.getBaseUrlTrimmed(),
            aiAbilityConfigAccessor.getApiKeyTrimmed(),
            ConstantsSystem.SKILL_SYNC_SOURCE_SYSTEM);

        Assertions.assertNotNull(response, "get-range 无响应，请检查 baseUrl / apiKey / 网络");
        if (response.containsKey("code") && response.get("code") instanceof String) {
            Assertions.fail("get-range 业务错误: " + response.getString("message"));
        }
        Assertions.assertEquals(ConstantsSystem.SKILL_SYNC_SOURCE_SYSTEM, response.getString("source_system"));
        System.out.printf("[skill-sync-it] get-range ok, synced_count=%s, latest=%s%n",
            response.get("synced_count"), response.getString("latest_source_updated_at"));
    }

    @Test
    @Order(3)
    void case03_runIncrementalSync_shouldComplete() {
        assumeSyncReady();

        Set<String> whitelist = aiAbilityConfigAccessor.getSyncCodeWhitelistOrEmpty();
        bumpWhitelistFunctionUpdateTime(whitelist);

        skillSyncService.runIncrementalSync(null);

        if (!whitelist.isEmpty()) {
            for (String code : whitelist) {
                FunctionSkillSyncMapping mapping = functionSkillSyncMappingDao.selectBySourceSystemAndCode(
                    ConstantsSystem.SKILL_SYNC_SOURCE_SYSTEM, code);
                System.out.printf("[skill-sync-it] mapping code=%s action=%s localSkillId=%s error=%s%n",
                    code,
                    mapping != null ? mapping.getLastAction() : null,
                    mapping != null ? mapping.getLocalSkillId() : null,
                    mapping != null ? mapping.getLastErrorMessage() : "no row");
            }
            boolean anyMapped = whitelist.stream().anyMatch(code ->
                functionSkillSyncMappingDao.selectBySourceSystemAndCode(
                    ConstantsSystem.SKILL_SYNC_SOURCE_SYSTEM, code) != null);
            Assertions.assertTrue(anyMapped,
                "白名单 code 同步后映射表仍为空，请查 [skill-sync] 日志（push 失败或候选未命中）");
        }
    }

    private void assumeSyncReady() {
        Assumptions.assumeTrue(aiAbilityConfigAccessor.isSyncEnabled(), "技能同步未启用");
        Assumptions.assumeTrue(aiAbilityConfigAccessor.validateForSync().isEmpty(),
            () -> aiAbilityConfigAccessor.validateForSync().orElse("配置不完整"));
    }

    /**
     * 联调前刷新白名单技能主档更新时间，确保晚于远端 get-range 游标后能进增量批次。
     */
    private void bumpWhitelistFunctionUpdateTime(Set<String> whitelist) {
        if (whitelist == null || whitelist.isEmpty()) {
            return;
        }
        List<String> codes = new ArrayList<>(whitelist);
        String placeholders = String.join(",", codes.stream().map(c -> "?").toList());
        int updated = new JdbcTemplate(dataSource).update(
            "UPDATE function_detail SET update_time = NOW(3) WHERE code IN (" + placeholders + ")",
            codes.toArray());
        System.out.printf("[skill-sync-it] bumped update_time for whitelist codes, rows=%d%n", updated);
    }
}
