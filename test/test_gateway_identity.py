"""Tests for the shared FIP JWT principal-shape validation."""

from __future__ import annotations

import unittest

from gateway.identity_claims import (
    require_verified_jwt_payload,
    validate_principal_claims,
    validate_tenant_context,
)


class TestGatewayIdentityClaims(unittest.TestCase):
    def test_user_principal_requires_user_id_and_null_service_name(self) -> None:
        payload = {
            "principal_type": "user",
            "service_name": None,
            "user_id": "user-1",
            "roles": ["member"],
            "platform_roles": [],
        }

        result = validate_principal_claims(payload)

        self.assertEqual(result["principal_type"], "user")
        self.assertEqual(result["user_id"], "user-1")

    def test_service_principal_has_no_user_or_roles(self) -> None:
        payload = {
            "principal_type": "service",
            "service_name": "businessbuilder",
            "user_id": None,
            "roles": [],
            "platform_roles": [],
        }

        result = validate_principal_claims(payload)

        self.assertEqual(result["principal_type"], "service")
        self.assertEqual(result["service_name"], "businessbuilder")

    def test_service_principal_with_user_id_is_rejected(self) -> None:
        with self.assertRaises(ValueError):
            validate_principal_claims(
                {
                    "principal_type": "service",
                    "service_name": "businessbuilder",
                    "user_id": "user-1",
                    "roles": [],
                    "platform_roles": [],
                }
            )

    def test_user_principal_with_service_name_is_rejected(self) -> None:
        with self.assertRaises(ValueError):
            validate_principal_claims(
                {
                    "principal_type": "user",
                    "service_name": "decisionops",
                    "user_id": "user-1",
                    "roles": ["member"],
                    "platform_roles": [],
                }
            )

    def test_tenant_header_must_match_jwt_tenant(self) -> None:
        self.assertEqual(
            validate_tenant_context({"tenant_id": 42}, "42"),
            "42",
        )

    def test_missing_or_mismatched_tenant_header_is_rejected(self) -> None:
        with self.assertRaises(ValueError):
            validate_tenant_context({"tenant_id": 42}, None)
        with self.assertRaises(ValueError):
            validate_tenant_context({"tenant_id": 42}, "99")

    def test_cookie_sso_falls_back_to_jwt_tenant_when_header_missing(self) -> None:
        # 浏览器 SSO:fip_access_token 是 HttpOnly,SPA 拼不出 X-Tenant-Id,
        # 缺 header 时回退到已验签 JWT 里的 tenant_id(有意偏离契约 §7.3)。
        self.assertEqual(
            validate_tenant_context({"tenant_id": 42}, None, from_cookie=True),
            "42",
        )

    def test_cookie_sso_still_rejects_mismatched_header(self) -> None:
        with self.assertRaises(ValueError):
            validate_tenant_context({"tenant_id": 42}, "99", from_cookie=True)

    def test_cookie_sso_still_requires_tenant_claim(self) -> None:
        with self.assertRaises(ValueError):
            validate_tenant_context({"tenant_id": None}, None, from_cookie=True)

    def test_invalid_bearer_payload_is_terminal(self) -> None:
        with self.assertRaises(ValueError):
            require_verified_jwt_payload(None)

        payload = {"principal_type": "user"}
        self.assertIs(require_verified_jwt_payload(payload), payload)


if __name__ == "__main__":
    unittest.main()
