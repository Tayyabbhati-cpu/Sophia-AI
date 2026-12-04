"use strict";

const crypto = require("node:crypto");

const TERMINAL_STATES = new Set(["COMPLETED", "FAILED", "CANCELLED"]);

class TaskQueueManager {
  constructor(browserEngine, options = {}) {
    this.browserEngine = browserEngine;
    this.taskTimeoutMs = Number.parseInt(
      options.taskTimeoutMs || process.env.TASK_TIMEOUT_MS || "45000",
      10
    );
    this.tasks = new Map(); // taskId -> taskRecord
  }

  createTaskRecord(userId, body) {
    const taskId = `task_${crypto.randomBytes(6).toString("hex")}`;
    const startTimeMs = Date.now();
    const action = String(body.action || "OPEN_WEBSITE").toUpperCase();
    const plannedSteps = this.buildPlanSteps(action);

    const record = {
      id: taskId,
      userId,
      action,
      command: String(body.command || action).slice(0, 500),
      url: body.url ? String(body.url) : null,
      query: body.query ? String(body.query) : null,
      payload: body,
      status: "QUEUED",
      progressPercent: 5,
      currentStep: plannedSteps[0],
      completedSteps: [],
      pendingSteps: [...plannedSteps],
      failedSteps: [],
      startTimeMs,
      completionTimeMs: null,
      sourceUrls: [],
      result: null,
      error: null,
      pauseWaiters: [],
      cancelled: false,
      paused: false,
    };
    this.tasks.set(taskId, record);
    return record;
  }

  buildPlanSteps(action) {
    switch (action) {
      case "YOUTUBE_AUTOMATION":
        return [
          "Validate safety & SSRF rules",
          "Launch isolated cloud browser",
          "Open YouTube & run search",
          "Extract video titles, channels & descriptions",
          "Verify results & prepare report",
        ];
      case "WEB_RESEARCH":
        return [
          "Validate safety & SSRF rules",
          "Launch isolated cloud browser",
          "Search Google / web sources",
          "Read multiple pages & extract citations",
          "Verify extracted research data",
        ];
      case "FILL_FORM_PREVIEW":
        return [
          "Validate safety & SSRF rules",
          "Open target website form",
          "Inspect fields & fill approved inputs",
          "Validate inputs & generate submission preview",
          "Await explicit user submit confirmation",
        ];
      default:
        return [
          "Validate safety & SSRF rules",
          "Navigate cloud browser",
          "Extract headings, paragraphs & controls",
          "Capture verification snapshot",
        ];
    }
  }

  enqueueExecution(userId, body) {
    const task = this.createTaskRecord(userId, body);
    // Start asynchronously so client can poll live step progress OR await synchronously via ?wait=true
    const execPromise = this.runTaskWithTimeout(task);
    task.execPromise = execPromise;
    return task;
  }

  async waitIfPausedOrCancelled(task, stepLabel) {
    if (task.cancelled) {
      throw new Error("TASK_CANCELLED_BY_USER");
    }
    if (task.paused) {
      task.status = "PAUSED";
      task.currentStep = `Paused: ${stepLabel}`;
      await new Promise((resolve) => {
        task.pauseWaiters.push(resolve);
      });
    }
    if (task.cancelled) {
      throw new Error("TASK_CANCELLED_BY_USER");
    }
  }

  advanceStep(task, completedIndex, nextIndex, extraUrls = []) {
    const steps = this.buildPlanSteps(task.action);
    if (completedIndex >= 0 && completedIndex < steps.length) {
      const doneStep = steps[completedIndex];
      if (!task.completedSteps.includes(doneStep)) {
        task.completedSteps.push(doneStep);
      }
      task.pendingSteps = steps.filter((s) => !task.completedSteps.includes(s));
    }
    if (nextIndex >= 0 && nextIndex < steps.length) {
      task.currentStep = steps[nextIndex];
    }
    const pct = Math.min(95, Math.round((task.completedSteps.length / steps.length) * 100));
    task.progressPercent = Math.max(task.progressPercent, pct);
    for (const u of extraUrls) {
      if (u && !task.sourceUrls.includes(u)) {
        task.sourceUrls.push(u);
      }
    }
  }

