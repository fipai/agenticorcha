drop table knowledge_base


insert into `knowledge_base` ( `knowledge_name`, `knowledge_title`, `encode_title_only`, `form_code`, `form_type`, `create_name`, `create_by`, `update_name`, `update_by`, `create_time`, `update_time`, `status`) values('fragmented_knowledge','碎片知识','1','','3','李玉福','31315','李玉福','31315','2023-11-15 17:57:21','2023-11-20 15:41:36','1');
insert into `knowledge_base` ( `knowledge_name`, `knowledge_title`, `encode_title_only`, `form_code`, `form_type`, `create_name`, `create_by`, `update_name`, `update_by`, `create_time`, `update_time`, `status`) values('nxin_knowledge','农信知识','1','','3','李玉福','31315','李玉福','31315','2023-11-15 17:56:41','2023-11-20 15:41:25','1');
insert into `knowledge_base` ( `knowledge_name`, `knowledge_title`, `encode_title_only`, `form_code`, `form_type`, `create_name`, `create_by`, `update_name`, `update_by`, `create_time`, `update_time`, `status`) values('pig_disease','猪病知识','0','','3','李玉福','31315','李玉福','31315','2023-11-15 17:57:00','2023-11-20 15:41:32','1');
insert into `knowledge_base` ( `knowledge_name`, `knowledge_title`, `encode_title_only`, `form_code`, `form_type`, `create_name`, `create_by`, `update_name`, `update_by`, `create_time`, `update_time`, `status`) values('pig_farm','猪场知识','0','','3','李玉福','31315','李玉福','31315','2023-11-15 17:57:38','2023-11-20 15:41:42','1');
insert into `knowledge_base` ( `knowledge_name`, `knowledge_title`, `encode_title_only`, `form_code`, `form_type`, `create_name`, `create_by`, `update_name`, `update_by`, `create_time`, `update_time`, `status`) values('table_links','参考链接','1','','3','李玉福','31315','李玉福','31315','2023-11-15 17:55:53','2023-11-20 15:41:15','1');
drop table  digital_knowledge




insert into `sys_menu` (`id`, `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`, `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`, `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`, `create_by`, `update_by`, `create_time`, `update_time`, `remark`) values('70','知识库管理','1','1','37','redis-list','knowledgeIndex','digital/knowledge/index','','','0','0','1','2','6','0','','2311021614110000150','','1','31315','31315','2023-11-02 16:14:32','2023-11-02 16:21:15','');
insert into `sys_menu` (`id`, `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`, `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`, `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`, `create_by`, `update_by`, `create_time`, `update_time`, `remark`) values('71','知识库(新增)','1','1','70','','','','knowledge:common:add','','0','0','1','3','1','0','',NULL,'2311021614110000150:2','1','31315','31315','2023-11-02 16:16:52','2023-11-02 16:20:23','');
insert into `sys_menu` (`id`, `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`, `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`, `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`, `create_by`, `update_by`, `create_time`, `update_time`, `remark`) values('72','知识库(编辑)','1','1','70','','','','knowledge:common:edit','','0','0','1','3','2','0','',NULL,'2311021614110000150:8','1','31315','31315','2023-11-02 16:18:18','2023-11-02 16:20:32','');
insert into `sys_menu` (`id`, `title`, `platform_id`, `forward`, `parent_id`, `icon`, `path`, `component`, `permission`, `query`, `hidden`, `no_cache`, `is_open`, `type`, `sort`, `is_link`, `link_url`, `qlw_menu_id`, `pc_code`, `status`, `create_by`, `update_by`, `create_time`, `update_time`, `remark`) values('73','知识库(删除)','1','1','70','','','','knowledge:common:remove','','0','0','1','3','3','0','',NULL,'2311021614110000150:4','1','31315','31315','2023-11-02 16:18:20','2023-11-02 16:20:36','');



insert into `digital_knowledge` (`human_id`, `knowledge_id`, `knowledge_name`, `create_by`, `create_time`, `update_by`, `update_time`, `status`) values('2','9','pig_disease','1787161','2023-11-16 09:32:57','1787161','2023-11-16 09:32:57','1');
insert into `digital_knowledge` (`human_id`, `knowledge_id`, `knowledge_name`, `create_by`, `create_time`, `update_by`, `update_time`, `status`) values('2','10','fragmented_knowledge','1787161','2023-11-16 09:32:58','1787161','2023-11-16 09:32:58','1');
insert into `digital_knowledge` (`human_id`, `knowledge_id`, `knowledge_name`, `create_by`, `create_time`, `update_by`, `update_time`, `status`) values('2','11','pig_farm','1787161','2023-11-16 09:32:59','1787161','2023-11-16 09:32:59','1');
insert into `digital_knowledge` (`human_id`, `knowledge_id`, `knowledge_name`, `create_by`, `create_time`, `update_by`, `update_time`, `status`) values('2','8','nxin_knowledge','1787161','2023-11-16 09:40:19','1787161','2023-11-16 09:40:19','1');
insert into `digital_knowledge` (`human_id`, `knowledge_id`, `knowledge_name`, `create_by`, `create_time`, `update_by`, `update_time`, `status`) values('2','7','table_links','1787161','2023-11-16 09:42:19','1787161','2023-11-16 09:42:19','1');
