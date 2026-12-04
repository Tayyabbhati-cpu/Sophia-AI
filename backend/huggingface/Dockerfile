FROM mcr.microsoft.com/playwright:v1.51.0-noble

WORKDIR /app

# Ensure Playwright browsers remain accessible to HF Spaces non-root UID 1000
ENV PLAYWRIGHT_BROWSERS_PATH=/ms-playwright

COPY package*.json ./
RUN npm install --omit=dev && npm cache clean --force

COPY src ./src

# Ubuntu 24.04 (noble) may already define UID 1000 (`ubuntu`); reuse or create safely
RUN (id -u 1000 >/dev/null 2>&1 || useradd -m -u 1000 user) && \
    chown -R 1000:1000 /app && \
    if [ -d /ms-playwright ]; then chmod -R a+rX /ms-playwright; fi

USER 1000

ENV NODE_ENV=production
ENV PORT=7860
ENV BROWSER_HEADLESS=true
ENV MAX_CONCURRENT_SESSIONS=3
ENV TASK_TIMEOUT_MS=55000
ENV ALLOW_INSECURE_DEV_UID=false

EXPOSE 7860

HEALTHCHECK --interval=30s --timeout=10s --start-period=25s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:' + (process.env.PORT || 7860) + '/health').then(r => process.exit(r.ok ? 0 : 1)).catch(() => process.exit(1))"

CMD ["npm", "start"]
