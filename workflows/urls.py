from django.urls import path
from . import views

app_name = 'workflows'

urlpatterns = [
    path('', views.workflow_list, name='list'),
    path('editor/', views.workflow_editor, name='editor'),
    path('editor/<int:workflow_id>/', views.workflow_editor, name='editor_edit'),
    path('detail/<int:workflow_id>/', views.workflow_detail, name='detail'),
    path('execution/<str:instance_id>/', views.workflow_execution_detail, name='execution_detail'),
    path('save/', views.workflow_save, name='save'),
    path('run/', views.workflow_run, name='run'),
    path('data/<int:workflow_id>/', views.workflow_data, name='data'),
]
