import { resolvePublicAddresses } from "../security.mjs";
import test from "node:test";
import assert from "node:assert/strict";
import { containsPrivateResearchData, isPublicIp, safeCompare, scrub } from "../security.mjs";

test("safeCompare requires a non-empty equal-length secret", () => {
  assert.equal(safeCompare("secret", "secret"), true);
  assert.equal(safeCompare("secret", "other!"), false);
  assert.equal(safeCompare("", ""), false);
});

test("scrub redacts credentials, email addresses and common API tokens", () => {
  const result = scrub("password=hunter2 contact me@example.com token sk-123456789012345678901234");
  assert.match(result, /credential redacted/);
  assert.match(result, /email redacted/);
  assert.match(result, /token redacted/);
  assert.doesNotMatch(result, /hunter2|me@example.com|sk-123456789012345678901234/);
});

test("private research screening detects credentials, email and identity numbers", () => {
  assert.equal(containsPrivateResearchData("my password is abc123"), true);
  assert.equal(containsPrivateResearchData("mail me at person@example.com"), true);
  assert.equal(containsPrivateResearchData("CNIC: 12345-1234567-1"), true);
  assert.equal(containsPrivateResearchData("Explain how photosynthesis works"), false);
});

test("public IP policy blocks private, loopback, link-local and reserved networks", () => {
  for (const ip of ["10.0.0.1","127.0.0.1","169.254.1.1","172.20.0.1","192.168.1.2","100.64.0.1","224.0.0.1","::1","fc00::1","fe80::1","::ffff:127.0.0.1","2001:db8::1","2002:0808:0808::1"]) {
    assert.equal(isPublicIp(ip), false, ip);
  }
});

test("public IP policy permits representative global-unicast addresses", () => {
  assert.equal(isPublicIp("1.1.1.1"), true);
  assert.equal(isPublicIp("8.8.8.8"), true);
  assert.equal(isPublicIp("2606:4700:4700::1111"), true);
  assert.equal(isPublicIp("2001:4860:4860::8888"), true);
});

test("public address resolver rejects private literal hosts and accepts public literal hosts", async () => {
  assert.equal(await resolvePublicAddresses("127.0.0.1"), null);
  assert.equal(await resolvePublicAddresses("[::1]"), null);
  const publicAddresses = await resolvePublicAddresses("1.1.1.1");
  assert.equal(publicAddresses?.[0]?.address, "1.1.1.1");
});
