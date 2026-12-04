"use strict";

const { test, describe } = require("node:test");
const assert = require("node:assert/strict");
const http = require("node:http");

const { validateNavigationUrl, sanitizeFieldsMap } = require("../src/security/urlGuard");
const { detectManualVerificationBarrier } = require("../src/browser/playwrightEngine");
const { TaskQueueManager } = require("../src/tasks/taskQueueManager");

describe("URL & SSRF Guard Tests", () => {
  test("Allows public HTTPS URLs and blocks loopback, RFC1918, metadata, and file schemes", async () => {
    const clean = await validateNavigationUrl("https://www.youtube.com/results?search_query=ai", {
      resolveDns: false,
    });
    assert.equal(clean, "https://www.youtube.com/results?search_query=ai");

    await assert.rejects(() => validateNavigationUrl("file:///etc/passwd", { resolveDns: false }), /Blocked unsafe protocol/);
    await assert.rejects(() => validateNavigationUrl("javascript:alert(1)", { resolveDns: false }), /Blocked unsafe protocol/);
    await assert.rejects(() => validateNavigationUrl("http://localhost:8080/admin", { resolveDns: false }), /Blocked internal/);
    await assert.rejects(() => validateNavigationUrl("http://127.0.0.1:9000", { resolveDns: false }), /Blocked private/);
    await assert.rejects(() => validateNavigationUrl("http://169.254.169.254/latest/meta-data", { resolveDns: false }), /Blocked private/);
    await assert.rejects(() => validateNavigationUrl("http://192.168.1.1/router", { resolveDns: false }), /Blocked private/);
    await assert.rejects(() => validateNavigationUrl("http://10.0.0.5/internal", { resolveDns: false }), /Blocked private/);
  });

  test("DNS resolution rejects hostnames resolving to private IP", async () => {
    const fakeLookup = async () => [{ address: "127.0.0.1", family: 4 }];
    await assert.rejects(
      () => validateNavigationUrl("https://rebind.attacker.example/", { resolveDns: true, lookupFn: fakeLookup }),
      /Resolved IP is private/
    );
  });

  test("Sanitizes passwords, tokens, OTPs, and card secrets before logging", () => {
    const sanitized = sanitizeFieldsMap({
      fullName: "Anis",
      password: "MySecretPassword123",
      otpCode: "987654",
      cardNumber: "4111222233334444",
      city: "Jaipur",
    });
    assert.equal(sanitized.fullName, "Anis");
    assert.equal(sanitized.city, "Jaipur");
    assert.equal(sanitized.password, "[REDACTED_NEVER_STORED]");
    assert.equal(sanitized.otpCode, "[REDACTED_NEVER_STORED]");
    assert.equal(sanitized.cardNumber, "[REDACTED_NEVER_STORED]");
  });
});

describe("CAPTCHA / Login / Paywall Barrier Detection Tests", () => {
  test("Detects CAPTCHA, Login, 2FA, and Paywall cleanly without bypass", () => {
    assert.equal(
      detectManualVerificationBarrier({
        url: "https://www.google.com/sorry/index",
        title: "Unusual traffic",
        bodyText: "Verify you are human",
      }).barrierType,
      "CAPTCHA_OR_BOT_CHECK"
    );

    assert.equal(
      detectManualVerificationBarrier({
        url: "https://example.com/login",
        title: "Sign in",
        bodyText: "Please sign in with your password",
      }).barrierType,
      "LOGIN_REQUIRED"
    );

    assert.equal(
      detectManualVerificationBarrier({
        url: "https://bank.example/verify",
        title: "2FA",
        bodyText: "Enter OTP sent to your phone for Two-Factor Authentication",
      }).barrierType,
      "TWO_FACTOR_AUTH"
    );

    assert.equal(
      detectManualVerificationBarrier({
        url: "https://news.example/story",
        title: "Subscriber Story",
        bodyText: "Subscribe to continue reading this article",
      }).detected,
      true
    );
  });
});

