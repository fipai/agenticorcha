import { useEffect } from 'react'
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom'
import Layout from './components/layout/Layout'
import { inIframe, isEmbedded, loginUrl, postToShell } from './app/embed'
import { useReportNav } from './hooks/useReportNav'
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
import CapabilitiesModelsPage from './pages/CapabilitiesModelsPage'
import MonitoringOverviewPage from './pages/MonitoringOverviewPage'
import MonitoringRunsPage from './pages/MonitoringRunsPage'
import MonitoringInsightsPage from './pages/MonitoringInsightsPage'
import MonitoringVersionsPage from './pages/MonitoringVersionsPage'
import PlatformAuditPage from './pages/PlatformAuditPage'
import PlatformSettingsPage from './pages/PlatformSettingsPage'
import TaskDashboardPage from './pages/TaskDashboardPage'
import TaskDetailPage from './pages/TaskDetailPage'
import BusinessDeliverablesPage from './pages/BusinessDeliverablesPage'
import TaskCreatePage from './pages/TaskCreatePage'
import TaskTriggersPage from './pages/TaskTriggersPage'
import TaskTemplatesPage from './pages/TaskTemplatesPage'
import WorkflowBuilderPage from './pages/WorkflowBuilderPage'
import { useUserStore } from './stores/userStore'

// Phase 5 (Plan B): 启用登录拦截. 未登录用户访问受保护路由 → /login →
// LoginPage 跳 home.fipai.cn/login. 验证靠后端 _AuthMiddleware 解 JWT,
// loadCurrentUser() 失败 (401 / 解析失败) 即视为未登录.
function RequireAuth({ children }) {
  const { isLoggedIn, loading } = useUserStore()
  // 嵌在 home 工作台里时不能自己跳登录页：登录页被嵌在框里没法用，
  // 而且 iframe 的 sandbox 没给 allow-top-navigation，自动顶层跳转会静默失败。
  // 所以只通知外壳，由外壳做顶层跳转。
  const embedded = isEmbedded() && inIframe()

  useEffect(() => {
    if (!loading && !isLoggedIn && embedded) {
      postToShell({ type: 'fip:auth-required' })
    }
  }, [loading, isLoggedIn, embedded])

  if (loading) {
    return (
      <div className="h-screen flex items-center justify-center bg-slate-50">
        <div className="text-slate-400 text-sm">加载中...</div>
      </div>
    )
  }
  if (!isLoggedIn) {
    if (embedded) {
      // 外壳没接住消息（被别的嵌入方嵌了）时，至少给人一条能点的路 ——
      // 新窗口打开登录页是用户点击触发，不受 sandbox 限制。
      return (
        <div className="h-screen flex items-center justify-center bg-slate-50 p-6 text-center">
          <div className="space-y-3">
            <p className="text-sm text-slate-500">当前会话已失效，请重新登录。</p>
            <a
              className="inline-block text-sm text-brand-600 underline"
              href={loginUrl(window.location.href)}
              target="_blank"
              rel="noreferrer"
            >
              在新窗口登录
            </a>
          </div>
        </div>
      )
    }
    return <Navigate to="/login" replace />
  }

  return children
}

function NavReporter() {
  useReportNav()
  return null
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
      <NavReporter />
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
          <Route path="tasks/workflows" element={<WorkflowBuilderPage />} />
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
          <Route path="capabilities/models" element={<CapabilitiesModelsPage />} />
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
          <Route path="monitor/insights" element={<MonitoringInsightsPage />} />
          <Route path="monitor/versions" element={<MonitoringVersionsPage />} />
          <Route path="platform/integrations" element={<PlatformSettingsPage mode="integrations" />} />
          <Route path="platform/notifications" element={<PlatformSettingsPage mode="notifications" />} />
          <Route path="platform/audit" element={<PlatformAuditPage />} />
          <Route path="platform/*" element={<ModulePlaceholderPage title="平台管理" description="管理外部系统集成和通知配置。账号、租户和权限由 07Account 统一负责。" />} />
        </Route>

        {/* 404 重定向 */}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </BrowserRouter>
  )
}

export default App
