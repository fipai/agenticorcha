-- 2026-07-29 存量 History/Token 回填 enterprise_id / group_id（业务集团）
-- 设计：docs/sdd/digital/statistics/2026-07-28-org-usage-quota-design.md
-- 前置：已执行 2026-07-29-chat-message-org-attrs.sql（默认 0）；若库仍为 DEFAULT ''，先执行 *-default-zero.sql
-- 说明：
--   未设置约定为 '0'（兼容旧空串 ''）
--   1) 优先从 chat_message_history.params（WebhookVo JSON）取 $.enterpriseId / $.groupId
--   2) 企业仍未设置：从 chat_message_conversation.enterprise_id 补（勿用会话 folder 的 conversation.group_id）
--   3) 仍未设置：从 chat_stage_detail 按 question_id 补（0 视为无）
--   4) Token：按 question_id 从已回填的 History 同步
-- 建议：先跑「预览」再执行 UPDATE；大表可按 create_time 分段

-- ---------------------------------------------------------------------------
-- [预览] params 中可提取的样本（执行后应看到 camelCase 键）
-- ---------------------------------------------------------------------------
-- SELECT
--   id, question_id,
--   JSON_UNQUOTE(JSON_EXTRACT(params, '$.enterpriseId')) AS ent_from_params,
--   JSON_UNQUOTE(JSON_EXTRACT(params, '$.groupId')) AS group_from_params,
--   enterprise_id, group_id
-- FROM chat_message_history
-- WHERE status = 1
--   AND params IS NOT NULL AND params <> ''
--   AND JSON_VALID(params)
--   AND (
--     JSON_EXTRACT(params, '$.enterpriseId') IS NOT NULL
--     OR JSON_EXTRACT(params, '$.groupId') IS NOT NULL
--   )
-- LIMIT 50;

-- SELECT
--   SUM(enterprise_id IN ('', '0')) AS unset_enterprise,
--   SUM(group_id IN ('', '0')) AS unset_group,
--   COUNT(*) AS total
-- FROM chat_message_history WHERE status = 1;

-- ---------------------------------------------------------------------------
-- [1] History：从 params(WebhookVo) 提取赋值（仅填未设置）
-- ---------------------------------------------------------------------------
UPDATE chat_message_history
SET
  enterprise_id = CASE
    WHEN enterprise_id IN ('', '0')
      AND JSON_EXTRACT(params, '$.enterpriseId') IS NOT NULL
      AND JSON_TYPE(JSON_EXTRACT(params, '$.enterpriseId')) <> 'NULL'
      AND TRIM(JSON_UNQUOTE(JSON_EXTRACT(params, '$.enterpriseId'))) <> ''
      AND TRIM(JSON_UNQUOTE(JSON_EXTRACT(params, '$.enterpriseId'))) <> '0'
    THEN LEFT(TRIM(JSON_UNQUOTE(JSON_EXTRACT(params, '$.enterpriseId'))), 64)
    ELSE enterprise_id
  END,
  group_id = CASE
    WHEN group_id IN ('', '0')
      AND JSON_EXTRACT(params, '$.groupId') IS NOT NULL
      AND JSON_TYPE(JSON_EXTRACT(params, '$.groupId')) <> 'NULL'
      AND TRIM(JSON_UNQUOTE(JSON_EXTRACT(params, '$.groupId'))) <> ''
      AND TRIM(JSON_UNQUOTE(JSON_EXTRACT(params, '$.groupId'))) <> '0'
    THEN LEFT(TRIM(JSON_UNQUOTE(JSON_EXTRACT(params, '$.groupId'))), 64)
    ELSE group_id
  END
WHERE status = 1
  AND (enterprise_id IN ('', '0') OR group_id IN ('', '0'))
  AND params IS NOT NULL
  AND params <> ''
  AND JSON_VALID(params);

-- ---------------------------------------------------------------------------
-- [2] History：企业仍未设置时，从会话表补企业（conversation.group_id 是文件夹，禁止用于集团）
-- ---------------------------------------------------------------------------
UPDATE chat_message_history h
INNER JOIN chat_message_conversation c
  ON c.conversation_id = h.conversation_id
  AND c.status = 1
SET h.enterprise_id = LEFT(TRIM(c.enterprise_id), 64)
WHERE h.status = 1
  AND h.enterprise_id IN ('', '0')
  AND c.enterprise_id IS NOT NULL
  AND TRIM(c.enterprise_id) <> ''
  AND TRIM(c.enterprise_id) <> '0';

-- ---------------------------------------------------------------------------
-- [3] History：仍未设置时，从 chat_stage_detail 按 question_id 补企业/集团（0 视为无）
-- ---------------------------------------------------------------------------
UPDATE chat_message_history h
INNER JOIN (
  SELECT
    question_id,
    MAX(CASE
      WHEN enterprise_id IS NOT NULL AND enterprise_id <> 0
      THEN CAST(enterprise_id AS CHAR)
    END) AS enterprise_id,
    MAX(CASE
      WHEN group_id IS NOT NULL AND group_id <> 0
      THEN CAST(group_id AS CHAR)
    END) AS group_id
  FROM chat_stage_detail
  WHERE status = 1
    AND question_id IS NOT NULL
    AND question_id <> ''
  GROUP BY question_id
) s ON s.question_id = h.question_id
SET
  h.enterprise_id = CASE
    WHEN h.enterprise_id IN ('', '0') AND s.enterprise_id IS NOT NULL
    THEN LEFT(s.enterprise_id, 64)
    ELSE h.enterprise_id
  END,
  h.group_id = CASE
    WHEN h.group_id IN ('', '0') AND s.group_id IS NOT NULL
    THEN LEFT(s.group_id, 64)
    ELSE h.group_id
  END
WHERE h.status = 1
  AND (h.enterprise_id IN ('', '0') OR h.group_id IN ('', '0'));

-- ---------------------------------------------------------------------------
-- [4] Token：从同 question_id 的 History 同步（仅填未设置）
-- ---------------------------------------------------------------------------
UPDATE chat_message_token t
INNER JOIN chat_message_history h
  ON h.question_id = t.question_id
  AND h.status = 1
SET
  t.enterprise_id = CASE
    WHEN t.enterprise_id IN ('', '0') AND h.enterprise_id NOT IN ('', '0')
    THEN h.enterprise_id
    ELSE t.enterprise_id
  END,
  t.group_id = CASE
    WHEN t.group_id IN ('', '0') AND h.group_id NOT IN ('', '0')
    THEN h.group_id
    ELSE t.group_id
  END
WHERE t.status = 1
  AND (t.enterprise_id IN ('', '0') OR t.group_id IN ('', '0'))
  AND (h.enterprise_id NOT IN ('', '0') OR h.group_id NOT IN ('', '0'));

-- ---------------------------------------------------------------------------
-- [校验]
-- ---------------------------------------------------------------------------
-- SELECT
--   SUM(enterprise_id IN ('', '0')) AS unset_enterprise,
--   SUM(group_id IN ('', '0')) AS unset_group,
--   SUM(enterprise_id NOT IN ('', '0')) AS filled_enterprise,
--   SUM(group_id NOT IN ('', '0')) AS filled_group,
--   COUNT(*) AS total
-- FROM chat_message_history WHERE status = 1;
--
-- SELECT
--   SUM(enterprise_id IN ('', '0')) AS unset_enterprise,
--   SUM(group_id IN ('', '0')) AS unset_group,
--   COUNT(*) AS total
-- FROM chat_message_token WHERE status = 1;
