from __future__ import annotations

import pytest

from gateway.settings import Settings


def test_gateway_rejects_default_control_token_in_prod():
    with pytest.raises(ValueError):
        Settings(
            debug=False,
            control_api_token="dev-control-token",
            infra_internal_token="prod-internal-token",
        )


def test_gateway_rejects_default_internal_token_in_prod():
    with pytest.raises(ValueError):
        Settings(
            debug=False,
            control_api_token="prod-control-token",
            infra_internal_token="dev-internal-token",
        )
