# Copilot repository instructions

- Hosting target is Render only. Do not use Replit or add Replit-specific files/configuration.
- Read `docs/RENDER_DEPLOY_AND_GOOGLE_DRIVE.md`, `docs/SECURITY_AND_BACKEND_CONTRACT.md` and `docs/COPILOT_RENDER_SERVER_PROMPT.md` before changing backend or deployment files.
- Keep the Android API contract compatible with `HubApi.kt` and `MessageCrypto.kt`.
- Never hardcode or commit secrets, tokens, credentials, database URLs, OAuth client secrets or administrator codes.
- Keep server-side authorization, rate limits, encrypted Drive payload storage, Postgres metadata, privacy filters and WebSocket authentication.
- Do not claim E2EE is independently audited; key rotation/revocation and external review remain incomplete.
- Do not claim Render Free tier is always-on or permanent. The Free Postgres tier expires and Free web services may spin down.
- Commit work to `feature/premium-dual-interface`. Do not merge or deploy paid infrastructure without the owner's explicit approval.
- Run Android and backend checks and report their actual results.
