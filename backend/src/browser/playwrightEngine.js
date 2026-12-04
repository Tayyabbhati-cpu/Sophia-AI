"use strict";

const { validateNavigationUrl, sanitizeFieldsMap } = require("../security/urlGuard");

const DEFAULT_USER_AGENT =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36";

function loadPlaywrightChromium() {
  try {
    const pw = require("playwright");
    return pw.chromium || null;
  } catch {
    return null;
  }
}

/**
 * Detects CAPTCHA, login walls, 2FA prompts, or paywalls without ever trying to bypass them.
 */
function detectManualVerificationBarrier(snapshot = {}) {
  const url = String(snapshot.url || "").toLowerCase();
  const title = String(snapshot.title || "").toLowerCase();
  const body = String(snapshot.bodyText || "").toLowerCase().slice(0, 4000);

  if (
    url.includes("/sorry/index") ||
    title.includes("unusual traffic") ||
    body.includes("our systems have detected unusual traffic") ||
    body.includes("i'm not a robot") ||
    body.includes("verify you are human") ||
    body.includes("cf-turnstile") ||
    body.includes("captcha")
  ) {
    return {
      detected: true,
      barrierType: "CAPTCHA_OR_BOT_CHECK",
      reason: "Website requested human CAPTCHA verification. Sophia paused automatically without bypassing it.",
    };
  }

  if (
    body.includes("two-factor authentication") ||
    body.includes("enter verification code") ||
    body.includes("enter otp") ||
    body.includes("2-step verification")
  ) {
    return {
      detected: true,
      barrierType: "TWO_FACTOR_AUTH",
      reason: "Website requires 2FA/OTP verification. Please complete login yourself.",
    };
  }

  if (
    (url.includes("/login") || url.includes("/signin") || url.includes("accounts.google.com")) &&
    (body.includes("sign in") || body.includes("log in")) &&
    body.includes("password")
  ) {
    return {
      detected: true,
      barrierType: "LOGIN_REQUIRED",
      reason: "Website requires account login. Sophia never enters passwords or bypasses logins automatically.",
    };
  }

  if (
    body.includes("subscribe to continue reading") ||
    body.includes("subscription required") ||
    body.includes("members-only story")
  ) {
    return {
      detected: true,
      barrierType: "PAYWALL_RESTRICTED",
      reason: "Content appears to be behind a paywall.",
    };
  }

  return { detected: false, barrierType: null, reason: null };
}

class PlaywrightBrowserEngine {
  constructor(options = {}) {
    this.headless = options.headless ?? process.env.BROWSER_HEADLESS !== "false";
    this.maxConcurrentSessions = Number.parseInt(
      options.maxConcurrentSessions || process.env.MAX_CONCURRENT_SESSIONS || "4",
      10
    );
    this.chromium = options.chromiumLoader ? options.chromiumLoader() : loadPlaywrightChromium();
    this.browser = null;
    this.sessions = new Map(); // userId -> { context, pages: [], activeTabIndex: 0, lastUsedAt }
  }

  isPlaywrightAvailable() {
    return Boolean(this.chromium);
  }

  async ensureBrowser() {
    if (!this.chromium) {
      throw new Error(
        "Playwright Chromium runtime is not installed on this server. Run `npx playwright install chromium` or deploy with the included Dockerfile."
      );
    }
    if (!this.browser || (typeof this.browser.isConnected === "function" && !this.browser.isConnected())) {
      this.browser = await this.chromium.launch({
        headless: this.headless,
        args: ["--no-sandbox", "--disable-dev-shm-usage"],
      });
    }
    return this.browser;
  }

  async getOrCreateSession(userId) {
    let session = this.sessions.get(userId);
    if (session && (!session.context || session.pages.length === 0)) {
      this.sessions.delete(userId);
      session = null;
    }
    if (session) {
      session.lastUsedAt = Date.now();
      return session;
    }

    if (this.sessions.size >= this.maxConcurrentSessions) {
      // Evict oldest idle session safely
      let oldestUid = null;
      let oldestTime = Number.MAX_SAFE_INTEGER;
      for (const [uid, s] of this.sessions.entries()) {
        if (s.lastUsedAt < oldestTime) {
          oldestTime = s.lastUsedAt;
          oldestUid = uid;
        }
      }
      if (oldestUid) {
        await this.closeSession(oldestUid);
      }
    }

    const browser = await this.ensureBrowser();
    const context = await browser.newContext({
      viewport: { width: 1280, height: 800 },
      userAgent: DEFAULT_USER_AGENT,
      locale: "en-IN",
    });

    const page = await context.newPage();
    page.setDefaultTimeout(20000);
    session = {
      context,
      pages: [page],
      activeTabIndex: 0,
      lastUsedAt: Date.now(),
    };
    this.sessions.set(userId, session);
    return session;
  }

