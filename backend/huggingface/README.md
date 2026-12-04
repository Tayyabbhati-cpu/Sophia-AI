---
title: Sophia AI Cloud Browser
emoji: 🌐
colorFrom: indigo
colorTo: purple
sdk: docker
app_port: 7860
pinned: false
short_description: Sophia AI Phase 3 Playwright Cloud Browser Automation Backend
---

# Sophia AI — Cloud Browser Automation Backend (Hugging Face Spaces)

Headless Chromium automation worker for **Sophia AI (Phase 3)** built with **Node.js + Express + Playwright**.

## Security & Architecture
- **Firebase Authentication Required**: Every `/api/v1/*` endpoint verifies a valid Firebase ID Token (`Authorization: Bearer <idToken>`) issued by `FIREBASE_PROJECT_ID`.
- **Per-User Isolation**: Browser contexts and task queues are isolated per authenticated `uid`.
- **SSRF & Scheme Guard**: Blocks `file://`, `javascript:`, `data:`, `localhost`, `127.0.0.0/8`, private RFC1918 subnets, and cloud metadata endpoints (`169.254.169.254`).
- **Safe Form Interaction**: Forms stop in `AWAITING_CONFIRMATION` preview mode until explicit user confirmation from the Sophia Android app.
- **Zero Bypass**: CAPTCHA, Login, 2FA, and Paywalls pause cleanly and return `NEEDS_USER`.

## Required Space Variables (Settings -> Variables and secrets)
- `FIREBASE_PROJECT_ID` = `gen-lang-client-0909237594`
- `BROWSER_HEADLESS` = `true`
- `MAX_CONCURRENT_SESSIONS` = `3`
- `TASK_TIMEOUT_MS` = `55000`
- `ALLOW_INSECURE_DEV_UID` = `false`
