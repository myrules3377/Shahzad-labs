# Shahzad premium — VIP upgrade implementation notes

Branch: `vip-black-red-agent-upgrades`

## Implemented in this branch
- Seven smoothly interpolated black/red-led color palettes and a radial animated wallpaper applied behind app destinations, including the PIN gate.
- Dashboard and bottom-navigation colors now follow the active Material palette.
- Fresh chat sessions receive a new Compose identity and only load messages created in that session; earlier conversations remain in the encrypted local archive behind its archive code.
- The main conversation remains the interaction surface. More/Tools/Explore destinations return to the Agent conversation instead of exposing per-tool chat/search panels.
- The Agent intent router exposes an auditable 1–104 tool binding map; regression tests check all 104 registered numbers, generic Q&A fallback, and specialist routing.
- Explicit Roman Urdu lock phrases are stored in the encrypted vault and remain active until the user changes language.
- For complex/public questions, the Agent prompt first searches locally indexed Upload Box documents, then may collect public Wikipedia/DuckDuckGo snippets when the input passes the public-data privacy gate. The model is instructed to preserve meaning, separate sources, and avoid unsupported additions. If all configured models fail after context gathering, Brain fallback preserves and formats those collected excerpts rather than dropping them.
- Media API Vault entries now show `Configured • adapter pending` rather than implying a provider is active when no generation adapter exists.

## Honest integration limits
- Registry/routing coverage does not mean every tool has a fully working provider adapter. Existing pending media adapters remain pending.
- Image generation, video generation, speech-to-text/audio extraction, scanned-PDF OCR, and a dedicated PDF/Bulk provider are not integrated in this repository yet. API keys alone do not activate these functions.
- Public research is limited to the currently implemented public-source lookups and privacy checks; it is not a universal web crawler.
- A successful build/test workflow verifies compilation and automated unit tests, not live third-party API credentials or device-specific UI performance.