  getActivePage(session) {
    const idx = Math.max(0, Math.min(session.activeTabIndex, session.pages.length - 1));
    session.activeTabIndex = idx;
    return session.pages[idx];
  }

  async closeSession(userId) {
    const session = this.sessions.get(userId);
    if (!session) return false;
    this.sessions.delete(userId);
    try {
      await session.context.close();
    } catch {
      // Ignore cleanup errors
    }
    return true;
  }

  async shutdown() {
    for (const uid of [...this.sessions.keys()]) {
      await this.closeSession(uid);
    }
    if (this.browser) {
      try {
        await this.browser.close();
      } catch {
        // Ignore shutdown errors
      }
      this.browser = null;
    }
  }

  async capturePageSnapshot(page, includeScreenshot = true) {
    const domData = await page.evaluate(() => {
      const headings = Array.from(document.querySelectorAll("h1, h2, h3"))
        .map((el) => (el.innerText || "").trim())
        .filter(Boolean)
        .slice(0, 15);

      const paragraphs = Array.from(document.querySelectorAll("p, article p, main p, li"))
        .map((el) => (el.innerText || "").trim())
        .filter((txt) => txt.length > 25)
        .slice(0, 18);

      const links = Array.from(document.querySelectorAll("a[href]"))
        .map((el) => ({
          text: (el.innerText || el.getAttribute("aria-label") || "").trim().slice(0, 120),
          href: el.href,
        }))
        .filter((l) => l.text && /^https?:/i.test(l.href))
        .slice(0, 20);

      const buttons = Array.from(document.querySelectorAll("button, input[type='submit'], a[role='button']"))
        .map((el) => (el.innerText || el.value || el.getAttribute("aria-label") || "").trim())
        .filter(Boolean)
        .slice(0, 15);

      const inputs = Array.from(document.querySelectorAll("form input, form select, form textarea, input, select, textarea"))
        .map((el) => ({
          tag: el.tagName.toLowerCase(),
          type: (el.getAttribute("type") || "text").toLowerCase(),
          name: el.getAttribute("name") || el.id || "",
          placeholder: el.getAttribute("placeholder") || "",
          label: el.getAttribute("aria-label") || "",
          required: el.hasAttribute("required"),
        }))
        .filter((item) => item.type !== "hidden")
        .slice(0, 25);

      const bodyText = (document.body ? document.body.innerText : "").trim().slice(0, 6000);
      return {
        url: window.location.href,
        title: document.title || "",
        headings,
        paragraphs,
        links,
        buttons,
        inputs,
        bodyText,
      };
    });

    const barrier = detectManualVerificationBarrier(domData);
    let screenshotBase64 = "";
    if (includeScreenshot && typeof page.screenshot === "function") {
      try {
        const buffer = await page.screenshot({ type: "jpeg", quality: 42, fullPage: false });
        if (buffer) {
          screenshotBase64 = Buffer.from(buffer).toString("base64");
        }
      } catch {
        screenshotBase64 = "";
      }
    }

    return {
      ...domData,
      barrier,
      screenshotBase64,
    };
  }

  async openWebsite(userId, rawUrl, options = {}) {
    const safeUrl = await validateNavigationUrl(rawUrl);
    const session = await this.getOrCreateSession(userId);
    let page = this.getActivePage(session);
    if (options.newTab) {
      page = await session.context.newPage();
      session.pages.push(page);
      session.activeTabIndex = session.pages.length - 1;
    }

    await page.goto(safeUrl, { waitUntil: "domcontentloaded", timeout: 25000 });
    await validateNavigationUrl(page.url());
    const snap = await this.capturePageSnapshot(page, options.screenshot !== false);
    return {
      ...snap,
      tabCount: session.pages.length,
      activeTabIndex: session.activeTabIndex,
    };
  }

