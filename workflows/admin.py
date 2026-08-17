from django.contrib import admin
from .models import Workflow, WorkflowNode, WorkflowEdge, WorkflowInstance, WorkflowExecution


class WorkflowNodeInline(admin.TabularInline):
    model = WorkflowNode
    extra = 1
    fields = ['node_id', 'node_type', 'label', 'position_x', 'position_y']


class WorkflowEdgeInline(admin.TabularInline):
    model = WorkflowEdge
    extra = 1
    fields = ['edge_id', 'source_node', 'target_node', 'label', 'expression']


@admin.register(Workflow)
class WorkflowAdmin(admin.ModelAdmin):
    list_display = ['name', 'version', 'is_active', 'created_at', 'updated_at']
    list_filter = ['is_active', 'version']
    search_fields = ['name', 'description']
    inlines = [WorkflowNodeInline, WorkflowEdgeInline]


@admin.register(WorkflowInstance)
class WorkflowInstanceAdmin(admin.ModelAdmin):
    list_display = ['workflow', 'tenant', 'status', 'current_node', 'started_at', 'completed_at']
    list_filter = ['status', 'workflow']
    search_fields = ['instance_id']
    readonly_fields = ['instance_id', 'context', 'output_data']


@admin.register(WorkflowExecution)
class WorkflowExecutionAdmin(admin.ModelAdmin):
    list_display = ['node_id', 'node_type', 'status', 'started_at', 'completed_at']
    list_filter = ['status', 'node_type']
    readonly_fields = ['execution_id', 'input_data', 'output_data']
