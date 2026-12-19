import http from "node:http";
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";

const env = process.env;
const required = ["HUAWEI_CLIENT_ID", "HUAWEI_CLIENT_SECRET", "HUAWEI_REDIRECT_URI",
  "HUAWEI_SCOPES", "APP_API_KEY", "TOKEN_ENCRYPTION_KEY_BASE64"];
for (const key of required) if (!env[key]) {
  console.error(`Missing environment variable: ${key}`);
  process.exit(1);
}
const encryptionKey = Buffer.from(env.TOKEN_ENCRYPTION_KEY_BASE64, "base64");
if (encryptionKey.length !== 32) throw new Error("TOKEN_ENCRYPTION_KEY_BASE64 must decode to 32 bytes");

const tokenFile = env.TOKEN_FILE || "./private/huawei-token.enc";
const states = new Map();

function encryptJson(value) {
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", encryptionKey, iv);
  const encrypted = Buffer.concat([cipher.update(JSON.stringify(value), "utf8"), cipher.final()]);
  return JSON.stringify({ iv: iv.toString("base64"), tag: cipher.getAuthTag().toString("base64"), data: encrypted.toString("base64") });
}
function decryptJson(blob) {
  const v = JSON.parse(blob);
  const decipher = crypto.createDecipheriv("aes-256-gcm", encryptionKey, Buffer.from(v.iv, "base64"));
  decipher.setAuthTag(Buffer.from(v.tag, "base64"));
  return JSON.parse(Buffer.concat([decipher.update(Buffer.from(v.data, "base64")), decipher.final()]).toString("utf8"));
}
function saveToken(token) {
  fs.mkdirSync(path.dirname(tokenFile), { recursive: true, mode: 0o700 });
  fs.writeFileSync(tokenFile, encryptJson(token), { mode: 0o600 });
}
function loadToken() {
  if (!fs.existsSync(tokenFile)) return null;
  return decryptJson(fs.readFileSync(tokenFile, "utf8"));
}
function send(res, status, body) {
  res.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" });
  res.end(JSON.stringify(body));
}
function authorized(req) {
  const supplied = req.headers["x-apl-api-key"] || "";
  const a = Buffer.from(String(supplied));
  const b = Buffer.from(env.APP_API_KEY);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}