  async browserControl(userId, controlAction, payload = {}) {
    const session = await this.getOrCreateSession(userId);
    let page = this.getActivePage(session);

    switch (controlAction) {
      case "BACK":
        await page.goBack({ waitUntil: "domcontentloaded" }).catch(() => null);
        break;
      case "FORWARD":
        await page.goForward({ waitUntil: "domcontentloaded" }).catch(() => null);
        break;
      case "REFRESH":
        await page.reload({ waitUntil: "domcontentloaded" });
        break;
      case "SCROLL_DOWN":
        await page.evaluate(() => window.scrollBy(0, 650));
        break;
      case "SCROLL_UP":
        await page.evaluate(() => window.scrollBy(0, -650));
        break;
      case "NEW_TAB": {
        const newPage = await session.context.newPage();
        session.pages.push(newPage);
        session.activeTabIndex = session.pages.length - 1;
        page = newPage;
        if (payload.url) {
          const safeUrl = await validateNavigationUrl(payload.url);
          await page.goto(safeUrl, { waitUntil: "domcontentloaded" });
        }
        break;
      }
      case "SWITCH_TAB": {
        const idx = Number.parseInt(payload.tabIndex ?? "0", 10);
        if (!Number.isNaN(idx) && idx >= 0 && idx < session.pages.length) {
          session.activeTabIndex = idx;
          page = session.pages[idx];
        }
        break;
      }
      case "CLOSE_TAB": {
        if (session.pages.length > 1) {
          const removed = session.pages.splice(session.activeTabIndex, 1)[0];
          await removed.close().catch(() => null);
          session.activeTabIndex = Math.max(0, session.activeTabIndex - 1);
          page = this.getActivePage(session);
        }
        break;
      }
      case "CLICK_TEXT": {
        const target = String(payload.text || "").trim();
        if (!target) throw new Error("Missing link/button text to click.");
        await page.getByText(target, { exact: false }).first().click({ timeout: 8000 });
        await page.waitForLoadState("domcontentloaded").catch(() => null);
        await validateNavigationUrl(page.url());
        break;
      }
      default:
        throw new Error(`Unsupported browser control action: ${controlAction}`);
    }

    const snap = await this.capturePageSnapshot(page, true);
    return {
      ...snap,
      tabCount: session.pages.length,
      activeTabIndex: session.activeTabIndex,
    };
  }

  async webResearch(userId, query, options = {}) {
    const cleanQuery = String(query || "").trim();
    if (!cleanQuery) throw new Error("Search query cannot be empty.");
    const maxResults = Math.min(Math.max(Number(options.maxResults || 5), 1), 8);
    const maxPagesToRead = Math.min(Math.max(Number(options.maxPages || 3), 1), 4);

    const session = await this.getOrCreateSession(userId);
    const page = this.getActivePage(session);

    // Try Google Search first, automatically switch to DuckDuckGo HTML if Google presents CAPTCHA
    const googleUrl = `https://www.google.com/search?q=${encodeURIComponent(cleanQuery)}&hl=en`;
    await page.goto(googleUrl, { waitUntil: "domcontentloaded", timeout: 20000 });
    let searchSnap = await this.capturePageSnapshot(page, false);

    let searchProvider = "Google";
    let searchItems = [];

    if (searchSnap.barrier.detected) {
      // Honest non-bypass fallback to permitted DuckDuckGo HTML search page
      const ddgUrl = `https://html.duckduckgo.com/html/?q=${encodeURIComponent(cleanQuery)}`;
      await page.goto(ddgUrl, { waitUntil: "domcontentloaded", timeout: 20000 });
      searchSnap = await this.capturePageSnapshot(page, false);
      searchProvider = "DuckDuckGo";
      if (searchSnap.barrier.detected) {
        return {
          status: "NEEDS_USER",
          barrier: searchSnap.barrier,
          searchProvider,
          results: [],
          visitedPages: [],
          sourceUrls: [],
        };
      }
      searchItems = await page.evaluate((limit) => {
        const anchors = Array.from(document.querySelectorAll("a.result__a, a[href]"));
        const out = [];
        const seen = new Set();
        for (const a of anchors) {
          const href = a.href || "";
          const title = (a.innerText || "").trim();
          if (!title || !/^https?:/i.test(href) || href.includes("duckduckgo.com") || seen.has(href)) continue;
          seen.add(href);
          out.push({ rank: out.length + 1, title: title.slice(0, 140), source: new URL(href).hostname, url: href });
          if (out.length >= limit) break;
        }
        return out;
      }, maxResults);
    } else {
      searchItems = await page.evaluate((limit) => {
        const blocks = Array.from(document.querySelectorAll("div.g a[href], h3"));
        const out = [];
        const seen = new Set();
        for (const node of blocks) {
          const anchor = node.tagName === "A" ? node : node.closest("a");
          if (!anchor) continue;
          const href = anchor.href || "";
          const title = (node.innerText || anchor.innerText || "").trim();
          if (
            !title ||
            !/^https?:/i.test(href) ||
            href.includes("google.com/search") ||
            href.includes("accounts.google.com") ||
            seen.has(href)
          ) {
            continue;
          }
          seen.add(href);
          out.push({ rank: out.length + 1, title: title.slice(0, 140), source: new URL(href).hostname, url: href });
          if (out.length >= limit) break;
        }
        return out;
      }, maxResults);
    }

    const visitedPages = [];
    for (const item of searchItems.slice(0, maxPagesToRead)) {
      if (typeof options.onCheckpoint === "function") {
        await options.onCheckpoint(`Reading source: ${item.source}`);
      }
      try {
        await validateNavigationUrl(item.url);
        await page.goto(item.url, { waitUntil: "domcontentloaded", timeout: 15000 });
        await validateNavigationUrl(page.url());
        const pageSnap = await this.capturePageSnapshot(page, false);
        if (pageSnap.barrier.detected) {
          visitedPages.push({
            url: item.url,
            title: item.title,
            blockedReason: pageSnap.barrier.reason,
            headings: [],
            excerpt: pageSnap.barrier.reason,
          });
          continue;
        }
        visitedPages.push({
          url: pageSnap.url,
          title: pageSnap.title || item.title,
          headings: pageSnap.headings.slice(0, 6),
          excerpt: pageSnap.paragraphs.slice(0, 4).join(" ").slice(0, 1200),
        });
      } catch (err) {
        visitedPages.push({
          url: item.url,
          title: item.title,
          error: err.message,
          headings: [],
          excerpt: "",
        });
      }
    }

    return {
      status: "COMPLETED",
      searchProvider,
      query: cleanQuery,
      results: searchItems,
      visitedPages,
      sourceUrls: visitedPages.map((p) => p.url).filter(Boolean),
    };
  }

