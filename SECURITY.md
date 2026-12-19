# Security

- Never commit `.env`, Huawei client secrets, OAuth tokens, API keys, signing keys, or biometric files.
- Deploy the Huawei bridge only behind HTTPS and a firewall/reverse proxy.
- Use a unique high-entropy APP_API_KEY and 32-byte encryption key.
- The Huawei bridge is intended for a single-user private deployment in this release.
- Report security issues privately to the repository owner; do not publish tokens or health data in issue trackers.
