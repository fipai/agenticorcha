-- 数字人绑定的语音
ALTER TABLE digital_human ADD COLUMN voice INT DEFAULT 0 COMMENT '度小美=0(默认)，度小宇=1，度逍遥（基础）=3，度丫丫=4' AFTER `search_rule`