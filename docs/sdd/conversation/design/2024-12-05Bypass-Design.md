## agenticorcha-console-service znt消息链路数字人旁路方案设计 2024-12-05

> 📋 **历史文档**：旁路业务语义仍有效；连接管理 today 为 `SseEmitterServer` + `SSEChannel.BYPASS`（**无** `SseEmitterBypassServer`）。当前 SDD 见 [conversation/README.md](../../README.md) 与 [sse/README.md](../../../sse/README.md)。

### 一、方案目的
    1、支撑企联网web及客户端数字人对话提高返回速度，支持流式返回
    2、多通道实现流式返
    （1）kimi通道
    （2）猪小慧2.0
### 二、方案关键点及网络方案
#### （一）关键点
    1、agenticorcha-console-service 建立SSE连接旁路连接管理，实现流式推送
    （1）1次问题建立1次连接，1次问答使用
    （2）使用question_id 作为连接id标识
    2、对话请求格式定义方式---见下部
    3、消息推送格式定义保持与现在智农通回调参数一致（补充细节点）
    4、消息记录存储仍使用现今智农通消息体系
    5、各通道实现流式请求协议。
    （1）猪小慧2.0通道不支持，需要建立流式返回协议及对接
    （2）kimi通道支持，需要对接
    （3）dify通道支持，需要对接
    6、数字人管理增加，流式开启配置
#### （二）、网络方案
    1、旁路连接：采用专用域名 sse.nxin.com
    2、nginx 反向代理，指定路径-> 转发到agenticorcha-console-service 服务

### 三、消息服务架构图
![znt-message-architecture-diagram.jpg](../../channel/znt/assets/znt-message-architecture-diagram.jpg)


### 四、详细设计2024-12-5
#### （一）、入参-旁路流式
    {
    "sender":"",
    "messages":{ "title" : "你好"，"payload":""},
    "boId":"1673225",
    "code":"safasfsfsadf",
    "type":"4",
    "systemId": 1,
    "conversation_id":"alsdjfklasjdfklasjdflsad",
    "question_id":"d39ee993638276fafab069dc5022aaea988f41b1"
    }
    
    1、messages 问话
    2、code 数字人code
    3、type  3-数字人类型
    4、systemId  系统id
    5、conversation_id 会话id
    6、question_id 问题id  ----  串联消息链路

