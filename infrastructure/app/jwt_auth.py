"""
JWT Authentication Handler for Unified Platform
Based on DecisionOps JWT implementation with HMAC-SHA256
"""

import os
import hashlib
import hmac
import base64
import json
import time
from typing import Optional, List, Dict, Any
from datetime import datetime, timedelta, timezone
from dataclasses import dataclass


@dataclass
class JWTClaims:
    user_id: str
    tenant_id: str
    roles: List[str]
    product_scopes: List[str]
    exp: int
    iat: int

    @classmethod
    def from_payload(cls, payload: Dict[str, Any]) -> 'JWTClaims':
        return cls(
            user_id=payload.get('user_id', ''),
            tenant_id=payload.get('tenant_id', ''),
            roles=payload.get('roles', []),
            product_scopes=payload.get('product_scopes', []),
            exp=payload.get('exp', 0),
            iat=payload.get('iat', 0),
        )


class JWTHandler:
    """
    JWT Handler using HMAC-SHA256
    """
    def __init__(self, secret: str = None, algorithm: str = 'HS256'):
        raw_secret = secret or os.environ.get('JWT_SECRET', 'agenticorcha-secret-key-2026')
        app_env = os.environ.get("APP_ENV", "dev").strip().lower()
        if app_env in {"prod", "production"}:
            if raw_secret == "agenticorcha-secret-key-2026":
                raise RuntimeError("JWT_SECRET must be explicitly set in production mode")
            if len(raw_secret) < 32:
                raise RuntimeError("JWT_SECRET must be at least 32 characters in production mode")
        self.secret = raw_secret
        self.algorithm = algorithm

    def _base64url_encode(self, data: bytes) -> str:
        """URL-safe base64 encoding without padding"""
        return base64.urlsafe_b64encode(data).rstrip(b'=').decode('utf-8')

    def _base64url_decode(self, data: str) -> bytes:
        """URL-safe base64 decoding with padding"""
        padding = 4 - len(data) % 4
        if padding != 4:
            data += '=' * padding
        return base64.urlsafe_b64decode(data)

    def _sign(self, header: str, payload: str) -> str:
        """Create HMAC-SHA256 signature"""
        signing_input = f"{header}.{payload}".encode('utf-8')
        signature = hmac.new(
            self.secret.encode('utf-8'),
            signing_input,
            hashlib.sha256
        ).digest()
        return self._base64url_encode(signature)

    def create_token(
        self,
        user_id: str,
        tenant_id: str,
        roles: List[str],
        product_scopes: List[str],
        expires_in_hours: int = 24
    ) -> str:
        """Create a new JWT token"""
        now = int(time.time())
        payload = {
            'user_id': user_id,
            'tenant_id': tenant_id,
            'roles': roles,
            'product_scopes': product_scopes,
            'iat': now,
            'exp': now + expires_in_hours * 3600,
        }
        header = {'alg': self.algorithm, 'typ': 'JWT'}
        header_b64 = self._base64url_encode(json.dumps(header, separators=(',', ':')).encode('utf-8'))
        payload_b64 = self._base64url_encode(json.dumps(payload, separators=(',', ':')).encode('utf-8'))
        signature = self._sign(header_b64, payload_b64)
        return f"{header_b64}.{payload_b64}.{signature}"

    def validate_token(self, token: str) -> Optional[JWTClaims]:
        """Validate token and return claims"""
        try:
            parts = token.split('.')
            if len(parts) != 3:
                return None
            header_b64, payload_b64, signature = parts

            # Verify signature
            expected_sig = self._sign(header_b64, payload_b64)
            if not hmac.compare_digest(signature, expected_sig):
                return None

            # Decode payload
            payload_bytes = self._base64url_decode(payload_b64)
            payload = json.loads(payload_bytes.decode('utf-8'))

            # Check expiration
            exp = payload.get('exp', 0)
            if exp < time.time():
                return None

            return JWTClaims.from_payload(payload)
        except Exception:
            return None

    def refresh_token(self, token: str, expires_in_hours: int = 24) -> Optional[str]:
        """Refresh an existing token"""
        claims = self.validate_token(token)
        if claims is None:
            return None
        return self.create_token(
            user_id=claims.user_id,
            tenant_id=claims.tenant_id,
            roles=claims.roles,
            product_scopes=claims.product_scopes,
            expires_in_hours=expires_in_hours
        )


# Global instance
_jwt_handler: Optional[JWTHandler] = None

def get_jwt_handler() -> JWTHandler:
    global _jwt_handler
    if _jwt_handler is None:
        _jwt_handler = JWTHandler()
    return _jwt_handler