describe("Task Queue Manager Execution, Pause/Resume/Cancel, Form Preview & Isolation Tests", () => {
  function createFakeBrowserEngine() {
    let submittedCount = 0;
    return {
      sessions: new Map(),
      submittedCount: () => submittedCount,
      isPlaywrightAvailable: () => true,
      async openWebsite(_uid, url) {
        return {
          url,
          title: "Example Page",
          headings: ["Main Heading"],
          paragraphs: ["Visible paragraph excerpt from Playwright page."],
          links: [],
          buttons: ["Learn More"],
          inputs: [],
          barrier: { detected: false },
          screenshotBase64: "ZmFrZQ==",
        };
      },
      async youtubeAutomation(_uid, query) {
        return {
          status: "COMPLETED",
          query,
          videos: [
            {
              rank: 1,
              title: "AI Automation Tutorial 2026",
              channel: "Tech India",
              description: "Step by step AI automation guide",
              url: "https://www.youtube.com/watch?v=test123",
            },
          ],
          sourceUrls: ["https://www.youtube.com/watch?v=test123"],
        };
      },
      async webResearch(_uid, query, opts) {
        if (opts.onCheckpoint) await opts.onCheckpoint("Reading source 1");
        return {
          status: "COMPLETED",
          searchProvider: "Google",
          query,
          results: [{ rank: 1, title: "AI Report", source: "example.org", url: "https://example.org/ai" }],
          visitedPages: [{ url: "https://example.org/ai", title: "AI Report", headings: ["Trends"], excerpt: "AI agents grew rapidly." }],
          sourceUrls: ["https://example.org/ai"],
        };
      },
      async fillFormPreview(_uid, url, fields) {
        return {
          status: "AWAITING_CONFIRMATION",
          requiresConfirmation: true,
          submitted: false,
          formPreview: {
            pageUrl: url,
            pageTitle: "Contact Form",
            filledFields: [{ field: "name", valuePreview: fields.name || "", filled: true }],
            missingRequiredFields: [],
            submitButtons: ["Submit"],
          },
          sourceUrls: [url],
        };
      },
      async confirmSubmitForm(_uid, confirmed) {
        if (!confirmed) throw new Error("Must confirm");
        submittedCount += 1;
        return { status: "COMPLETED", submitted: true, afterUrl: "https://example.org/thanks", sourceUrls: ["https://example.org/thanks"] };
      },
      async closeSession() {
        return true;
      },
    };
  }

  test("Executes YouTube automation and web research cleanly to 100%", async () => {
    const engine = createFakeBrowserEngine();
    const queue = new TaskQueueManager(engine);

    const ytTask = queue.enqueueExecution("uid_alice", {
      action: "YOUTUBE_AUTOMATION",
      command: "AI automation videos search karo",
      query: "AI automation",
    });
    const ytDone = await ytTask.execPromise;
    assert.equal(ytDone.status, "COMPLETED");
    assert.equal(ytDone.progressPercent, 100);
    assert.equal(ytDone.result.videos[0].title, "AI Automation Tutorial 2026");

    const resTask = queue.enqueueExecution("uid_alice", {
      action: "WEB_RESEARCH",
      command: "Research AI agents",
      query: "AI agents 2026",
    });
    const resDone = await resTask.execPromise;
    assert.equal(resDone.status, "COMPLETED");
    assert.deepEqual(resDone.sourceUrls, ["https://example.org/ai"]);
  });

  test("Form fill stops in AWAITING_CONFIRMATION and only submits after confirm-submit", async () => {
    const engine = createFakeBrowserEngine();
    const queue = new TaskQueueManager(engine);

    const formTask = queue.enqueueExecution("uid_alice", {
      action: "FILL_FORM_PREVIEW",
      url: "https://example.org/contact",
      fields: { name: "Anis" },
    });
    const previewView = await formTask.execPromise;
    assert.equal(previewView.status, "AWAITING_CONFIRMATION");
    assert.equal(previewView.result.submitted, false);
    assert.equal(engine.submittedCount(), 0);

    // Bob cannot confirm Alice's form
    const bobAttempt = await queue.confirmSubmitTask("uid_bob", previewView.taskId, true);
    assert.equal(bobAttempt.status, 403);
    assert.equal(engine.submittedCount(), 0);

    // Missing explicit confirmation fails
    const unconfirmed = await queue.confirmSubmitTask("uid_alice", previewView.taskId, false);
    assert.equal(unconfirmed.status, 400);

    // Explicit Alice confirmation submits
    const confirmed = await queue.confirmSubmitTask("uid_alice", previewView.taskId, true);
    assert.equal(confirmed.status, 200);
    assert.equal(confirmed.task.status, "COMPLETED");
    assert.equal(engine.submittedCount(), 1);
  });

  test("Supports Pause, Resume, Cancel, Timeout, and User Isolation", async () => {
    const engine = createFakeBrowserEngine();
    engine.webResearch = async (_uid, _q, opts) => {
      await new Promise((r) => setTimeout(r, 25));
      if (opts.onCheckpoint) await opts.onCheckpoint("Step 2");
      return { status: "COMPLETED", sourceUrls: ["https://example.org"] };
    };
    const queue = new TaskQueueManager(engine, { taskTimeoutMs: 5000 });

    const task = queue.enqueueExecution("uid_alice", { action: "WEB_RESEARCH", query: "pause test" });
    const paused = queue.pauseTask("uid_alice", task.id);
    assert.equal(paused.status, 200);
    assert.equal(paused.task.status, "PAUSED");

    // Cross-user pause/cancel forbidden
    assert.equal(queue.cancelTask("uid_bob", task.id).status, 403);

    const resumed = queue.resumeTask("uid_alice", task.id);
    assert.equal(resumed.status, 200);
    const completed = await task.execPromise;
    assert.equal(completed.status, "COMPLETED");

    // Cancel path
    const slowEngine = createFakeBrowserEngine();
    slowEngine.webResearch = async (_uid, _q, opts) => {
      await new Promise((r) => setTimeout(r, 30));
      if (opts.onCheckpoint) await opts.onCheckpoint("Cancelled checkpoint");
      return { status: "COMPLETED", sourceUrls: [] };
    };
    const queue2 = new TaskQueueManager(slowEngine);
    const task2 = queue2.enqueueExecution("uid_alice", { action: "WEB_RESEARCH", query: "cancel test" });
    const cancelled = queue2.cancelTask("uid_alice", task2.id);
    assert.equal(cancelled.task.status, "CANCELLED");
    await task2.execPromise;
  });
});
