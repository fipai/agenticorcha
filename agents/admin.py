from django.contrib import admin
from core.agents.models import Agent
from core.tasks.models import Task


@admin.register(Agent)
class AgentAdmin(admin.ModelAdmin):
    list_display = ['name', 'agent_type', 'status', 'is_active', 'created_at']
    list_filter = ['agent_type', 'status', 'is_active']
    search_fields = ['name']


@admin.register(Task)
class TaskAdmin(admin.ModelAdmin):
    list_display = ['task_id', 'agent', 'status', 'task_type', 'priority', 'created_at']
    list_filter = ['status', 'task_type', 'review_status']
    search_fields = ['task_id']
    readonly_fields = ['task_id']
