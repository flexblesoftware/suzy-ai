# Permanent Android Release Signing

1. Generate one permanent release keystore locally (never commit `.jks` or `.keystore` to Git):
```bash
keytool -genkeypair -v -keystore suzy-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias suzy_release
```
2. Record your SHA-256 fingerprint:
```bash
keytool -list -v -keystore suzy-release.jks -alias suzy_release | grep SHA256
```
3. Store base64 keystore and passwords in GitHub Actions Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).
