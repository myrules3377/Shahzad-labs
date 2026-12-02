import dns from "node:dns/promises";
import net from "node:net";

export function safeCompare(a, b) {
  const left = Buffer.from(String(a ?? ""));
  const right = Buffer.from(String(b ?? ""));
  return left.length === right.length && left.length > 0 && net.isIP(String(a ?? "")) === 0 &&
    cryptoTimingSafeEqual(left, right);
}

function cryptoTimingSafeEqual(left, right) {
  // Importing crypto here keeps this module's public API small and testable.
  return timingSafeEqual(left, right);
}

import { timingSafeEqual } from "node:crypto";

export function scrub(text = "") {
  return String(text)
    .replace(/(?:password|passcode|pin|api[_ -]?key|access[_ -]?token|client[_ -]?secret|private[_ -]?key)\s*(?:is|=|:)\s*\S+/ig, "[credential redacted]")
    .replace(/[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/ig, "[email redacted]")
    .replace(/\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{25,}|sk-[A-Za-z0-9_-]{20,})\b/g, "[token redacted]")
    .slice(0, 500);
}

export function containsPrivateResearchData(value) {
  const text = String(value ?? "");
  return /(?:password|passcode|pin|api[_ -]?key|access[_ -]?token|client[_ -]?secret|private[_ -]?key)\s*(?:is|=|:)\s*\S+/i.test(text) ||
    /[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/i.test(text) ||
    /\b(?:cnic|national\s+id|passport|account\s+number|card\s+number)\b\s*(?:is|=|:|#)?\s*[A-Z0-9-]{6,}/i.test(text);
}

export function isPublicIp(address) {
  const family = net.isIP(address);
  if (family === 4) {
    const [a,b,c] = address.split(".").map(Number);
    const blocked =
      a === 0 || a === 10 || a === 127 || a >= 224 ||
      (a === 100 && b >= 64 && b <= 127) ||
      (a === 169 && b === 254) ||
      (a === 172 && b >= 16 && b <= 31) ||
      (a === 192 && (b === 0 || b === 168)) ||
      (a === 192 && b === 88 && c === 99) ||
      (a === 198 && (b === 18 || b === 19 || (b === 51 && c === 100))) ||
      (a === 203 && b === 0 && c === 113);
    return !blocked;
  }
  if (family !== 6) return false;

  const normalized = address.toLowerCase().split("%")[0];
  // Reject IPv4-embedded forms instead of risking an incomplete mapped-address parser.
  if (normalized.includes(".")) return false;
  const [leftRaw, rightRaw = ""] = normalized.split("::");
  const left = leftRaw ? leftRaw.split(":").filter(Boolean) : [];
  const right = rightRaw ? rightRaw.split(":").filter(Boolean) : [];
  const missing = 8 - left.length - right.length;
  if (missing < 0 || (normalized.includes("::") && missing < 1)) return false;
  const groups = [...left, ...Array(missing).fill("0"), ...right];
  if (groups.length !== 8 || groups.some(x => !/^[0-9a-f]{1,4}$/.test(x))) return false;
  const first = Number.parseInt(groups[0], 16);
  const second = Number.parseInt(groups[1], 16);
  if (first < 0x2000 || first > 0x3fff) return false; // global-unicast 2000::/3 only
  if (first === 0x2002) return false; // 6to4 embeds IPv4 addresses
  if (first === 0x2001 && (second === 0x0000 || second === 0x0db8 || (second >= 0x0010 && second <= 0x001f))) return false;
  return true;
}

export async function resolvePublicAddresses(hostname) {
  const host = String(hostname ?? "").replace(/^\[|\]$/g, "");
  const family = net.isIP(host);
  const addresses = family
    ? [{ address: host, family }]
    : await dns.lookup(host, { all: true, verbatim: true }).catch(() => []);
  if (!addresses.length || addresses.some(({ address }) => !isPublicIp(address))) return null;
  return addresses;
}
