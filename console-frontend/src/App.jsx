import { Routes, Route, Navigate } from 'react-router-dom'
import Layout from './components/layout/Layout'
import RequireAuth from './components/RequireAuth'

import DashboardOverview from './pages/dashboard/DashboardOverview'
import DashboardToken from './pages/dashboard/DashboardToken'
import DashboardAnalytics from './pages/dashboard/DashboardAnalytics'

import AgentsList from './pages/builder/AgentsList'
import AgentCreate from './pages/builder/AgentCreate'
import AgentDetail from './pages/builder/AgentDetail'
import Channels from './pages/builder/Channels'
import Models from './pages/builder/Models'
import Skills from './pages/builder/Skills'
import Tools from './pages/builder/Tools'
import Mcp from './pages/builder/Mcp'
import Datasets from './pages/builder/Datasets'
import Knowledge from './pages/builder/Knowledge'
import Components from './pages/builder/Components'
import Triggers from './pages/builder/Triggers'
import Workflows from './pages/builder/Workflows'
import Scheduler from './pages/builder/Scheduler'

import RuntimeOverview from './pages/runtime/RuntimeOverview'
import RuntimeLogs from './pages/runtime/RuntimeLogs'
import Gateway from './pages/runtime/Gateway'
import Memory from './pages/runtime/Memory'
import Optimize from './pages/runtime/Optimize'
import Versions from './pages/runtime/Versions'

import Users from './pages/platform/Users'
import Tenants from './pages/platform/Tenants'
import Permissions from './pages/platform/Permissions'
import Audit from './pages/platform/Audit'
import AuditExport from './pages/platform/AuditExport'

import PlaceholderPage from './pages/PlaceholderPage'
import TaskDashboard from './pages/tasks/TaskDashboard'
import TaskList from './pages/tasks/TaskList'
import TaskCreate from './pages/tasks/TaskCreate'
import TaskDetail from './pages/tasks/TaskDetail'

export default function App() {
  return (
    <Routes>
      <Route
        path="/"
        element={
          <RequireAuth>
            <Layout />
          </RequireAuth>
        }
      >
        <Route index element={<Navigate to="/tasks" replace />} />

        <Route path="tasks">
          <Route index element={<TaskDashboard />} />
          <Route path="list" element={<TaskList />} />
          <Route path="new" element={<TaskCreate />} />
          <Route path=":id" element={<TaskDetail />} />
        </Route>

        <Route path="dashboard">
          <Route index element={<Navigate to="overview" replace />} />
          <Route path="overview"  element={<DashboardOverview />} />
          <Route path="token"     element={<DashboardToken />} />
          <Route path="analytics" element={<DashboardAnalytics />} />
        </Route>

        <Route path="builder">
          <Route index element={<Navigate to="agents" replace />} />
          <Route path="agents"     element={<AgentsList />} />
          <Route path="agents/new" element={<AgentCreate />} />
          <Route path="agents/:id" element={<AgentDetail />} />
          <Route path="channels"   element={<Channels />} />
          <Route path="models"     element={<Models />} />
          <Route path="skills"     element={<Skills />} />
          <Route path="tools"      element={<Tools />} />
          <Route path="mcp"        element={<Mcp />} />
          <Route path="datasets"   element={<Datasets />} />
          <Route path="knowledge"  element={<Knowledge />} />
          <Route path="components" element={<Components />} />
          <Route path="triggers"   element={<Triggers />} />
          <Route path="workflows"  element={<Workflows />} />
          <Route path="scheduler"  element={<Scheduler />} />
        </Route>

        <Route path="runtime">
          <Route index element={<Navigate to="overview" replace />} />
          <Route path="overview" element={<RuntimeOverview />} />
          <Route path="logs"     element={<RuntimeLogs />} />
          <Route path="gateway"  element={<Gateway />} />
          <Route path="memory"   element={<Memory />} />
          <Route path="optimize" element={<Optimize />} />
          <Route path="versions" element={<Versions />} />
        </Route>

        <Route path="platform">
          <Route index element={<Navigate to="users" replace />} />
          <Route path="users"       element={<Users />} />
          <Route path="tenants"     element={<Tenants />} />
          <Route path="permissions" element={<Permissions />} />
          <Route path="audit"       element={<Audit />} />
          <Route path="export"      element={<AuditExport />} />
        </Route>

        <Route path="*" element={<PlaceholderPage title="页面不存在" />} />
      </Route>
    </Routes>
  )
}