  async youtubeAutomation(userId, query, options = {}) {
    const cleanQuery = String(query || "").trim();
    if (!cleanQuery) throw new Error("YouTube query cannot be empty.");
    const mode = options.mode || "SEARCH_VIDEOS"; // SEARCH_VIDEOS | SEARCH_CHANNELS | OPEN_VIDEO
    const session = await this.getOrCreateSession(userId);
    const page = this.getActivePage(session);

    const spParam = mode === "SEARCH_CHANNELS" ? "&sp=EgIQAg%253D%253D" : "";
    const targetUrl = `https://www.youtube.com/results?search_query=${encodeURIComponent(cleanQuery)}${spParam}`;
    await page.goto(targetUrl, { waitUntil: "domcontentloaded", timeout: 25000 });
    await page.waitForTimeout(1500);

    const ytSnap = await this.capturePageSnapshot(page, true);
    if (ytSnap.barrier.detected) {
      return {
        status: "NEEDS_USER",
        barrier: ytSnap.barrier,
        videos: [],
        sourceUrls: [targetUrl],
      };
    }

    const videos = await page.evaluate(() => {
      const renderers = Array.from(document.querySelectorAll("ytd-video-renderer, ytd-channel-renderer")).slice(0, 8);
      return renderers
        .map((el, idx) => {
          const titleEl = el.querySelector("#video-title, #channel-title, a#video-title");
          const channelEl = el.querySelector("#channel-name a, #text.ytd-channel-name, #subscribers");
          const descEl = el.querySelector("#description-text, .metadata-snippet-text");
          const linkEl = el.querySelector("a#video-title, a#main-link, a[href*='watch?v='], a[href*='/@']");
          const href = linkEl ? linkEl.href : "";
          const title = titleEl ? (titleEl.innerText || titleEl.getAttribute("title") || "").trim() : "";
          return {
            rank: idx + 1,
            title,
            channel: channelEl ? (channelEl.innerText || "").trim() : "",
            description: descEl ? (descEl.innerText || "").trim().slice(0, 240) : "",
            url: href,
          };
        })
        .filter((v) => v.title && v.url);
    });

    let selectedVideoDetail = null;
    if (options.openFirstVideo && videos.length > 0 && videos[0].url) {
      await validateNavigationUrl(videos[0].url);
      await page.goto(videos[0].url, { waitUntil: "domcontentloaded", timeout: 20000 });
      await page.waitForTimeout(1200);
      const vidSnap = await this.capturePageSnapshot(page, true);
      selectedVideoDetail = {
        url: vidSnap.url,
        title: vidSnap.title,
        headings: vidSnap.headings.slice(0, 4),
        descriptionSnippet: vidSnap.paragraphs.slice(0, 4).join(" ").slice(0, 800),
      };
    }

    return {
      status: "COMPLETED",
      query: cleanQuery,
      searchUrl: targetUrl,
      videos,
      selectedVideoDetail,
      screenshotBase64: ytSnap.screenshotBase64,
      sourceUrls: [targetUrl, ...videos.slice(0, 5).map((v) => v.url)],
    };
  }

