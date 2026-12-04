# Sophia AI Phase 3 – Cloud Browser Automation Backend

Real headless Chromium browser worker built with **Node.js + Express + Playwright** for Sophia AI Phase 3.

## Features
- **Firebase ID Token Verification**: Rejects unauthenticated requests and isolates browser sessions + task queues strictly by `uid`.
- **SSRF & Scheme Guard**: Blocks `file://`, `javascript:`, `data:`, `localhost`, `127.0.0.0/8`, private RFC1918 ranges, and cloud metadata IPs (`169.254.169.254`).
- **Real Browser Automation**:
  - Open websites, manage tabs, go back/forward/refresh, scroll, extract headings/paragraphs/links/buttons/inputs, capture bounded verification screenshots.
  - Web Search & multi-source Research collector returning verified URLs and extracted snippets.
  - YouTube Search & channel/video reader returning real video titles, channels, URLs, and descriptions.
  - Website Form Interaction (`detect`, `fill`, `select`, `validate`, `preview`) — **strictly stops before submission** until the user explicitly triggers `/api/v1/tasks/:id/confirm-submit`.
  - Automatic detection of CAPTCHA / Login / 2FA / Paywall (`MANUAL_VERIFICATION_REQUIRED`) — never attempts bypass.

## Local Quick Run
```bash
cd backend
cp .env.example .env
npm install
npx playwright install chromium
npm start
```

## Deploy to Google Cloud Run (Recommended)
```bash
cd backend
gcloud run deploy sophia-cloud-browser \
  --source . \
  --platform managed \
  --region asia-south1 \
  --memory 2Gi \
  --cpu 2 \
  --allow-unauthenticated \
  --set-env-vars FIREBASE_PROJECT_ID=gen-lang-client-0909237594,BROWSER_HEADLESS=true
```
*(Unauthenticated Cloud Run ingress is safe because every `/api/v1/*` route enforces a valid Firebase Auth ID token via `Authorization: Bearer <token>` and `/health` only reports service readiness.)*

## Connect From Your Phone (Sophia AI Android App)
1. Deploy this `/backend` folder to **Cloud Run**, **Railway**, or **Render** (using the included `Dockerfile`).
2. Copy the deployed `https://...` URL (for example `https://sophia-cloud-browser-xyz.a.run.app`).
3. Open **Sophia AI** on your phone -> **Settings** -> **Sign in with Google** -> paste your backend URL into **Cloud Browser Backend URL** -> tap **Test Cloud Backend**.
