-- [2026-07-27] 知识库-企业归属留存企业全名，供管理端复查回显
ALTER TABLE `knowledge_base_enterprise`
  ADD COLUMN `enterprise_name` varchar(200) NOT NULL DEFAULT '' COMMENT '企业全名（绑定快照，供回显）' AFTER `enterprise_id`;
