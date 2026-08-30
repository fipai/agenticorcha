## agenticorcha-console-service 独立会话管理设计方案初稿

> 📋 **历史文档**：SSE 事件语义源头；实现已演进至 `SsePushServiceImpl`。JSON 示例中 `positoin` 为历史拼写错误，应为 `position`。当前 SDD 见 [../README.md](../../conversation/README.md) 与 [sse/README.md](../../sse/README.md)。

### 1、流程设计图

![img_1.png](../../architecture/assets/img_1.png)

### 2、补充说明 2024-09-03
    一、目的
    1、支撑心联网APP会话管理需求
    （1）单人与数字人对话
    （2）问答记录
    （3）支持流式消息生成推送
    （4）文本格式输出
    2、agenticorcha-console-service 支持与数字人对话场景
    （1）支持单人与数字人对话
    （2）支持多会话管理,会话（轮次）、问答
    （3）支持流式消息生成推送
    （4）独立消息体系
    （5）多格式支持（文本、图片、音频等）
    3、H5嵌入页面支持chatbot消息通道
    
    二、方案关键点
    1、SSE连接管理
    （1）方案一：1次打开，建立连接长期使用
    （2）方案二：1次问题建立1次连接，1次问答使用
    2、请求格式定义
    3、消息推送格式定义
    4、消息记录存储格式定义
    （1）模型需要的消息记录
    （2）用户问答记录
    （3）会话定义
    5、消息ID规则
    （1）问题ID产生规则
    （2）会话ID产生规则

### 3、网络方案
    1、采用专用域名 sse.nxin.com
    2、nginx 反向代理，指定路径-> 转发到agenticorcha-console-service 服务

## 2024-10-21 详细设计
### 一、入参
    {
    "sender":"",
    "messages":{ "title" : "你好"，"payload":""},
    "boId":"1673225",
    "code":"safasfsfsadf",
    "type":"3",
    "systemId": 164,
    "conversation_id":"alsdjfklasjdfklasjdflsad"
    }
    
    1、messages 问话
    2、code 数字人code
    3、type  3-数字人类型
    4、systemId  系统id
    5、conversation_id 会话id

### 二、SSE回复消息定义
    {"event":"start","time":1729495776,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae"}
    {"event":"caption","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","human_code":"as-sdi88zk4rf","version":"","type":"text","content":"生成中","positoin":6,"createTime":1729495671"}
    {"event":"generating","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","human_code":"as-sdi88zk4rf","version":"","type":"text","content":"","positoin":6,"createTime":1729495671"}
    {"event": "reply", "question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae,"human_code":"as-sdi88zk4rf","version":"","type":"text","content":"","positoin":6,"createTime":1729495671"}
    {"event":"end","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae"}

    1、event 消息类型
    start      ---连接建立/回复开始
    caption    ---标记类型回复
    generating ---流式回复内容
    reply      ---整体回复内容
    end        ---回复结束/连接移除
    
    2、type 内容类型
    text
    html
    markdown
    video
    img
    3、time 消息产生时间戳
    
    4、question_id 问话id
    
    5、conversation_id 会话id
    
    6、human_code 数字人code
    
    7、position 问题在会话中的时序位置
    
    8、createTime 问题产生时间

### 三、聊天记录数据库设计

    CREATE TABLE `chat_message_history` (
    `id` bigint unsigned NOT NULL AUTO_INCREMENT,
    `user_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '用户ID',
    `human_code` varchar(25)  NOT NULL COMMENT '数字人识别码 dh type 202307131200 00001',
    `role_type` int NOT NULL DEFAULT '1' COMMENT '通道类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi 5-report 6-zxh2.0',
    `question_id` varchar(50) NOT NULL COMMENT '问题id',
    `conversation_id` varchar(50) NOT NULL COMMENT '消息会话/轮次',
    `content` MEDIUMTEXT NOT NULL COMMENT '聊天记录',
    `position` int(4) DEFAULT 1 COMMENT '序号',
    `system_id` int NOT NULL DEFAULT '1' COMMENT '系统id',
    `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
    `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id_conversation_id` (`user_id`,`conversation_id`),
    KEY `idx_create_time` (`create_time`)
    ) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='聊天记录'

    CREATE TABLE `chat_message_conversation` (
    `id` bigint unsigned NOT NULL AUTO_INCREMENT,
    `conversation_id` varchar(50) NOT NULL COMMENT '消息会话/轮次',
    `user_id` bigint unsigned NOT NULL DEFAULT '0' COMMENT '用户ID',
    `human_code` varchar(25)  NOT NULL COMMENT '数字人识别码 dh type 202307131200 00001',
    `title` varchar(100) NOT NULL COMMENT '轮次标题 截取第一个问题前100',
    `role_type` int NOT NULL DEFAULT '1' COMMENT '通道类型：0-解答型, 1-分析型，2-规则型,3-dify,4-kimi 5-report 6-zxh2.0',
    `system_id` int NOT NULL DEFAULT '1' COMMENT '系统id',
    `status` tinyint(1) DEFAULT '1' COMMENT '状态：0-删除,1-正常',
    `create_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    `update_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id_human_code` (`user_id`,`human_code`),
    KEY `idx_create_time` (`create_time`)
    ) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话表'