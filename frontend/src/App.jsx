import { useEffect } from 'react'
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom'
import Layout from './components/layout/Layout'
import ChatPage from './pages/ChatPage'
import ConversationPage from './pages/ConversationPage'
import AgentsPage from './pages/AgentsPage'
import SkillsPage from './pages/SkillsPage'
import ResourcesPage from './pages/ResourcesPage'
import SessionsPage from './pages/SessionsPage'
import ArtifactsPage from './pages/ArtifactsPage'
import TasksPage from './pages/TasksPage'
import NotificationsPage from './pages/NotificationsPage'
import LoginPage from './pages/LoginPage'
import ModulePlaceholderPage from './pages/ModulePlaceholderPage'
import CapabilitiesAgentsPage from './pages/CapabilitiesAgentsPage'
import CapabilitiesSkillsPage from './pages/CapabilitiesSkillsPage'
import CapabilitiesResourcesPage from './pages/CapabilitiesResourcesPage'
import MonitoringOverviewPage from './pages/MonitoringOverviewPage'
import MonitoringRunsPage from './pages/MonitoringRunsPage'
import TaskDashboardPage from './pages/TaskDashboardPage'
import TaskDetailPage from './pages/TaskDetailPage'
import BusinessDeliverablesPage from './pages/BusinessDeliverablesPage'
import TaskCreatePage from './pages/TaskCreatePage'
import TaskTriggersPage from './pages/TaskTriggersPage'
import TaskTemplatesPage from './pages/TaskTemplatesPage'
import { useUserStore } from './stores/userStore'

// Phase 5 (Plan B): 启用登录拦截. 未登录用户访问受保护路由 → /login →
// LoginPage 跳 home.fipai.cn/login. 验证靠后端 _AuthMiddleware 解 JWT,
// loadCurrentUser() 失败 (401 / 解析失败) 即视为未登录.
function RequireAuth({ children }) {
  const { isLoggedIn, loading } = useUserStore()

  if (loading) {
    return (
      <div className="h-screen flex items-center justify-center bg-slate-50">
        <div className="text-slate-400 text-sm">加载中...</div>
      </div>
    )
  }
  if (!isLoggedIn) {
    return <Navigate to="/login" replace />
  }

  return children
}

function App() {
  // Phase 5: 顶层 mount 时拉真实身份(后端 _AuthMiddleware cookie→header,
  // /api/v1/me 从 JWT claim 读真名/邮箱)。完成后 Sidebar/Topbar 都拿到真身份。
  useEffect(() => {
    // 必须在 loadCurrentUser 之前清!旧 mock 时代 localStorage 里的
    // agenticorcha_auth_token 是 mock_xxx,会被 getAuthHeaders() 拼成
    // Authorization: Bearer mock_xxx,后端 _AuthMiddleware 拿这个 token 验签,
    // 不认则 401,完全跳过 cookie fallback → 永远 isLoggedIn=false
    // → RequireAuth 死循环跳 LoginPage → LoginPage 跳 home.fipai.cn/login。
    try {
      localStorage.removeItem('agenticorcha_auth_token')
      localStorage.removeItem('agenticorcha_auth_user')
    } catch {}
    useUserStore.getState().loadCurrentUser()
  }, [])

  return (
    <BrowserRouter>
      <Routes>
        {/* 公开路由 */}
        <Route path="/login" element={<LoginPage />} />

        {/* 受保护路由 */}
        <Route
          path="/"
          element={
            <RequireAuth>
              <Layout />
            </RequireAuth>
          }
        >
          <Route index element={<Navigate to="/tasks" replace />} />
          <Route path="tasks" element={<TaskDashboardPage />} />
          <Route path="tasks/create" element={<TaskCreatePage />} />
          <Route path="tasks/triggers" element={<TaskTriggersPage />} />
          <Route path="tasks/templates" element={<TaskTemplatesPage />} />
          <Route path="tasks/list" element={<TasksPage />} />
          <Route path="tasks/deliverables" element={<BusinessDeliverablesPage />} />
          <Route path="tasks/:taskId" element={<TaskDetailPage />} />
          <Route path="tasks/reviews" element={<TasksPage initialType="review" />} />
          <Route
            path="tasks/templates"
            element={
              <ModulePlaceholderPage
                title="任务模板"
                description="从预置任务模板快速创建定时任务、审核任务和事件驱动任务。"
              />
            }
          />
          <Route
            path="tasks/triggers"
            element={
              <ModulePlaceholderPage
                title="触发与调度"
                description="配置定时、Webhook 和平台事件触发规则。"
              />
            }
          />
          <Route
            path="tasks/workflows"
            element={
              <ModulePlaceholderPage
                title="流程编排"
                description="通过流程节点编排 Agent、技能、条件分支、并行处理和人工审批。"
              />
            }
          />
          <Route path="chat" element={<ChatPage />} />
          <Route path="chat/:convId" element={<ConversationPage />} />
          <Route path="agents" element={<AgentsPage />} />
          <Route path="skills" element={<SkillsPage />} />
          <Route path="resources" element={<ResourcesPage />} />
          <Route path="capabilities/agents" element={<CapabilitiesAgentsPage />} />
          <Route path="capabilities/skills" element={<CapabilitiesSkillsPage />} />
          <Route path="capabilities/resources" element={<CapabilitiesResourcesPage />} />
          <Route path="sessions" element={<SessionsPage />} />
          <Route path="artifacts" element={<BusinessDeliverablesPage />} />
          <Route path="notifications" element={<NotificationsPage />} />
          <Route
            path="capabilities/models"
            element={
              <ModulePlaceholderPage
                title="模型与通道"
                description="统一管理任务和智能体使用的模型通道与默认参数。"
                backTo="/capabilities/agents"
              />
            }
          />
          <Route
            path="monitor"
            element={<MonitoringOverviewPage />}
          />
          <Route
            path="monitor/runs"
            element={<MonitoringRunsPage />}
          />
          <Route
            path="monitor/alerts"
            element={<MonitoringRunsPage alertsOnly />}
          />
          <Route
            path="monitor/insights"
            element={
              <ModulePlaceholderPage
                title="业务效果"
                description="任务完成率、自动化率、人工介入率和节省人力等业务指标将在此统一呈现。"
              />
            }
          />
          <Route
            path="monitor/versions"
            element={
              <ModulePlaceholderPage
                title="版本与发布"
                description="管理 Agent 和工作流版本、灰度策略与回滚记录。"
              />
            }
          />
          <Route
            path="platform/*"
            element={
              <ModulePlaceholderPage
                title="平台管理"
                description="管理外部系统集成、通知和 AgenticOrcha 业务审计。账号、租户和权限由 07Account 统一负责。"
              />
            }
          />
        </Route>

        {/* 404 重定向 */}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </BrowserRouter>
  )
}

export default App