  /**
   * Fills form fields and validates WITHOUT EVER submitting automatically.
   */
  async fillFormPreview(userId, rawUrl, fieldValues = {}) {
    const safeUrl = await validateNavigationUrl(rawUrl);
    const session = await this.getOrCreateSession(userId);
    const page = this.getActivePage(session);
    await page.goto(safeUrl, { waitUntil: "domcontentloaded", timeout: 25000 });
    await validateNavigationUrl(page.url());

    const snap = await this.capturePageSnapshot(page, false);
    if (snap.barrier.detected) {
      return {
        status: "NEEDS_USER",
        barrier: snap.barrier,
        requiresConfirmation: false,
        formPreview: null,
      };
    }

    const filledSummary = [];
    const missingRequired = [];

    for (const input of snap.inputs) {
      const key = input.name || input.label || input.placeholder;
      if (!key) continue;
      const provided = fieldValues[key];
      const isSensitive = /(password|pass|otp|cvv|card|pin)/i.test(`${input.type} ${key}`);

      if (isSensitive) {
        filledSummary.push({
          field: key,
          valuePreview: "[SENSITIVE_SKIPPED_ENTER_MANUALLY]",
          filled: false,
        });
        continue;
      }

      if (provided !== undefined && provided !== null && String(provided).trim() !== "") {
        const selector = input.name
          ? `[name="${input.name.replace(/"/g, '\\"')}"]`
          : input.placeholder
          ? `[placeholder="${input.placeholder.replace(/"/g, '\\"')}"]`
          : null;

        if (selector) {
          try {
            if (input.tag === "select") {
              await page.selectOption(selector, String(provided));
            } else {
              await page.fill(selector, String(provided));
            }
            filledSummary.push({
              field: key,
              valuePreview: String(provided).slice(0, 120),
              filled: true,
            });
          } catch (err) {
            filledSummary.push({
              field: key,
              valuePreview: `Failed to fill: ${err.message}`,
              filled: false,
            });
          }
        }
      } else if (input.required) {
        missingRequired.push(key);
      }
    }

    const previewSnap = await this.capturePageSnapshot(page, true);
    return {
      status: "AWAITING_CONFIRMATION",
      requiresConfirmation: true,
      submitted: false,
      formPreview: {
        pageUrl: previewSnap.url,
        pageTitle: previewSnap.title,
        detectedInputs: previewSnap.inputs,
        filledFields: filledSummary,
        missingRequiredFields: missingRequired,
        sanitizedRequestFields: sanitizeFieldsMap(fieldValues),
        submitButtons: previewSnap.buttons,
        screenshotBase64: previewSnap.screenshotBase64,
        warning:
          "Preview ready. Sophia NEVER auto-submits forms with personal, financial, or sensitive data without explicit user confirmation.",
      },
      sourceUrls: [previewSnap.url],
    };
  }

  /**
   * Submits the currently previewed form ONLY when userConfirmedSubmit === true.
   */
  async confirmSubmitForm(userId, userConfirmedSubmit) {
    if (userConfirmedSubmit !== true) {
      throw new Error("Explicit user confirmation (`userConfirmedSubmit: true`) is required before submitting any form.");
    }
    const session = this.sessions.get(userId);
    if (!session) {
      throw new Error("No active browser session found for form submission.");
    }
    const page = this.getActivePage(session);
    const submitLocator = page.locator("form button[type='submit'], form input[type='submit'], button[type='submit']").first();
    const count = await submitLocator.count();
    if (count === 0) {
      throw new Error("No submit button detected on the current form page.");
    }
    await submitLocator.click({ timeout: 10000 });
    await page.waitForLoadState("domcontentloaded").catch(() => null);
    await validateNavigationUrl(page.url());
    const afterSnap = await this.capturePageSnapshot(page, true);
    return {
      status: "COMPLETED",
      submitted: true,
      afterUrl: afterSnap.url,
      afterTitle: afterSnap.title,
      afterParagraphs: afterSnap.paragraphs.slice(0, 5),
      screenshotBase64: afterSnap.screenshotBase64,
      sourceUrls: [afterSnap.url],
    };
  }
}

module.exports = {
  PlaywrightBrowserEngine,
  detectManualVerificationBarrier,
};
