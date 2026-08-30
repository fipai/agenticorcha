# Cursor 多项目管理指南

## 📋 概述

在 Cursor（基于 VSCode）中同时打开前后端项目，可以使用多根工作区（Multi-root Workspace）功能。

---

## 🚀 方法一：使用工作区文件（推荐）

### 步骤 1：创建工作区文件

工作区文件已创建：`chatbot-fullstack.code-workspace`

### 步骤 2：修改前端项目路径

编辑 `chatbot-fullstack.code-workspace`，将前端项目路径改为实际路径：

```json
{
  "folders": [
    {
      "name": "后端服务 (agenticorcha-console-service)",
      "path": "."
    },
    {
      "name": "前端项目",
      "path": "E:\\workspringboot\\chatbot-frontend"  // 👈 修改为你的前端项目路径
    }
  ]
}
```

### 步骤 3：打开工作区

#### 方式 A：在 Cursor 中打开

1. 在 Cursor 中，点击 **File** → **Open Workspace from File...**
2. 选择 `chatbot-fullstack.code-workspace` 文件
3. 点击 **打开**

#### 方式 B：直接双击文件

1. 在文件资源管理器中找到 `chatbot-fullstack.code-workspace`
2. 双击打开（会自动用 Cursor 打开）

#### 方式 C：命令行打开

```bash
# 在项目根目录执行
code chatbot-fullstack.code-workspace
```

---

## 🔧 方法二：手动添加文件夹

如果前端项目路径不确定，可以手动添加：

### 步骤 1：打开当前后端项目

确保后端项目已在 Cursor 中打开。

### 步骤 2：添加前端文件夹

1. 点击 **File** → **Add Folder to Workspace...**
2. 浏览并选择前端项目文件夹
3. 点击 **Add**

### 步骤 3：保存工作区（可选）

1. 点击 **File** → **Save Workspace As...**
2. 命名为 `chatbot-fullstack.code-workspace`
3. 保存到项目根目录

---

## 🎯 方法三：使用快捷键快速切换

### 文件夹侧边栏操作

- **展开/折叠**：点击文件夹名称左侧的箭头
- **在新窗口中打开**：右键文件夹 → **Open in New Window**
- **移除文件夹**：右键文件夹 → **Remove Folder from Workspace**

### 文件资源管理器

在左侧文件资源管理器中：
- 可以看到所有添加的文件夹
- 每个文件夹独立显示
- 可以独立展开/折叠

---

## ⚙️ 工作区配置说明

### 文件夹配置

```json
{
  "folders": [
    {
      "name": "显示名称",
      "path": "相对路径或绝对路径"
    }
  ]
}
```

### 设置说明

工作区文件中的 `settings` 部分用于配置：

- **files.exclude**：隐藏不需要的文件（如 node_modules、build 等）
- **search.exclude**：搜索时排除的文件夹
- **java.configuration**：Java/Gradle 相关配置
- **files.associations**：文件类型关联

### 推荐扩展

```json
{
  "extensions": {
    "recommendations": [
      "vscjava.vscode-java-pack",      // Java 开发包
      "vscjava.vscode-gradle",          // Gradle 支持
      "vue.volar",                      // Vue 3 支持
      "dbaeumer.vscode-eslint",         // ESLint
      "esbenp.prettier-vscode"          // Prettier
    ]
  }
}
```

---

## 📂 常见前端项目路径示例

根据你的实际情况，前端项目可能位于：

```json
// Vue 项目示例
"path": "E:\\workspringboot\\chatbot-frontend"
"path": "E:\\workspringboot\\chatbot-web"
"path": "E:\\workspringboot\\chatbot-ui"

// React 项目示例
"path": "E:\\workspringboot\\chatbot-react"
"path": "E:\\workspringboot\\chatbot-admin"

// 相对路径示例（如果前端在父目录）
"path": "../chatbot-frontend"
```

---

## 🔍 查找前端项目位置

如果不确定前端项目位置，可以通过以下方式查找：

### 方式 1：询问团队成员

### 方式 2：检查后端项目的配置文件

查看是否有 API 代理配置或前端项目引用：

```bash
# 搜索可能的前端路径配置
grep -r "frontend\|前端\|web\|client" --include="*.yml" --include="*.properties" .
```

### 方式 3：检查 Git 仓库

查看 Git 仓库的 README 或文档，通常会有项目结构说明。

---

## 💡 使用技巧

### 1. 快速切换项目

- 使用 **Ctrl+P**（Windows/Linux）或 **Cmd+P**（Mac）快速打开文件
- 输入文件夹名称前缀可以过滤特定项目

### 2. 搜索范围

- **Ctrl+Shift+F**：全局搜索，可以指定搜索范围
- 在搜索框中点击文件夹图标可以选择搜索范围

### 3. 终端管理

- 可以同时打开多个终端
- 每个终端可以切换到不同项目目录
- 使用 **Ctrl+`** 打开/关闭终端

### 4. 调试配置

如果需要调试，可以为前后端分别配置启动任务：

```json
{
  "version": "2.0.0",
  "tasks": [
    {
      "label": "后端：启动 Spring Boot",
      "type": "shell",
      "command": "./gradlew :core:bootRun",
      "options": {
        "cwd": "${workspaceFolder}"
      },
      "group": "build"
    },
    {
      "label": "前端：启动开发服务器",
      "type": "shell",
      "command": "npm run dev",
      "options": {
        "cwd": "${workspaceFolder}/chatbot-frontend"
      },
      "group": "build"
    }
  ]
}
```

---

## ❓ 常见问题

### Q1: 前端项目路径不存在怎么办？

**A**: 检查路径是否正确，或使用方法二手动添加文件夹。

### Q2: 如何移除工作区中的文件夹？

**A**: 右键点击文件夹 → **Remove Folder from Workspace**

### Q3: 工作区文件在哪里？

**A**: 在项目根目录，文件名通常为 `*.code-workspace`

### Q4: 可以添加更多项目吗？

**A**: 可以，在 `folders` 数组中继续添加即可。

### Q5: 设置是全局的还是工作区的？

**A**: 
- 工作区文件中的 `settings` 只应用于当前工作区
- 优先级：工作区设置 > 用户设置 > 默认设置

---

## 📝 下一步

1. ✅ 修改 `chatbot-fullstack.code-workspace` 中的前端项目路径
2. ✅ 双击打开工作区文件
3. ✅ 确认前后端项目都已加载
4. ✅ 根据需要安装推荐扩展

---

*创建日期: 2025-01-08*

