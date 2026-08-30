-- [2026-06-22] function_property：从 process_desc 的 base64 tar 解析 SKILL.md frontmatter.description
ALTER TABLE `function_property`
  ADD COLUMN `skill_md_description` VARCHAR(500) NOT NULL DEFAULT ''
  COMMENT '标准版 SKILL.md frontmatter 的 description（从 process_desc 的 base64 tar 解析；version_type=2）'
  AFTER `process_desc`;
