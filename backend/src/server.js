"use strict";

const express = require("express");
const { createAuthMiddleware } = require("./security/authMiddleware");
const { PlaywrightBrowserEngine } = require("./browser/playwrightEngine");
const { TaskQueueManager } = require("./tasks/taskQueueManager");

function createSophiaBackendApp(options = {}) {
  const app = express();
  app.use(express.json({ limit: "1mb" }));

  const browserEngine = options.browserEngine || new PlaywrightBrowserEngine(options);
  const taskManager = options.taskManager || new TaskQueueManager(browserEngine, options);
  const authMiddleware = createAuthMiddleware(options);

  app.get("/health", (_req, res) => {
    res.json({
      status: "ok",
      service: "sophia-cloud-browser",
      playwrightAvailable: browserEngine.isPlaywrightAvailable(),
      activeSessions: browserEngine.sessions.size,
      activeTasks: [...taskManager.tasks.values()].filter(
        (t) => t.status === "RUNNING" || t.status === "QUEUED" || t.status === "PAUSED"
      ).length,
      timestamp: Date.now(),
    });
  });

  app.post("/api/v1/tasks/execute", authMiddleware, async (req, res) => {
    try {
      const body = req.body || {};
      const task = taskManager.enqueueExecution(req.user.uid, body);
      const waitForCompletion = body.wait !== false;
      if (waitForCompletion) {
        const finalView = await task.execPromise;
        return res.status(200).json(finalView);
      }
      return res.status(202).json(taskManager.toPublicView(task));
    } catch (err) {
      return res.status(400).json({ error: err.message || "Failed to execute browser task." });
    }
  });

  app.get("/api/v1/tasks/:id", authMiddleware, (req, res) => {
    const lookup = taskManager.getTaskForUser(req.user.uid, req.params.id);
    if (!lookup.found) return res.status(404).json({ error: "Task not found." });
    if (lookup.forbidden) return res.status(403).json({ error: "Forbidden." });
    return res.json(taskManager.toPublicView(lookup.task));
  });

  app.post("/api/v1/tasks/:id/pause", authMiddleware, (req, res) => {
    const out = taskManager.pauseTask(req.user.uid, req.params.id);
    if (out.error) return res.status(out.status).json({ error: out.error });
    return res.json(out.task);
  });

  app.post("/api/v1/tasks/:id/resume", authMiddleware, (req, res) => {
    const out = taskManager.resumeTask(req.user.uid, req.params.id);
    if (out.error) return res.status(out.status).json({ error: out.error });
    return res.json(out.task);
  });

  app.post("/api/v1/tasks/:id/cancel", authMiddleware, (req, res) => {
    const out = taskManager.cancelTask(req.user.uid, req.params.id);
    if (out.error) return res.status(out.status).json({ error: out.error });
    return res.json(out.task);
  });

  app.post("/api/v1/tasks/:id/confirm-submit", authMiddleware, async (req, res) => {
    try {
      const confirmed = Boolean(req.body && req.body.userConfirmedSubmit === true);
      const out = await taskManager.confirmSubmitTask(req.user.uid, req.params.id, confirmed);
      if (out.error) return res.status(out.status).json({ error: out.error });
      return res.json(out.task);
    } catch (err) {
      return res.status(500).json({ error: err.message || "Form submission failed." });
    }
  });

  app.post("/api/v1/sessions/close", authMiddleware, async (req, res) => {
    const closed = await browserEngine.closeSession(req.user.uid);
    return res.json({ closed });
  });

  return { app, browserEngine, taskManager };
}

if (require.main === module) {
  const port = Number.parseInt(process.env.PORT || "8080", 10);
  const { app, browserEngine } = createSophiaBackendApp();
  const server = app.listen(port, () => {
    console.log(`Sophia Cloud Browser Backend listening on port ${port}`);
  });

  const gracefulExit = async () => {
    await browserEngine.shutdown();
    server.close(() => process.exit(0));
  };
  process.on("SIGTERM", gracefulExit);
  process.on("SIGINT", gracefulExit);
}

module.exports = { createSophiaBackendApp };
