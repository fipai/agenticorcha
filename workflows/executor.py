"""
工作流执行器 - 负责执行工作流实例
"""
import json
import logging
from datetime import datetime
from typing import Optional, Dict, Any, List
from django.utils import timezone
from workflows.safe_eval import safe_eval_expression

logger = logging.getLogger(__name__)


class WorkflowExecutor:
    """
    工作流执行器 - 遍历执行工作流节点
    """
    
    def __init__(self, instance, dry_run: bool = False):
        self.instance = instance
        self.dry_run = dry_run
        self.workflow = instance.workflow
        
        # 加载节点和连线
        self.nodes = {n.node_id: n for n in self.workflow.nodes.all()}
        self.edges = list(self.workflow.edges.all())
        
        # 构建节点关系图
        self.node_next = {}  # node_id -> [(next_node_id, condition), ...]
        self._build_graph()
    
    def _build_graph(self):
        """构建节点关系图"""
        for edge in self.edges:
            if edge.source_node not in self.node_next:
                self.node_next[edge.source_node] = []
            
            self.node_next[edge.source_node].append({
                'target': edge.target_node,
                'label': edge.label,
                'expression': edge.expression
            })
        
        # 找到起始节点
        self.start_node = None
        for node_id, node in self.nodes.items():
            if node.node_type == 'start':
                self.start_node = node_id
                break
    
    def execute(self) -> Dict[str, Any]:
        """
        执行工作流实例
        """
        if self.dry_run:
            logger.info(f"[Dry Run] 执行工作流: {self.workflow.name}")
            return {'status': 'dry_run', 'message': 'Dry run mode'}
        
        self.instance.status = 'running'
        self.instance.started_at = timezone.now()
        self.instance.save()
        
        try:
            # 从起始节点开始执行
            current_node_id = self.start_node
            
            while current_node_id:
                logger.info(f"执行节点: {current_node_id}")
                
                # 执行当前节点
                result = self._execute_node(current_node_id)
                
                # 更新上下文
                self.instance.context[ current_node_id] = result.get('output', {})
                self.instance.current_node = current_node_id
                self.instance.save()
                
                # 根据执行结果决定下一步
                if result['status'] == 'failed':
                    self.instance.status = 'failed'
                    self.instance.error_message = result.get('error', 'Unknown error')
                    self.instance.save()
                    break
                
                # 获取下一个节点
                current_node_id = self._get_next_node(current_node_id, result)
            
            if self.instance.status == 'running':
                self.instance.status = 'completed'
                self.instance.completed_at = timezone.now()
                self.instance.save()
            
            return {
                'status': self.instance.status,
                'output': self.instance.output_data,
                'context': self.instance.context
            }
            
        except Exception as e:
            logger.exception(f"工作流执行失败: {e}")
            self.instance.status = 'failed'
            self.instance.error_message = str(e)
            self.instance.save()
            return {'status': 'failed', 'error': str(e)}
    
    def _execute_node(self, node_id: str) -> Dict[str, Any]:
        """执行单个节点"""
        node = self.nodes.get(node_id)
        if not node:
            return {'status': 'failed', 'error': f'Node not found: {node_id}'}
        
        # 记录执行
        from core.workflows.models import WorkflowExecution
        execution = WorkflowExecution.objects.create(
            instance=self.instance,
            node_id=node_id,
            node_type=node.node_type,
            status='running',
            started_at=timezone.now(),
            input_data=self.instance.context.get(node_id, {})
        )
        
        try:
            # 根据节点类型执行
            if node.node_type == 'start':
                result = self._execute_start(node)
            elif node.node_type == 'agent':
                result = self._execute_agent(node)
            elif node.node_type == 'condition':
                result = self._execute_condition(node)
            elif node.node_type == 'http':
                result = self._execute_http(node)
            elif node.node_type == 'delay':
                result = self._execute_delay(node)
            elif node.node_type == 'transform':
                result = self._execute_transform(node)
            elif node.node_type == 'end':
                result = self._execute_end(node)
            else:
                result = {'status': 'success', 'output': {}}
            
            execution.status = 'success'
            execution.output_data = result.get('output', {})
            execution.completed_at = timezone.now()
            execution.save()
            
            return result
            
        except Exception as e:
            execution.status = 'failed'
            execution.error_message = str(e)
            execution.completed_at = timezone.now()
            execution.save()
            raise
    
    def _execute_start(self, node) -> Dict[str, Any]:
        """执行开始节点"""
        return {
            'status': 'success',
            'output': self.instance.input_data
        }
    
    def _execute_agent(self, node) -> Dict[str, Any]:
        """执行 AI 代理节点"""
        config = node.config or {}
        agent = node.agent
        
        if not agent:
            # 尝试从 config 获取 agent_id
            agent_id = config.get('agent_id')
            from core.agents.models import Agent
            try:
                agent = Agent.objects.get(id=agent_id, tenant=self.instance.tenant)
            except Agent.DoesNotExist:
                return {'status': 'failed', 'error': f'Agent not found: {agent_id}'}
        
        # 获取上下文数据作为输入
        context = self.instance.context.get(node.node_id, {})
        
        # TODO: 实际调用 AI 代理
        # 这里先模拟一个执行
        logger.info(f"调用 AI 代理: {agent.name}")
        
        # 模拟返回
        return {
            'status': 'success',
            'output': {
                'agent': agent.name,
                'result': 'AI 代理执行完成',
                'timestamp': datetime.now().isoformat()
            }
        }
    
    def _execute_condition(self, node) -> Dict[str, Any]:
        """执行条件分支节点"""
        conditions = node.conditions or []
        context = self.instance.context
        
        # 获取前一个节点的输出
        prev_output = {}
        for k, v in context.items():
            if isinstance(v, dict):
                prev_output.update(v)
        
        # 评估条件
        for i, cond in enumerate(conditions):
            expr = cond.get('expression', '')
            try:
                # 简单的表达式评估
                result = self._eval_condition(expr, prev_output)
                if result:
                    return {
                        'status': 'success',
                        'output': {'branch': cond.get('label', f'branch_{i}')},
                        'next_node': cond.get('label', f'branch_{i}')
                    }
            except Exception as e:
                logger.warning(f"条件评估失败: {expr}, {e}")
        
        # 默认返回第一个分支
        if conditions:
            return {
                'status': 'success',
                'output': {'branch': conditions[0].get('label', 'branch_0')},
                'next_node': conditions[0].get('label', 'branch_0')
            }
        
        return {'status': 'success', 'output': {}}
    
    def _execute_http(self, node) -> Dict[str, Any]:
        """执行 HTTP 请求节点"""
        import requests
        
        config = node.config or {}
        url = config.get('url', '')
        method = config.get('method', 'GET').upper()
        headers = config.get('headers', {})
        body = config.get('body', '')
        
        if not url:
            return {'status': 'failed', 'error': 'URL is required'}
        
        try:
            # 获取上下文数据
            context_data = {}
            for v in self.instance.context.values():
                if isinstance(v, dict):
                    context_data.update(v)
            
            # 简单的模板替换
            body = self._render_template(body, context_data)
            
            if method == 'GET':
                resp = requests.get(url, headers=headers, timeout=30)
            elif method == 'POST':
                payload = context_data
                if body:
                    try:
                        payload = json.loads(body)
                    except json.JSONDecodeError:
                        payload = body
                if isinstance(payload, str):
                    resp = requests.post(url, headers=headers, data=payload, timeout=30)
                else:
                    resp = requests.post(url, headers=headers, json=payload, timeout=30)
            else:
                return {'status': 'failed', 'error': f'Unsupported method: {method}'}
            
            return {
                'status': 'success' if resp.status_code < 400 else 'failed',
                'output': {
                    'status_code': resp.status_code,
                    'response': resp.json() if resp.headers.get('content-type', '').startswith('application/json') else resp.text
                }
            }
        except Exception as e:
            return {'status': 'failed', 'error': str(e)}
    
    def _execute_delay(self, node) -> Dict[str, Any]:
        """执行延时节点"""
        config = node.config or {}
        seconds = config.get('seconds', 0)
        
        # 注意: 实际实现应该使用任务队列 (Celery) 来处理延时
        # 这里只是记录
        logger.info(f"延时节点: {seconds} 秒")
        
        return {
            'status': 'success',
            'output': {'delayed_seconds': seconds}
        }
    
    def _execute_transform(self, node) -> Dict[str, Any]:
        """执行数据转换节点"""
        config = node.config or {}
        expression = config.get('expression', '')
        
        # 获取上下文数据
        context_data = {}
        for v in self.instance.context.values():
            if isinstance(v, dict):
                context_data.update(v)
        
        try:
            # 简单的表达式求值
            result = safe_eval_expression(expression, context_data)
            return {
                'status': 'success',
                'output': {'result': result}
            }
        except Exception as e:
            return {'status': 'failed', 'error': str(e)}
    
    def _execute_end(self, node) -> Dict[str, Any]:
        """执行结束节点"""
        # 收集所有输出
        all_output = {}
        for k, v in self.instance.context.items():
            if isinstance(v, dict):
                all_output.update(v)
        
        self.instance.output_data = all_output
        self.instance.save()
        
        return {
            'status': 'success',
            'output': all_output
        }
    
    def _get_next_node(self, current_node_id: str, result: Dict) -> Optional[str]:
        """获取下一个要执行的节点"""
        # 如果是结束节点，返回 None
        current_node = self.nodes.get(current_node_id)
        if current_node and current_node.node_type == 'end':
            return None
        
        # 获取当前节点的出边
        next_edges = self.node_next.get(current_node_id, [])
        
        if not next_edges:
            return None
        
        # 如果有条件分支，根据条件选择
        if current_node and current_node.node_type == 'condition':
            branch = result.get('next_node')
            for edge in next_edges:
                if edge.get('label') == branch:
                    return edge['target']
        
        # 默认返回第一个
        return next_edges[0]['target']
    
    def _eval_condition(self, expression: str, context: Dict) -> bool:
        """评估条件表达式"""
        try:
            return bool(safe_eval_expression(expression, context))
        except:
            return False
    
    def _render_template(self, template: str, context: Dict) -> str:
        """简单的模板渲染"""
        for key, value in context.items():
            template = template.replace(f'{{{key}}}', str(value))
        return template


def run_workflow(instance_id: str):
    """
    运行工作流实例的入口函数
    """
    from core.workflows.models import WorkflowInstance
    
    try:
        instance = WorkflowInstance.objects.get(instance_id=instance_id)
        executor = WorkflowExecutor(instance)
        return executor.execute()
    except WorkflowInstance.DoesNotExist:
        return {'status': 'failed', 'error': 'Instance not found'}