  async runTaskWithTimeout(task) {
    let timer;
    try {
      const timeoutPromise = new Promise((_, reject) => {
        timer = setTimeout(() => {
          reject(new Error(`Task timed out after ${this.taskTimeoutMs}ms`));
        }, this.taskTimeoutMs);
      });
      await Promise.race([this.executeTaskSteps(task), timeoutPromise]);
    } catch (err) {
      if (err && err.message === "TASK_CANCELLED_BY_USER") {
        task.status = "CANCELLED";
        task.error = "Task cancelled by user.";
        task.completionTimeMs = Date.now();
      } else {
        task.status = "FAILED";
        task.error = err ? err.message : "Unknown browser execution error";
        task.failedSteps.push(task.currentStep);
        task.completionTimeMs = Date.now();
        // Recover broken session automatically if Chromium crashed
        if (task.error && /target closed|browser has been closed|crash/i.test(task.error)) {
          await this.browserEngine.closeSession(task.userId);
        }
      }
    } finally {
      clearTimeout(timer);
    }
    return this.toPublicView(task);
  }

  async executeTaskSteps(task) {
    task.status = "RUNNING";
    this.advanceStep(task, 0, 1);
    await this.waitIfPausedOrCancelled(task, task.currentStep);

    const body = task.payload || {};
    let output;

    switch (task.action) {
      case "OPEN_WEBSITE": {
        this.advanceStep(task, 1, 2);
        await this.waitIfPausedOrCancelled(task, task.currentStep);
        output = await this.browserEngine.openWebsite(task.userId, body.url, {
          newTab: Boolean(body.newTab),
          screenshot: body.screenshot !== false,
        });
        this.advanceStep(task, 2, 3, [output.url]);
        if (output.barrier && output.barrier.detected) {
          task.status = "NEEDS_USER";
          task.result = output;
          task.error = output.barrier.reason;
          task.completionTimeMs = Date.now();
          return;
        }
        this.advanceStep(task, 3, -1);
        task.status = "COMPLETED";
        task.progressPercent = 100;
        task.pendingSteps = [];
        task.currentStep = "Completed";
        task.result = output;
        task.completionTimeMs = Date.now();
        return;
      }

      case "BROWSER_CONTROL": {
        this.advanceStep(task, 1, 2);
        await this.waitIfPausedOrCancelled(task, task.currentStep);
        output = await this.browserEngine.browserControl(
          task.userId,
          String(body.controlAction || "REFRESH").toUpperCase(),
          body
        );
        this.advanceStep(task, 2, 3, [output.url]);
        this.advanceStep(task, 3, -1);
        task.status = "COMPLETED";
        task.progressPercent = 100;
        task.pendingSteps = [];
        task.currentStep = "Completed";
        task.result = output;
        task.completionTimeMs = Date.now();
        return;
      }

      case "WEB_RESEARCH": {
        this.advanceStep(task, 1, 2);
        await this.waitIfPausedOrCancelled(task, task.currentStep);
        output = await this.browserEngine.webResearch(task.userId, body.query || task.command, {
          maxResults: body.maxResults || 5,
          maxPages: body.maxPages || 3,
          onCheckpoint: async (label) => {
            task.currentStep = label;
            await this.waitIfPausedOrCancelled(task, label);
          },
        });
        this.advanceStep(task, 2, 3, output.sourceUrls || []);
        this.advanceStep(task, 3, 4);
        if (output.status === "NEEDS_USER") {
          task.status = "NEEDS_USER";
          task.result = output;
          task.error = output.barrier?.reason || "Manual verification required";
          task.completionTimeMs = Date.now();
          return;
        }
        this.advanceStep(task, 4, -1);
        task.status = "COMPLETED";
        task.progressPercent = 100;
        task.pendingSteps = [];
        task.currentStep = "Completed";
        task.result = output;
        task.completionTimeMs = Date.now();
        return;
      }

      case "YOUTUBE_AUTOMATION": {
        this.advanceStep(task, 1, 2);
        await this.waitIfPausedOrCancelled(task, task.currentStep);
        output = await this.browserEngine.youtubeAutomation(task.userId, body.query || task.command, {
          mode: body.mode || "SEARCH_VIDEOS",
          openFirstVideo: Boolean(body.openFirstVideo),
        });
        this.advanceStep(task, 2, 3, output.sourceUrls || []);
        this.advanceStep(task, 3, 4);
        if (output.status === "NEEDS_USER") {
          task.status = "NEEDS_USER";
          task.result = output;
          task.error = output.barrier?.reason || "Manual verification required on YouTube";
          task.completionTimeMs = Date.now();
          return;
        }
        this.advanceStep(task, 4, -1);
        task.status = "COMPLETED";
        task.progressPercent = 100;
        task.pendingSteps = [];
        task.currentStep = "Completed";
        task.result = output;
        task.completionTimeMs = Date.now();
        return;
      }

      case "FILL_FORM_PREVIEW": {
        this.advanceStep(task, 1, 2);
        await this.waitIfPausedOrCancelled(task, task.currentStep);
        output = await this.browserEngine.fillFormPreview(task.userId, body.url, body.fields || {});
        this.advanceStep(task, 2, 3, output.sourceUrls || []);
        if (output.status === "NEEDS_USER") {
          task.status = "NEEDS_USER";
          task.result = output;
          task.error = output.barrier?.reason || "Login or CAPTCHA detected";
          task.completionTimeMs = Date.now();
          return;
        }
        // Strictly stop BEFORE submission until explicit confirm-submit call
        this.advanceStep(task, 3, 4);
        task.status = "AWAITING_CONFIRMATION";
        task.progressPercent = 85;
        task.currentStep = "Preview ready — awaiting user confirmation before submit";
        task.result = output;
        return;
      }

      default:
        throw new Error(`Unsupported automation action: ${task.action}`);
    }
  }

