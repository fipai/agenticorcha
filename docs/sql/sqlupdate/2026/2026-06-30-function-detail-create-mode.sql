-- [2026-06-30] function_detail：技能创建方式 create_mode
-- 兼容版（version_type=1）默认 0；标准版（version_type=2）使用 1/2 区分创建来源

ALTER TABLE `function_detail`
  ADD COLUMN `create_mode` TINYINT NOT NULL DEFAULT 0
    COMMENT '创建方式：0-兼容版默认 1-标准版输入思路生成 2-标准版导入标准技能包'
    AFTER `create_state`;

-- [2026-06-30] 存量迁移：标准版技能历史上均经门户/提示词链路创建，回填为 1
-- 兼容版及 version_type 为空记录保持默认 0，无需更新
-- 执行前可先核对：SELECT version_type, create_mode, COUNT(*) FROM function_detail GROUP BY version_type, create_mode;
UPDATE `function_detail`
  SET `create_mode` = 1
  WHERE `version_type` = 2
    AND `create_mode` = 0;
