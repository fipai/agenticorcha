#!/bin/bash
# 前端启动脚本

cd "$(dirname "$0")/frontend"

echo "Installing dependencies..."
# 用 pnpm —— 仓里只留 pnpm-lock.yaml 一份锁（npm 那份已删），
# 发布脚本 deploy/build-release.sh 走的也是 pnpm，两边解析出来的依赖树
# 必须一致。
pnpm install --frozen-lockfile

echo "Starting dev server at http://localhost:3000"
pnpm run dev
