-- [2026-06-15] function_detail 新增 create_state，从 state 拆分技能创建流程状态

ALTER TABLE `function_detail`
  ADD COLUMN `create_state` INT NOT NULL DEFAULT -1
    COMMENT '技能创建状态：-1 无/未进入流程，0 创建中，1 初步创建完成，2 完成创建，3 创建失败，4 基本数据生成完成，5 已发布'
    AFTER `state`;

-- 存量迁移：原 lifecycle state=3~6 的记录 → create_state 承接细粒度（旧码 3~6），lifecycle state=3
UPDATE `function_detail`
  SET `create_state` = `state`,
      `state` = 3
  WHERE `state` IN (3, 4, 5, 6);

-- [2026-06-15] create_state 枚举码调整：旧 3/4/5/6 → 新 0/1/2/3（若已按上段迁移）
UPDATE `function_detail` SET `create_state` = 0 WHERE `create_state` = 3;
UPDATE `function_detail` SET `create_state` = 1 WHERE `create_state` = 4;
UPDATE `function_detail` SET `create_state` = 2 WHERE `create_state` = 5;
UPDATE `function_detail` SET `create_state` = 3 WHERE `create_state` = 6;

-- [2026-06-15] 上线 publish 写 create_state=5 后执行：存量已发布且 create_state=2 的回填
-- 勿把改版进行中（create_state=0/1）误改；执行前可先：SELECT id, code, state, create_state FROM function_detail WHERE state=1 AND create_state IN (2, -1);
UPDATE `function_detail`
  SET `create_state` = 5
  WHERE `state` = 1
    AND `create_state` IN (2, 1);