  getTaskForUser(userId, taskId) {
    const task = this.tasks.get(taskId);
    if (!task) return { found: false, forbidden: false, task: null };
    if (task.userId !== userId) return { found: true, forbidden: true, task: null };
    return { found: true, forbidden: false, task };
  }

  pauseTask(userId, taskId) {
    const check = this.getTaskForUser(userId, taskId);
    if (!check.found) return { status: 404, error: "Task not found" };
    if (check.forbidden) return { status: 403, error: "Forbidden: task belongs to another user" };
    const task = check.task;
    if (TERMINAL_STATES.has(task.status)) {
      return { status: 409, error: `Cannot pause task in terminal state ${task.status}` };
    }
    task.paused = true;
    task.status = "PAUSED";
    return { status: 200, task: this.toPublicView(task) };
  }

  resumeTask(userId, taskId) {
    const check = this.getTaskForUser(userId, taskId);
    if (!check.found) return { status: 404, error: "Task not found" };
    if (check.forbidden) return { status: 403, error: "Forbidden: task belongs to another user" };
    const task = check.task;
    task.paused = false;
    if (task.status === "PAUSED") {
      task.status = "RUNNING";
    }
    while (task.pauseWaiters.length > 0) {
      const resolve = task.pauseWaiters.shift();
      resolve();
    }
    return { status: 200, task: this.toPublicView(task) };
  }

  cancelTask(userId, taskId) {
    const check = this.getTaskForUser(userId, taskId);
    if (!check.found) return { status: 404, error: "Task not found" };
    if (check.forbidden) return { status: 403, error: "Forbidden: task belongs to another user" };
    const task = check.task;
    task.cancelled = true;
    task.paused = false;
    while (task.pauseWaiters.length > 0) {
      const resolve = task.pauseWaiters.shift();
      resolve();
    }
    if (!TERMINAL_STATES.has(task.status)) {
      task.status = "CANCELLED";
      task.error = "Cancelled by user";
      task.completionTimeMs = Date.now();
    }
    return { status: 200, task: this.toPublicView(task) };
  }

  async confirmSubmitTask(userId, taskId, userConfirmedSubmit) {
    const check = this.getTaskForUser(userId, taskId);
    if (!check.found) return { status: 404, error: "Task not found" };
    if (check.forbidden) return { status: 403, error: "Forbidden: task belongs to another user" };
    const task = check.task;
    if (task.action !== "FILL_FORM_PREVIEW" || task.status !== "AWAITING_CONFIRMATION") {
      return { status: 409, error: "Task is not awaiting form submission confirmation." };
    }
    if (userConfirmedSubmit !== true) {
      return { status: 400, error: "userConfirmedSubmit must be true to submit." };
    }
    const submitResult = await this.browserEngine.confirmSubmitForm(userId, true);
    task.status = "COMPLETED";
    task.progressPercent = 100;
    task.pendingSteps = [];
    task.currentStep = "Form submitted after explicit confirmation";
    task.completionTimeMs = Date.now();
    task.result = submitResult;
    return { status: 200, task: this.toPublicView(task) };
  }

  toPublicView(task) {
    return {
      taskId: task.id,
      action: task.action,
      command: task.command,
      status: task.status,
      progressPercent: task.progressPercent,
      currentStep: task.currentStep,
      completedSteps: task.completedSteps,
      pendingSteps: task.pendingSteps,
      failedSteps: task.failedSteps,
      startTimeMs: task.startTimeMs,
      completionTimeMs: task.completionTimeMs,
      elapsedMs: (task.completionTimeMs || Date.now()) - task.startTimeMs,
      sourceUrls: task.sourceUrls,
      result: task.result,
      error: task.error,
    };
  }
}

module.exports = {
  TaskQueueManager,
  TERMINAL_STATES,
};