#### （二）、流式回复消息定义格式
    {"event":"start","time":1729495776,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae"}
    {"event":"caption","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","human_code":"as-sdi88zk4rf","version":"","type":"text","content":"生成中","positoin":6,"createTime":1729495671"}
    {"event":"generating","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","human_code":"as-sdi88zk4rf","version":"","type":"text","content":"","positoin":6,"createTime":1729495671"}
    {"event": "reply", "question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae,"human_code":"as-sdi88zk4rf","version":"","type":"text","content":"","positoin":6,"createTime":1729495671"}
    {"event":"end","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae"}

    2）猪小慧2.0流式回复格式
    {"type":"start","time":1729495776,“feedback_id”:"111","question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae"}
    //标记：
    {
     "type":"caption",     
     “feedback_id”:"111",
     "conversation_id":"***********"
     "content":"整体分析开始"
    }
    //流式生成：
    {
    "type":"generating",   
    “feedback_id”:"111",
    "conversation_id":"***********"
    "content":"整体分析开始"
    "content_type":"text"
    }
    //回复-整体：
    {
     "type":"reply",     
     “feedback_id”:"111",
     "conversation_id":"***********"
     "content":"请输入分析周期"
     “constraint”:[ //约束列表
	     {
	     "title": "选择日期",
	      "payload": "/time"
	     }
       ]，
    "content_type":"text"
    }
    // file_end
    {
     “feedback_id”:"111",
     "conversation_id":"***********"
     "type":"file_end",     
     "content":"url"
     "content_type":"pdf"
    }
    //结束
    {"type":"end","time":1729495675,“feedback_id”:"111","question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae"}
    {
     “feedback_id”:"111",
     "conversation_id":"***********"
     "type":"finish",
     "content":"finish"
    }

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
    pdf

#### （三）、旁路方案任务细节
#####    1、znt-web服务 ---金相龙
    （1）支持前端传递question_id，使用唯一question_id，串联旁路消息链路
#####    2、数字人管理增加开启流式配置；
    （1）开启流式配置项管理  --- 文永远
#####    3、agenticorcha-console-service 建立旁路流式消息推送机制， ---孙凌俊
    （1）建立连接，流式推送。1次问题建立1次连接。有效时长180秒
    （2）消息格式可维持与znt消息链路格式相同（包括：标记、流式生成--新增、回复-覆盖流式、文件回复、结束）复杂性较高？
#####    4、各通道支持流式请求协议
    （1） 猪小慧2.0通道不支持，需要建立流式返回协议及对接，使用flask 样例： ---易有涛/许峰峰
            @self.blue_print.route('/tool/chatgpt/stream_qa', methods=['POST'])
        def chatgpt_stream_qa():
	        from flask import request, Response
            '''ChatGPT Prompt'''
            logger.info('ChatGPT Prompt')
            openai.api_key = "自己的key"
            messages = request.json.get('messages', [])
            response = openai.ChatCompletion.create(
                model="gpt-3.5-turbo",
                messages=messages,
                temperature=0.7,
                stream=True,
                timeout=20
            )
            def generate():
                for trunk in response:
                    yield json.dumps(trunk) + '\n'
            headers = {
                'Content-Type': 'text/event-stream',
                'Cache-Control': 'no-cache',
                'X-Accel-Buffering': 'no',
            }
            return Response(generate(), mimetype="text/event-stream", headers=headers)

        方式一：
        import requests
        
        def send_stream_data(url, data):
        # 将数据转换为生成器，实现流式发送
        def generate():
        for line in data:
        yield line.encode('utf-8')
        
            # 发送流式请求
            response = requests.post(url, data=generate(), stream=True)
            
            # 检查响应状态
            if response.status_code == 200:
                print("Data sent successfully!")
            else:
                print(f"Failed to send data. Status code: {response.status_code}")
                print(response.text)
        
        if __name__ == "__main__":
        # 目标URL
        url = "http://localhost:8080/api/stream"
        
            # 模拟流式数据
            data = [
                "line1\n",
                "line2\n",
                "line3\n",
                "这是中文数据\n",
                "end of stream"
            ]
            
            # 发送数据
            send_stream_data(url, data)
        
        方式二：
        import http.client
        
        def send_stream_data_low_level(url, data):
        # 解析URL
        conn = http.client.HTTPConnection("localhost", 8080)
        
            # 发送请求头
            headers = {
                "Content-Type": "text/plain",
                "Transfer-Encoding": "chunked"
            }
            
            conn.putrequest("POST", "/api/stream")
            for key, value in headers.items():
                conn.putheader(key, value)
            conn.endheaders()
            
            # 发送流式数据
            for chunk in data:
                chunk_bytes = chunk.encode('utf-8')
                conn.send(f"{len(chunk_bytes):X}\r\n".encode())
                conn.send(chunk_bytes)
                conn.send(b"\r\n")
            
            # 结束流
            conn.send(b"0\r\n\r\n")
            
            # 获取响应
            response = conn.getresponse()
            print(f"Status: {response.status}")
            print(f"Response: {response.read().decode('utf-8')}")
            conn.close()
        
        if __name__ == "__main__":
        # 模拟流式数据
        data = [
        "line1\n",
        "line2\n",
        "line3\n",
        "这是低级API流式数据\n",
        "end of stream"
        ]

#####    5、前端web+客户端：建立旁路流式连接及消息处理机制 ---魏泽华
    （1）由前端生成question_id;
    （2）根据数字人是否开启流式，来判断是否建立了旁路；
    （3）开始流式：先建立旁路连接，再发送请求消息。并标识此次请求消息不在处理原ZNT链路推送消息，标识消除通过接到原推送finish消息删除。
    （4）建立旁路流式连接消息处理机制。实现标记，流式回复，整体回复，并存效果。
    （5）普通消息模式、全屏模式、沉浸式模式（3D）
    （6）markedown格式流式显示问题
#####    6、agenticorcha-console-service 对接各通道流式返回协议  ---
     （1）猪小慧2.0通道不支持，需要建立流式返回协议及对接，整合流式返回全部内容，推送ZNT消息链路（保持原数据推送）。
     （2）kimi通道支持，需要对接
     （3）dify通道支持，需要对接
