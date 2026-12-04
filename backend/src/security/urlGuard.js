"use strict";

const net = require("node:net");
const dns = require("node:dns").promises;

const ALLOWED_PROTOCOLS = new Set(["http:", "https:"]);
const BLOCKED_HOSTNAMES = new Set([
  "localhost",
  "localhost.localdomain",
  "metadata.google.internal",
  "metadata",
  "0.0.0.0",
]);

const SENSITIVE_KEY_PATTERN = /(password|passwd|pass|token|secret|cookie|auth|otp|pin|cvv|card|ssn|aadhaar|pan_number)/i;

function isPrivateOrReservedIpv4(ip) {
  const parts = ip.split(".").map((n) => Number.parseInt(n, 10));
  if (parts.length !== 4 || parts.some((n) => Number.isNaN(n) || n < 0 || n > 255)) {
    return true;
  }
  const [a, b] = parts;
  if (a === 0 || a === 10 || a === 127) return true;
  if (a === 169 && b === 254) return true; // link-local & cloud metadata
  if (a === 172 && b >= 16 && b <= 31) return true;
  if (a === 192 && b === 168) return true;
  if (a === 100 && b >= 64 && b <= 127) return true; // CGNAT
  if (a >= 224) return true; // multicast / reserved
  return false;
}

function isPrivateOrReservedIpv6(ip) {
  const lower = ip.toLowerCase();
  if (lower === "::1" || lower === "::") return true;
  if (lower.startsWith("fe80:") || lower.startsWith("fc") || lower.startsWith("fd")) return true;
  if (lower.startsWith("::ffff:")) {
    const mapped = lower.slice("::ffff:".length);
    if (net.isIPv4(mapped)) {
      return isPrivateOrReservedIpv4(mapped);
    }
  }
  return false;
}

function isBlockedIp(ip) {
  const ipVersion = net.isIP(ip);
  if (ipVersion === 4) return isPrivateOrReservedIpv4(ip);
  if (ipVersion === 6) return isPrivateOrReservedIpv6(ip);
  return true;
}

/**
 * Validates that an external navigation URL is strictly http(s) and does not point to
 * loopback, RFC1918 private subnets, or cloud metadata services.
 */
async function validateNavigationUrl(rawUrl, options = {}) {
  const { resolveDns = true, lookupFn = dns.lookup } = options;

  if (typeof rawUrl !== "string" || !rawUrl.trim()) {
    throw new Error("URL cannot be empty.");
  }

  let parsed;
  try {
    parsed = new URL(rawUrl.trim());
  } catch {
    throw new Error("Invalid URL format.");
  }

  if (!ALLOWED_PROTOCOLS.has(parsed.protocol)) {
    throw new Error(`Blocked unsafe protocol: ${parsed.protocol}`);
  }

  if (parsed.username || parsed.password) {
    throw new Error("URLs containing embedded credentials are not allowed.");
  }

  const hostname = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, "");
  if (!hostname || BLOCKED_HOSTNAMES.has(hostname) || hostname.endsWith(".local") || hostname.endsWith(".internal")) {
    throw new Error(`Blocked internal or restricted host: ${hostname}`);
  }

  if (net.isIP(hostname) !== 0) {
    if (isBlockedIp(hostname)) {
      throw new Error(`Blocked private or loopback IP address: ${hostname}`);
    }
    return parsed.toString();
  }

  if (resolveDns) {
    try {
      const addresses = await lookupFn(hostname, { all: true });
      for (const entry of addresses) {
        if (isBlockedIp(entry.address)) {
          throw new Error(`Resolved IP is private or blocked: ${entry.address}`);
        }
      }
    } catch (err) {
      if (err && String(err.message).startsWith("Resolved IP is private")) {
        throw err;
      }
      // Allow Playwright's network stack to report normal DNS failures cleanly if not resolvable here
    }
  }

  return parsed.toString();
}

/**
 * Strips potentially sensitive keys from form previews/history payloads before logging or storage.
 */
function sanitizeFieldsMap(fields = {}) {
  if (!fields || typeof fields !== "object") return {};
  const cleaned = {};
  for (const [key, val] of Object.entries(fields)) {
    const k = String(key).slice(0, 120);
    if (SENSITIVE_KEY_PATTERN.test(k)) {
      cleaned[k] = "[REDACTED_NEVER_STORED]";
    } else {
      cleaned[k] = String(val ?? "").slice(0, 500);
    }
  }
  return cleaned;
}

module.exports = {
  validateNavigationUrl,
  isBlockedIp,
  sanitizeFieldsMap,
  SENSITIVE_KEY_PATTERN,
};
