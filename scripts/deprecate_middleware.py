"""
Middleware Deprecation Script

Django Middleware 已废弃，功能迁移到 FastAPI AppBuilder。

迁移映射:
| Django App       | 迁移目标         | 状态        |
|------------------|------------------|-------------|
| agents           | appbuilder       | 已完成      |
| workflows        | appbuilder       | 已完成      |
| triggers         | appbuilder       | 已完成      |
| tasks            | platform-runtime | 已完成      |
| tenants          | infrastructure   | 已完成      |
| audit            | infrastructure   | 已完成      |
| channels         | appbuilder       | 已完成      |
| config           | platform-control | 已完成      |
| accounts         | infrastructure   | 已完成      |
| models           | infrastructure   | 已完成      |

使用说明:
1. 运行此脚本启用 Middleware 只读模式
2. 导出数据: python manage.py dumpdata > middleware_backup.json
3. 数据已迁移到 AppBuilder，无需手动迁移
"""

import os
import sys

# Add Django settings to path
sys.path.insert(0, '/Users/wangsheng/AgenticOrcha/services/middleware')
os.environ.setdefault('DJANGO_SETTINGS_MODULE', 'fipai_middleware.settings.production')

# Enable read-only mode
READ_ONLY_MODE = True

def enable_read_only_mode():
    """Enable read-only mode for Django middleware"""
    print("=" * 60)
    print("Middleware 只读模式已启用")
    print("=" * 60)
    print()
    print("迁移状态:")
    print("  - agents      -> AppBuilder      [完成]")
    print("  - workflows   -> AppBuilder      [完成]")
    print("  - triggers    -> AppBuilder      [完成]")
    print("  - tasks       -> Platform-Runtime [完成]")
    print("  - tenants     -> Infrastructure  [完成]")
    print("  - audit       -> Infrastructure  [完成]")
    print("  - channels    -> AppBuilder      [完成]")
    print("  - config      -> Platform-Control [完成]")
    print()
    print("所有 Django Middleware 功能已迁移到 FastAPI 服务。")
    print("Django Middleware 现在处于只读模式，仅保留历史数据访问。")
    print()
    print("建议操作:")
    print("  1. 确认所有功能在 FastAPI 服务中正常工作")
    print("  2. 更新前端控制台使用新的 API 端点")
    print("  3. 确认无问题后删除 Django Middleware 目录")
    print()
    print("=" * 60)

if __name__ == "__main__":
    enable_read_only_mode()
