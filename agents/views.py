from rest_framework import viewsets, serializers


class AgentSerializer(serializers.ModelSerializer):
    class Meta:
        from core.agents.models import Agent
        model = Agent
        fields = ['id', 'name', 'agent_type', 'status', 'is_active', 'capabilities']


class AgentViewSet(viewsets.ReadOnlyModelViewSet):
    """Agent API - 只读"""
    serializer_class = AgentSerializer
    
    def get_queryset(self):
        from core.agents.models import Agent
        tenant_id = self.request.headers.get('X-Tenant-Id')
        if tenant_id:
            return Agent.objects.filter(tenant_id=tenant_id, is_active=True)
        return Agent.objects.none()
