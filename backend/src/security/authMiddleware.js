"use strict";

const { createRemoteJWKSet, jwtVerify } = require("jose");

const FIREBASE_JWKS_URL = new URL(
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"
);

let cachedJwks = null;
function getFirebaseJwks() {
  if (!cachedJwks) {
    cachedJwks = createRemoteJWKSet(FIREBASE_JWKS_URL);
  }
  return cachedJwks;
}

/**
 * Default Firebase ID token verifier using Google SecureToken public JWKS.
 */
async function verifyFirebaseIdToken(token, projectId) {
  if (!projectId) {
    throw new Error("Server misconfiguration: FIREBASE_PROJECT_ID is required.");
  }
  const { payload } = await jwtVerify(token, getFirebaseJwks(), {
    issuer: `https://securetoken.google.com/${projectId}`,
    audience: projectId,
  });

  if (!payload.sub || typeof payload.sub !== "string") {
    throw new Error("Invalid Firebase token: missing uid (sub).");
  }
  return {
    uid: payload.sub,
    email: typeof payload.email === "string" ? payload.email : null,
  };
}

/**
 * Express middleware enforcing Firebase Authentication Bearer token & attaching `req.user`.
 */
function createAuthMiddleware(options = {}) {
  const projectId = options.projectId || process.env.FIREBASE_PROJECT_ID || "gen-lang-client-0909237594";
  const tokenVerifier = options.tokenVerifier || ((token) => verifyFirebaseIdToken(token, projectId));
  const allowInsecureDevUid =
    options.allowInsecureDevUid ?? (process.env.ALLOW_INSECURE_DEV_UID === "true");

  return async function authMiddleware(req, res, next) {
    try {
      const authHeader = req.headers.authorization || "";
      if (authHeader.startsWith("Bearer ")) {
        const token = authHeader.slice("Bearer ".length).trim();
        if (!token) {
          return res.status(401).json({ error: "Missing Firebase ID token." });
        }
        const user = await tokenVerifier(token);
        req.user = user;
        return next();
      }

      if (allowInsecureDevUid && typeof req.headers["x-dev-uid"] === "string" && req.headers["x-dev-uid"].trim()) {
        req.user = { uid: req.headers["x-dev-uid"].trim(), email: null };
        return next();
      }

      return res.status(401).json({
        error: "Unauthorized: Sign in with Google on Sophia AI and provide Authorization: Bearer <idToken>.",
      });
    } catch (err) {
      return res.status(401).json({
        error: `Authentication failed: ${err.message || "Invalid token"}`,
      });
    }
  };
}

module.exports = {
  createAuthMiddleware,
  verifyFirebaseIdToken,
};
