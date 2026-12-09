import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
const read = (path) => readFile(new URL("../" + path, import.meta.url), "utf8");
const [worker, api, auth, settings, vault, crypto] = await Promise.all([
  read("worker.js"), read("app/src/main/java/com/shahzad/intelligentai/HubApi.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/AccountSecurity.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/PersonalSettingsScreen.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/SecureVault.kt"),
  read("app/src/main/java/com/shahzad/intelligentai/MessageCrypto.kt")
]);
assert.match(worker, /if\(path===\"\/v1\/account\/profile\" && method===\"PATCH\"\)/);
assert.match(worker, /if\(path===\"\/v1\/account\/password\" && method===\"POST\"\)/);
assert.match(worker, /if\(path===\"\/v1\/admin\/credentials\/code\" && method===\"POST\"\)/);
assert.match(worker, /password_version:/);
assert.match(worker, /sessionsInvalidated:true/);
assert.match(worker, /private_key_backup=\?/);
assert.match(api, /suspend fun updateAccountProfile/);
assert.match(api, /suspend fun changeAccountPassword/);
assert.match(api, /suspend fun rotateAdminAccessCode/);
assert.match(auth, /fun updateProfile/);
assert.match(auth, /fun verifyPassword/);
assert.match(auth, /fun updatePasswordHash/);
assert.match(settings, /User ID • Fixed/);
assert.match(settings, /PasswordVisualTransformation/);
assert.match(settings, /MessageCrypto\.createPasswordEncryptedBackup/);
assert.match(settings, /HubApi\.changeAccountPassword/);
assert.match(vault, /fun putEncryptedBatchSync/);
assert.match(crypto, /createPasswordEncryptedBackup/);
assert.doesNotMatch(settings, /vault\.get\([^\n]*password/i);
console.log("Account profile, password rotation, encrypted chat-key backup, Admin Code rotation and fixed-ID source contracts passed.");
