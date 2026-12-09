#!/usr/bin/env python3
"""Breezy KMA 디버그 빌드용 고정 서명 키를 만든다.

GitHub Actions 러너는 매번 새 `~/.android/debug.keystore`를 만들어 내므로
빌드마다 서명이 달라지고, 그러면 새 APK를 기존 앱 위에 덮어 설치할 수 없다.
그래서 이 저장소에 고정 키를 두고 그 키로 디버그 빌드를 서명한다.

사용: python3 ci/make_kma_debug_keystore.py [출력경로]
"""

import datetime
import sys

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID

PASSWORD = b"kmadebug"
ALIAS = b"kmadebug"


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "ci/kma-debug.keystore"

    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    name = x509.Name([
        x509.NameAttribute(NameOID.COMMON_NAME, "Android Debug"),
        x509.NameAttribute(NameOID.ORGANIZATION_NAME, "Android"),
        x509.NameAttribute(NameOID.COUNTRY_NAME, "US"),
    ])
    now = datetime.datetime.now(datetime.timezone.utc)
    cert = (
        x509.CertificateBuilder()
        .subject_name(name)
        .issuer_name(name)
        .public_key(key.public_key())
        .serial_number(x509.random_serial_number())
        .not_valid_before(now - datetime.timedelta(days=1))
        .not_valid_after(now + datetime.timedelta(days=365 * 30))
        .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
        .sign(key, hashes.SHA256())
    )

    p12 = pkcs12.serialize_key_and_certificates(
        name=ALIAS,
        key=key,
        cert=cert,
        cas=None,
        encryption_algorithm=serialization.BestAvailableEncryption(PASSWORD),
    )
    with open(out, "wb") as f:
        f.write(p12)

    der = cert.public_bytes(serialization.Encoding.DER)
    import hashlib
    print(f"wrote {out} ({len(p12)} bytes)")
    print("cert sha256", hashlib.sha256(der).hexdigest())
    print("cert sha1  ", hashlib.sha1(der).hexdigest())


if __name__ == "__main__":
    main()
