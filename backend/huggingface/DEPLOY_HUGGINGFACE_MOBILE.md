# Sophia AI — Zero-Card Mobile Deployment Guide (Hugging Face Spaces Docker)

Deploy your **Sophia AI Phase 3 Cloud Browser Backend** directly from your Android phone (**Motorola Edge 50 Fusion, Android 16**) with **₹0 cost** and **NO credit card required**.

---

## Step 1: Create a Free Hugging Face Account (Phone Browser)
1. Open Chrome on your phone and go to **https://huggingface.co/join**.
2. Sign up with your email (`anisabhati007@gmail.com` or preferred email) and verify your email address. *(No payment card is asked.)*

---

## Step 2: Create a New Free Docker Space
1. Go to **https://huggingface.co/new-space**.
2. Fill in:
   - **Space name**: `sophia-cloud-browser` (or any unique name)
   - **License**: `mit` or `apache-2.0`
   - **Select the Space SDK**: Tap **Docker** → Choose **Blank**
   - **Space hardware**: Keep **CPU basic (2 vCPU · 16 GB RAM · FREE)**
   - **Visibility**: **Public** *(Required for free direct HTTPS `/health` + Android app reachability; do NOT worry—your `/api/v1/*` routes still strictly reject anyone without your Google/Firebase Auth token!)*
3. Tap **Create Space**.

---

## Step 3: Set Environment Variables (No Secrets Needed in Code)
1. Inside your new Space, tap **Settings** (top tabs) → scroll to **Variables and secrets**.
2. Tap **New variable** and add these **Variables** (not hardcoded in files):
   - Name: `FIREBASE_PROJECT_ID` → Value: `gen-lang-client-0909237594`
   - Name: `BROWSER_HEADLESS` → Value: `true`
   - Name: `MAX_CONCURRENT_SESSIONS` → Value: `3`
   - Name: `TASK_TIMEOUT_MS` → Value: `55000`
   - Name: `ALLOW_INSECURE_DEV_UID` → Value: `false`

---

## Step 4: Upload Backend Files From Your Phone
In your Space, tap the **Files** tab → **Add file** → **Upload files** (or **Create a new file**) so the Space root looks exactly like this:

```text
├── README.md        <-- copy from backend/huggingface/README.md
├── Dockerfile       <-- copy from backend/huggingface/Dockerfile
├── .dockerignore    <-- copy from backend/huggingface/.dockerignore
├── package.json     <-- copy from backend/package.json
└── src/
    ├── server.js                    <-- from backend/src/server.js
    ├── browser/
    │   └── playwrightEngine.js      <-- from backend/src/browser/playwrightEngine.js
    ├── security/
    │   ├── authMiddleware.js        <-- from backend/src/security/authMiddleware.js
    │   └── urlGuard.js              <-- from backend/src/security/urlGuard.js
    └── tasks/
        └── taskQueueManager.js      <-- from backend/src/tasks/taskQueueManager.js
```

> **Tip for Mobile**: After committing `Dockerfile` and `README.md`, Hugging Face automatically starts building your Docker container. Watch the **Logs** tab (Build + Container logs) until status changes from **Building** to **Running**.

---

## Step 5: Find & Test Your Live HTTPS Space URL
1. Tap the **`⋮` (three dots)** menu in your Space header → **Embed this Space**.
2. Copy the **Direct URL**, which looks like:
   `https://YOUR_USERNAME-sophia-cloud-browser.hf.space`
3. Open a new Chrome tab on your phone and visit:
   `https://YOUR_USERNAME-sophia-cloud-browser.hf.space/health`
4. Verify it returns JSON similar to:
   ```json
   {
     "status": "ok",
     "service": "sophia-cloud-browser",
     "playwrightAvailable": true,
     "activeSessions": 0
   }
   ```
   *(If the Space was sleeping, wait 20–45 seconds and refresh once until it wakes.)*

---

## Step 6: Connect Sophia AI on Your Android 16 Device
1. Open **Sophia AI** → **Settings**.
2. In **Google Account & Cloud Sync**, tap **Sign in with Google**.
3. In **Cloud Browser Backend**, paste:
   `https://YOUR_USERNAME-sophia-cloud-browser.hf.space` *(no trailing slash needed)*
4. Tap **Save URL**, then tap **Test Cloud Backend**.
5. Confirm the status turns green: **Connected (Playwright Chromium Ready)**.

---

## Handling Hugging Face Free-Tier Sleep (48 Hours Inactivity)
- Hugging Face Free CPU Spaces automatically go to **Sleep** after 48 hours with no requests.
- When asleep, the first request wakes the Space (typically **15–45 seconds**).
- If you tap **Test Cloud Backend** right after a long break and see a timeout or 503 while it boots, wait ~30 seconds and tap **Test Cloud Backend** again (or approve applying the automatic wake-up retry patch in `RemotePlaywrightBrowserAgent.kt`).
