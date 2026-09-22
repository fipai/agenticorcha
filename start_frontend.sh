#!/bin/bash
# 前端启动脚本

cd "$(dirname "$0")/frontend"

echo "Installing dependencies..."
npm install

echo "Starting dev server at http://localhost:3000"
npm run dev
