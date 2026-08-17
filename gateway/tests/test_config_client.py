from __future__ import annotations

from gateway.config_client import ConfigClient


def test_gateway_default_config_excludes_legacy_middleware_keys():
    cfg = ConfigClient().get_gateway_config()
    assert "runtime_backend" not in cfg
    assert "fipai_base_url" not in cfg
    assert "runtime_base_url" in cfg
