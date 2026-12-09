import fs from "node:fs";

const worker = fs.readFileSync(new URL("../worker.js", import.meta.url), "utf8");
const routeStart = worker.indexOf('if(path==="/v1/admin/drive/status" && method==="GET")');
if (routeStart < 0) throw new Error("Google Drive status route is missing.");
const routeEnd = worker.indexOf('\n  if(path===', routeStart + 10);
const route = worker.slice(routeStart, routeEnd < 0 ? worker.length : routeEnd);

for (const required of [
  'let connected=false, error=""',
  'catch(e) { error=String(e && e.message',
  'callbackUri=c.redirect',
  'return json({connected,tokenStored:stored,oauthConfigured,callbackUri,error,connectedAt:',
]) {
  if (!route.includes(required)) throw new Error("Google Drive diagnostics regression: missing " + required);
}

if (!worker.includes('redirectUrl.origin!=="https://shahzad-labs-phase2-preview.myrules3377.workers.dev"')) {
  throw new Error("Google Drive OAuth callback must remain isolated to the Preview Worker.");
}
if (!worker.includes('redirectUrl.pathname!=="/v1/drive/oauth/callback"')) {
  throw new Error("Google Drive OAuth callback path validation is missing.");
}
console.log("Google Drive diagnostics and Preview OAuth isolation checks passed.");
