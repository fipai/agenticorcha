from django.db import models
import uuid
import json


class Workflow(models.Model):
    """
    工作流模板 - 定义一个工作流的结构
    """
    NODE_TYPE_CHOICES = [
        ('start', '开始'),
        ('agent', 'AI 代理'),
        ('condition', '条件分支'),
        ('http', 'HTTP 请求'),
        ('delay', '延时'),
        ('transform', '数据转换'),
        ('end', '结束'),
    ]

    tenant = models.ForeignKey(
        'tenants.Tenant',
        on_delete=models.CASCADE,
        related_name='workflows',
        verbose_name='所属租户'
    )
    
    name = models.CharField('工作流名称', max_length=100)
    description = models.TextField('描述', blank=True)
    graph_data = models.JSONField(
        '流程图数据', 
        default=dict,
        help_text='React Flow 导出的流程图 JSON'
    )
    is_active = models.BooleanField('是否激活', default=True)
    version = models.CharField('版本', max_length=20, default='1.0.0')
    created_at = models.DateTimeField('创建时间', auto_now_add=True)
    updated_at = models.DateTimeField('更新时间', auto_now=True)

    class Meta:
        verbose_name = '工作流'
        verbose_name_plural = '工作流'
        ordering = ['-created_at']

    def __str__(self):
        return f"{self.name} (v{self.version})"


class WorkflowNode(models.Model):
    """
    工作流节点 - 流程图中的每个节点
    """
    NODE_TYPE_CHOICES = [
        ('start', '开始'),
        ('agent', 'AI 代理'),
        ('condition', '条件分支'),
        ('http', 'HTTP 请求'),
        ('delay', '延时'),
        ('transform', '数据转换'),
        ('end', '结束'),
    ]

    workflow = models.ForeignKey(
        Workflow,
        on_delete=models.CASCADE,
        related_name='nodes',
        verbose_name='所属工作流'
    )
    
    node_id = models.CharField('节点ID', max_length=100, help_text='唯一标识符')
    node_type = models.CharField('节点类型', max_length=20, choices=NODE_TYPE_CHOICES)
    label = models.CharField('显示名称', max_length=100)
    position_x = models.IntegerField('X坐标', default=0)
    position_y = models.IntegerField('Y坐标', default=0)
    
    # 节点配置
    config = models.JSONField('节点配置', default=dict, blank=True)
    """
    不同节点类型的 config 结构:
    - agent: {"agent_id": "xxx", "prompt": "..."}
    - condition: {"field": "status", "operator": "eq", "value": "success"}
    - http: {"url": "...", "method": "POST", "headers": {}, "body": "..."}
    - delay: {"seconds": 60}
    - transform: {"expression": "input.get('key')"}
    """
    
    # 条件分支配置
    conditions = models.JSONField('条件配置', default=list, blank=True)
    """
    [
        {"label": "成功", "expression": "result.success == true"},
        {"label": "失败", "expression": "result.success == false"}
    ]
    """
    
    # Agent 关联
    agent = models.ForeignKey(
        'agents.Agent',
        on_delete=models.SET_NULL,
        null=True,
        blank=True,
        related_name='workflow_nodes',
        verbose_name='关联代理'
    )

    class Meta:
        verbose_name = '工作流节点'
        verbose_name_plural = '工作流节点'
        unique_together = ['workflow', 'node_id']

    def __str__(self):
        return f"{self.label} ({self.node_type})"


class WorkflowEdge(models.Model):
    """
    工作流连线 - 节点之间的连接关系
    """
    workflow = models.ForeignKey(
        Workflow,
        on_delete=models.CASCADE,
        related_name='edges',
        verbose_name='所属工作流'
    )
    
    edge_id = models.CharField('连线ID', max_length=100)
    source_node = models.CharField('源节点ID', max_length=100)
    target_node = models.CharField('目标节点ID', max_length=100)
    
    # 条件标签 (用于条件分支)
    label = models.CharField('条件标签', max_length=100, blank=True)
    expression = models.CharField('表达式', max_length=500, blank=True)

    class Meta:
        verbose_name = '工作流连线'
        verbose_name_plural = '工作流连线'
        unique_together = ['workflow', 'edge_id']

    def __str__(self):
        return f"{self.source_node} -> {self.target_node}"


class WorkflowInstance(models.Model):
    """
    工作流实例 - 实际运行时的工作流
    """
    STATUS_CHOICES = [
        ('pending', '待执行'),
        ('running', '运行中'),
        ('completed', '已完成'),
        ('failed', '失败'),
        ('cancelled', '已取消'),
        ('paused', '已暂停'),
    ]

    instance_id = models.UUIDField('实例ID', primary_key=True, default=uuid.uuid4, editable=False)
    workflow = models.ForeignKey(
        Workflow,
        on_delete=models.CASCADE,
        related_name='instances',
        verbose_name='工作流模板'
    )
    tenant = models.ForeignKey(
        'tenants.Tenant',
        on_delete=models.CASCADE,
        related_name='workflow_instances',
        verbose_name='所属租户'
    )
    
    status = models.CharField('状态', max_length=20, choices=STATUS_CHOICES, default='pending')
    input_data = models.JSONField('输入数据', default=dict)
    output_data = models.JSONField('输出数据', default=dict, blank=True)
    current_node = models.CharField('当前节点', max_length=100, blank=True)
    context = models.JSONField('执行上下文', default=dict, blank=True)
    
    started_at = models.DateTimeField('开始时间', blank=True, null=True)
    completed_at = models.DateTimeField('完成时间', blank=True, null=True)
    created_at = models.DateTimeField('创建时间', auto_now_add=True)

    class Meta:
        verbose_name = '工作流实例'
        verbose_name_plural = '工作流实例'
        ordering = ['-created_at']

    def __str__(self):
        return f"{self.workflow.name} ({self.status})"


class WorkflowExecution(models.Model):
    """
    执行记录 - 每次节点执行的记录
    """
    STATUS_CHOICES = [
        ('pending', '待执行'),
        ('running', '执行中'),
        ('success', '成功'),
        ('failed', '失败'),
        ('skipped', '跳过'),
    ]

    instance = models.ForeignKey(
        WorkflowInstance,
        on_delete=models.CASCADE,
        related_name='executions',
        verbose_name='工作流实例'
    )
    
    execution_id = models.UUIDField('执行ID', primary_key=True, default=uuid.uuid4, editable=False)
    node_id = models.CharField('节点ID', max_length=100)
    node_type = models.CharField('节点类型', max_length=20)
    status = models.CharField('状态', max_length=20, choices=STATUS_CHOICES, default='pending')
    
    input_data = models.JSONField('输入数据', default=dict)
    output_data = models.JSONField('输出数据', default=dict, blank=True)
    error_message = models.TextField('错误信息', blank=True)
    
    started_at = models.DateTimeField('开始时间', blank=True, null=True)
    completed_at = models.DateTimeField('完成时间', blank=True, null=True)

    class Meta:
        verbose_name = '执行记录'
        verbose_name_plural = '执行记录'
        ordering = ['-started_at']

    def __str__(self):
        return f"{self.node_id} ({self.status})"
