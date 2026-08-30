# GIGC 聊天机器人服务

> ⚠️ **已归档（legacy）**：本文写于 2023 年，技术栈为 Spring Boot **2.6.11 / JDK 17**，**不得**作为当前 SDD 依据。请参阅 [code-baseline.md](../../architecture/code-baseline.md) 与 [项目设计文档](../../../项目设计文档.md)。

## 一、需求分析 OR 背景介绍
2023年大语言模型发展推动农信业务交互模式创新发展及应用。

方案一：ES搜索集成；权限集成；业务接口集成
#### 测试环境账号： http://datakibana.p.nxin.com/  账号：elastic	密码：ScRNEtISPM34COau

## 二、架构设计
### 1.系统技术层次应用架构图
![img.png](../../architecture/assets/img.png)
说明：

## 三、技术选型分析
项目技术选型基本原则：遵照公司技术架构体系规范 

### 1. 后端服务框架：Spring Boot 2.6.11   JDK17

### 2. 缓存：Redis

### 3. 数据库：Mysql8.0  ES  




## 四、核心流程或逻辑说明
### 1、rasa 调用流程说明
#### 1） sender  生成规则：boid_业务id_场景
                         用户id_公众号id_1
         场景定义：1-公众号；2-
## 五、数据库设计

[数据表的设计](agenticorcha-console-service2023-10-13.sql)


## 六、外部接口

### （一）.权限中心接口：

#### 1、获取已授权集团或企业列表接口---用户切换平台
参数：用户、业务线
https://gateway-admin.t.nxin.com/docs/permission/user.power.enterbytag.list
#### 2、切换当前人企业的接口
参数：用户、企业/集团
https://open.t.nxin.com/api/nxin.qlw.home.ente.switch/1.0

#### 3、拉取当前企业当前人、业务线有权限的菜单结构
参数：用户、业务线、企业/集团
1）TODO :补充菜单其它参数
https://open.t.nxin.com/api/nxin.permission.permission.menulist.bytabtag.list/1.0?boid=25788&enterpriseid=634086739144001721&iplat=1&tagids=2302091727400000109  无结构的

#### 4、按指定上级目录获取次级目录--发布使用（暂无-需开发）
参数：上级目录id(固定)
待开发 优先
所有1/2级
https://open.t.nxin.com/api/nxin.permission.menu.twofloor.list/1.0
#### 5.数据权限接口-----给数据分析师使用(限定数据权限)
配置用户数据权限功能----有


#### 6.发布接口



#### 8、校验用户权限
http://open.i.t.nxin.com/inner/api/nxin.permission.permission.list.check/1.0?menulist=201512288505836822&boid=25788&enterpriseid=634086739144001721&groupID=957025251000000&open_req_src=qlw-base

{
"code":0,
"data":"99679"
}


## 七、规划
### 一期目标:  时间：2023-4-5---- 2023-4-11 1周
#### 1.项目框架建立
#### 2.完成养es 搜索集成、数据模式准备
#### 3.完成 业务对接模拟

### 二期目标: 时间：2023-4-11---- 2023-4-30 3周
#### 1.
#### 2.
#### 3. 

## 八、组织人员
### 项目规划：潘哲信
### 项目成员：孙凌俊、文永远、金相龙



## 九.项目仓库

1.后端：http://gitlab.nxin.com/qlw16601168186/nxin-search-service.git


## 十.域名
1.前台： bms.nxin.com
1.服务： chatapi.nxin.com
其他需要补充说明的内容