async function refreshIfNeeded(token) {
  if (token.expires_at && Date.now() < token.expires_at - 60000) return token;
  if (!token.refresh_token) throw new Error("Huawei refresh token unavailable; reconnect account");
  const body = new URLSearchParams({
    grant_type: "refresh_token",
    refresh_token: token.refresh_token,
    client_id: env.HUAWEI_CLIENT_ID,
    client_secret: env.HUAWEI_CLIENT_SECRET
  });
  const response = await fetch("https://oauth-login.cloud.huawei.com/oauth2/v3/token", {
    method: "POST", headers: { "content-type": "application/x-www-form-urlencoded" }, body
  });
  const data = await response.json();
  if (!response.ok) throw new Error(`Huawei token refresh failed: ${response.status}`);
  const next = { ...token, ...data, expires_at: Date.now() + Number(data.expires_in || 3600) * 1000 };
  saveToken(next);
  return next;
}
const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, env.PUBLIC_BASE_URL || "http://localhost");
  try {
    if (req.method === "GET" && url.pathname === "/healthz") return send(res, 200, { ok: true, service: "apl-huawei-bridge" });

    if (req.method === "GET" && url.pathname === "/oauth/start") {
      const state = crypto.randomBytes(24).toString("hex");
      states.set(state, Date.now());
      const auth = new URL("https://oauth-login.cloud.huawei.com/oauth2/v3/authorize");
      auth.search = new URLSearchParams({
        response_type: "code",
        client_id: env.HUAWEI_CLIENT_ID,
        redirect_uri: env.HUAWEI_REDIRECT_URI,
        scope: env.HUAWEI_SCOPES,
        access_type: "offline",
        display: "touch",
        state
      }).toString();
      res.writeHead(302, { location: auth.toString(), "cache-control": "no-store" });
      return res.end();
    }

    if (req.method === "GET" && url.pathname === "/oauth/callback") {
      const code = url.searchParams.get("code");
      const state = url.searchParams.get("state");
      const issued = state && states.get(state);
      if (!code || !issued || Date.now() - issued > 10 * 60 * 1000) return send(res, 400, { error: "Invalid or expired OAuth state/code" });
      states.delete(state);
      const body = new URLSearchParams({
        grant_type: "authorization_code",
        code,
        client_id: env.HUAWEI_CLIENT_ID,
        client_secret: env.HUAWEI_CLIENT_SECRET,
        redirect_uri: env.HUAWEI_REDIRECT_URI
      });
      const response = await fetch("https://oauth-login.cloud.huawei.com/oauth2/v3/token", {
        method: "POST", headers: { "content-type": "application/x-www-form-urlencoded" }, body
      });
      const data = await response.json();
      if (!response.ok) return send(res, 502, { error: "Huawei token exchange failed", status: response.status, details: data });
      saveToken({ ...data, expires_at: Date.now() + Number(data.expires_in || 3600) * 1000 });
      res.writeHead(200, { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" });
      return res.end("<h2>Huawei Health autorizado</h2><p>Ya puedes volver a Athlete Performance Lab.</p>");
    }

    if (!authorized(req)) return send(res, 401, { error: "Unauthorized" });

    if (req.method === "GET" && url.pathname === "/api/huawei/status") {
      const token = loadToken();
      return send(res, 200, { connected: !!token, provider: "Huawei Health Kit REST" });
    }

    if (req.method === "POST" && url.pathname === "/api/huawei/disconnect") {
      if (fs.existsSync(tokenFile)) fs.unlinkSync(tokenFile);
      return send(res, 200, { disconnected: true });
    }

    // Read Huawei exercise records. Huawei documents a maximum query interval of 31 days.
    if (req.method === "GET" && url.pathname === "/api/huawei/activities") {
      let token = loadToken();
      if (!token) return send(res, 409, { error: "Huawei account is not connected" });
      const startTime = url.searchParams.get("startTime");
      const endTime = url.searchParams.get("endTime");
      if (!/^\\d{13}$/.test(startTime || "") || !/^\\d{13}$/.test(endTime || "") ||
          Number(startTime) >= Number(endTime) ||
          Number(endTime) - Number(startTime) > 31 * 24 * 60 * 60 * 1000) {
        return send(res, 400, { error: "startTime/endTime must be 13-digit milliseconds, ordered, max 31 days apart" });
      }
      token = await refreshIfNeeded(token);
      const apiUrl = new URL("https://health-api.cloud.huawei.com/healthkit/v2/activityRecords");
      apiUrl.searchParams.set("startTime", startTime);
      apiUrl.searchParams.set("endTime", endTime);
      for (const type of url.searchParams.getAll("activityType")) apiUrl.searchParams.append("activityType", type);
      const details = url.searchParams.getAll("detailDataType");
      const selectedDetails = details.length ? details : [
        "com.huawei.instantaneous.exercise_heart_rate",
        "com.huawei.instantaneous.speed",
        "com.huawei.instantaneous.steps.rate"
      ];
      for (const detail of selectedDetails) apiUrl.searchParams.append("detailDataType", detail);
      const upstream = await fetch(apiUrl, {
        headers: {
          authorization: `Bearer ${token.access_token}`,
          "content-type": "application/json",
          "x-client-id": env.HUAWEI_CLIENT_ID,
          "x-version": "0.1.0"
        }
      });
      const data = await upstream.json();
      return send(res, upstream.status, {
        huaweiHealthAppPrivacy: upstream.headers.get("x-health-app-privacy"),
        payload: data
      });
    }

    // Controlled REST proxy. resourcePath is passed only after strict path validation.
    if (req.method === "GET" && url.pathname === "/api/huawei/resources") {
      let token = loadToken();
      if (!token) return send(res, 409, { error: "Huawei account is not connected" });
      token = await refreshIfNeeded(token);
      const resourcePath = url.searchParams.get("resourcePath") || "dataCollectors";
      if (!/^[A-Za-z0-9_./-]{1,180}$/.test(resourcePath) || resourcePath.includes("..")) {
        return send(res, 400, { error: "Invalid resourcePath" });
      }
      const apiUrl = new URL(`https://health-api.cloud.huawei.com/healthkit/v2/${resourcePath}`);
      for (const [key, value] of url.searchParams.entries()) if (key !== "resourcePath") apiUrl.searchParams.set(key, value);
      const upstream = await fetch(apiUrl, {
        headers: {
          authorization: `Bearer ${token.access_token}`,
          "content-type": "application/json",
          "x-client-id": env.HUAWEI_CLIENT_ID,
          "x-version": "0.1.0"
        }
      });
      const data = await upstream.json();
      return send(res, upstream.status, data);
    }

    return send(res, 404, { error: "Not found" });
  } catch (error) {
    return send(res, 500, { error: error.message || "Internal error" });
  }
});
server.listen(Number(env.PORT || 8787), "127.0.0.1", () => {
  console.log(`Huawei bridge listening on 127.0.0.1:${env.PORT || 8787}`);
});
