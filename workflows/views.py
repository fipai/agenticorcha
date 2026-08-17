"""
工作流可视化编辑器视图
"""
from django.shortcuts import render, get_object_or_404
from django.http import JsonResponse
from django.views.decorators.http import require_http_methods
from django.contrib.admin.views.decorators import staff_member_required
from django.utils.decorators import method_decorator
from django.views import View

from .models import Workflow, WorkflowNode, WorkflowEdge, WorkflowInstance, WorkflowExecution


@staff_member_required
def workflow_editor(request, workflow_id=None):
    """工作流编辑器页面"""
    workflow = None
    nodes_json = []
    edges_json = []
    
    if workflow_id:
        workflow = get_object_or_404(Workflow, id=workflow_id)
        
        # 构建 React Flow 数据
        for node in workflow.nodes.all():
            nodes_json.append({
                'id': node.node_id,
                'type': 'default',
                'position': {'x': node.position_x, 'y': node.position_y},
                'data': {
                    'label': node.label,
                    'nodeType': node.node_type,
                    'config': node.config or {},
                }
            })
        
        for edge in workflow.edges.all():
            edges_json.append({
                'id': edge.edge_id,
                'source': edge.source_node,
                'target': edge.target_node,
                'type': 'smoothstep',
                'animated': True,
                'label': edge.label,
            })
    
    # 获取所有可用的 Agent
    from core.agents.models import Agent
    agents = Agent.objects.filter(is_active=True)
    agents_json = [{'id': a.id, 'name': a.name, 'type': a.agent_type} for a in agents]
    
    return render(request, 'workflows/editor.html', {
        'workflow': workflow,
        'workflow_id': workflow_id,
        'nodes_json': nodes_json,
        'edges_json': edges_json,
        'agents_json': agents_json,
    })


@staff_member_required
def workflow_list(request):
    """工作流列表页面"""
    workflows = Workflow.objects.all()
    return render(request, 'workflows/list.html', {
        'workflows': workflows,
    })


@staff_member_required
def workflow_detail(request, workflow_id):
    """工作流详情 + 执行历史"""
    workflow = get_object_or_404(Workflow, id=workflow_id)
    instances = workflow.instances.all()[:20]
    
    # 获取节点和边的数据
    nodes = workflow.nodes.all()
    edges = workflow.edges.all()
    
    return render(request, 'workflows/detail.html', {
        'workflow': workflow,
        'instances': instances,
        'nodes': nodes,
        'edges': edges,
    })


@staff_member_required
def workflow_execution_detail(request, instance_id):
    """执行实例详情 - 展示每个节点的执行状态"""
    instance = get_object_or_404(WorkflowInstance, instance_id=instance_id)
    executions = instance.executions.all().order_by('started_at')
    
    return render(request, 'workflows/execution_detail.html', {
        'instance': instance,
        'executions': executions,
    })


@require_http_methods(["GET", "POST"])
@staff_member_required
def workflow_save(request):
    """保存工作流 (从 React Flow 导入)"""
    import json
    
    if request.method == 'POST':
        data = json.loads(request.body)
        
        workflow_id = data.get('workflow_id')
        name = data.get('name', '未命名工作流')
        description = data.get('description', '')
        
        if workflow_id:
            workflow = get_object_or_404(Workflow, id=workflow_id)
            workflow.name = name
            workflow.description = description
        else:
            from tenants.models import Tenant
            # 获取第一个租户
            tenant = Tenant.objects.first()
            workflow = Workflow.objects.create(
                tenant=tenant,
                name=name,
                description=description
            )
        
        # 清空旧的节点和边
        workflow.nodes.all().delete()
        workflow.edges.all().delete()
        
        # 保存节点
        nodes_data = data.get('nodes', [])
        node_map = {}  # 旧的 node_id -> 新的 node_id
        
        for node_data in nodes_data:
            node_id = node_data.get('id')
            node_type = node_data.get('type', 'agent')
            label = node_data.get('data', {}).get('label', node_id)
            position = node_data.get('position', {})
            
            # 获取配置
            node_config = node_data.get('data', {})
            
            workflow_node = WorkflowNode.objects.create(
                workflow=workflow,
                node_id=node_id,
                node_type=node_type,
                label=label,
                position_x=position.get('x', 0),
                position_y=position.get('y', 0),
                config=node_config,
            )
            node_map[node_id] = workflow_node
        
        # 保存边
        edges_data = data.get('edges', [])
        for edge_data in edges_data:
            edge_id = edge_data.get('id')
            source = edge_data.get('source')
            target = edge_data.get('target')
            label = edge_data.get('data', {}).get('label', '')
            
            WorkflowEdge.objects.create(
                workflow=workflow,
                edge_id=edge_id,
                source_node=source,
                target_node=target,
                label=label,
            )
        
        # 保存 React Flow 原始数据
        workflow.graph_data = data
        workflow.save()
        
        return JsonResponse({'success': True, 'workflow_id': workflow.id})
    
    return JsonResponse({'error': 'Invalid method'}, status=405)


@require_http_methods(["POST"])
@staff_member_required
def workflow_run(request):
    """执行工作流"""
    import json
    from .executor import WorkflowExecutor
    
    data = json.loads(request.body)
    workflow_id = data.get('workflow_id')
    input_data = data.get('input_data', {})
    
    workflow = get_object_or_404(Workflow, id=workflow_id)
    
    # 创建实例
    instance = WorkflowInstance.objects.create(
        workflow=workflow,
        tenant=workflow.tenant,
        input_data=input_data,
        status='pending',
    )
    
    # 执行
    executor = WorkflowExecutor(instance)
    result = executor.execute()
    
    return JsonResponse({
        'success': True,
        'instance_id': str(instance.instance_id),
        'status': instance.status,
        'result': result,
    })


@require_http_methods(["GET"])
@staff_member_required
def workflow_data(request, workflow_id):
    """获取工作流数据 (供前端 React Flow 使用)"""
    workflow = get_object_or_404(Workflow, id=workflow_id)
    
    # 如果有保存的 graph_data，直接返回
    if workflow.graph_data:
        return JsonResponse(workflow.graph_data)
    
    # 否则从节点和边构建
    nodes = []
    for node in workflow.nodes.all():
        nodes.append({
            'id': node.node_id,
            'type': node.node_type,
            'position': {'x': node.position_x, 'y': node.position_y},
            'data': {
                'label': node.label,
                **node.config,
            }
        })
    
    edges = []
    for edge in workflow.edges.all():
        edges.append({
            'id': edge.edge_id,
            'source': edge.source_node,
            'target': edge.target_node,
            'label': edge.label,
            'data': {'label': edge.label}
        })
    
    return JsonResponse({
        'nodes': nodes,
        'edges': edges,
    })
