# Security Policy

## Reporting a Vulnerability

If you discover a security vulnerability in **VGnotes** (for example in AES-256 backup encryption, Android Keystore credential storage, WebDAV/AI key handling, or WebView isolation), please report it responsibly via **GitHub Private Security Advisories**:

👉 https://github.com/pacale/vgnotes/security/advisories/new

Please do **not** open a public issue for unpatched security vulnerabilities. Include reproduction steps and affected versions; we will acknowledge receipt and work on a fix promptly.

## Verifying Official APKs

Every official APK published on [GitHub Releases](https://github.com/pacale/vgnotes/releases) is accompanied by a `SHA256SUMS.txt` file and signed with the official release certificate:

- **Signer DN:** `CN=VGnotes, O=pacale`
- **SHA-256 Certificate Fingerprint:** `93c2cfdaf0c75de63b8a93d54ed4a2700bb40a56005cf7efb123fcca693465cc`
