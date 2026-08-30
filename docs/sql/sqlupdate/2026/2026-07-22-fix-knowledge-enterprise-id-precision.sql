-- [2026-07-22] 订正前端 Number 精度丢失写入的企业 ID
-- 正确值 634086739144001641 曾被 JS Number 写成 634086739144001700
UPDATE `knowledge_base_enterprise`
SET `enterprise_id` = 634086739144001641,
    `update_time` = NOW()
WHERE `enterprise_id` = 634086739144001700
  AND `status` = 1;
