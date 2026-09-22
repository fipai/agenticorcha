-- 初始化标签类别和分类

-- (正反馈/负反馈)
INSERT INTO label_category(category_id,parent_id,system_id,`name`,create_by,update_by)VALUES(1,0,'chatbot-01','正反馈',1787410,1787410);
INSERT INTO label_category(category_id,parent_id,system_id,`name`,create_by,update_by)VALUES(2,0,'chatbot-01','负反馈',1787410,1787410);
-- 正反馈
INSERT INTO label_category(parent_id,system_id,`name`,create_by,update_by)VALUES(1,'chatbot-01','正确性',1787410,1787410);
INSERT INTO label_category(parent_id,system_id,`name`,create_by,update_by)VALUES(1,'chatbot-01','规范性',1787410,1787410);
INSERT INTO label_category(parent_id,system_id,`name`,create_by,update_by)VALUES(1,'chatbot-01','专业性',1787410,1787410);
INSERT INTO label_category(parent_id,system_id,`name`,create_by,update_by)VALUES(1,'chatbot-01','其他',1787410,1787410);
-- 负反馈
INSERT INTO label_category(parent_id,system_id,`name`,create_by,update_by)VALUES(2,'chatbot-01','理解问题有误',1787410,1787410);
INSERT INTO label_category(parent_id,system_id,`name`,create_by,update_by)VALUES(2,'chatbot-01','回复存在错误',1787410,1787410);
INSERT INTO label_category(parent_id,system_id,`name`,create_by,update_by)VALUES(2,'chatbot-01','存在违法有害信息',1787410,1787410);
INSERT INTO label_category(parent_id,system_id,`name`,create_by,update_by)VALUES(2,'chatbot-01','其他',1787410,1787410);
