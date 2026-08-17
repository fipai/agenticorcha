from django.db import models


class Agent(models.Model):
    """
    代理模型 - 每个租户独立
    """
    AGENT_TYPE_CHOICES = [
        ('planner', '规划器'),
        ('worker', '工作者'),
        ('evaluator', '评估器'),
        ('matcher', '匹配器'),
    ]
    
    STATUS_CHOICES = [
        ('idle', '空闲'),
        ('busy', '忙碌'),
        ('offline', '离线'),
    ]
    
    # 租户关联
    tenant = models.ForeignKey(
        'tenants.Tenant',
        on_delete=models.CASCADE,
        related_name='agents',
        verbose_name='所属租户'
    )
    
    name = models.CharField('名称', max_length=100)
    agent_type = models.CharField('类型', max_length=20, choices=AGENT_TYPE_CHOICES)
    config = models.JSONField('配置', default=dict, blank=True)
    is_active = models.BooleanField('是否激活', default=True)
    status = models.CharField('状态', max_length=20, choices=STATUS_CHOICES, default='idle')
    capabilities = models.JSONField('能力', default=list, blank=True)
    location = models.JSONField('位置', default=dict, blank=True)
    availability = models.JSONField('可用性', default=dict, blank=True)
    created_at = models.DateTimeField('创建时间', auto_now_add=True)
    updated_at = models.DateTimeField('更新时间', auto_now=True)
    
    class Meta:
        verbose_name = '代理'
        verbose_name_plural = '代理'
        ordering = ['-created_at']
    
    def __str__(self):
        return f"{self.name} ({self.agent_type})"
