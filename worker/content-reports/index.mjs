import privacyPage from "./privacy.mjs";

const sources = new Set(["history", "draft"]);
const reasons = new Set(["harmful", "sexual", "misleading", "other"]);
const fields = new Set(["id", "source", "reason", "version", "build", "excerpt"]);
const maxBytes = 12 * 1024;
const maxExcerpt = 1500;
const retention = 30 * 24 * 60 * 60;

function response(status) {
    return new Response(null, { status, headers: { "Cache-Control": "no-store" } });
}

async function readBody(request) {
    const reader = request.body?.getReader();
    if (!reader) return null;
    const decoder = new TextDecoder("utf-8", { fatal: true, ignoreBOM: false });
    let size = 0;
    let body = "";
    try {
        for (;;) {
            const { done, value } = await reader.read();
            if (done) return JSON.parse(body + decoder.decode());
            size += value.length;
            if (size > maxBytes) {
                await reader.cancel();
                return null;
            }
            body += decoder.decode(value, { stream: true });
        }
    } catch {
        return null;
    } finally {
        reader.releaseLock();
    }
}

function valid(data) {
    return data !== null && typeof data === "object" && !Array.isArray(data) &&
        Object.keys(data).every((key) => fields.has(key)) &&
        typeof data.id === "string" && /^[\da-f]{8}-[\da-f]{4}-4[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/i.test(data.id) &&
        sources.has(data.source) && reasons.has(data.reason) &&
        typeof data.version === "string" && /^\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(data.version) &&
        Number.isSafeInteger(data.build) && data.build > 0 &&
        (data.excerpt === undefined || (typeof data.excerpt === "string" &&
            data.excerpt.length <= maxExcerpt && data.excerpt.trim().length > 0));
}

export default {
    async fetch(request, env) {
        const path = new URL(request.url).pathname;
        if (path === "/privacy" && (request.method === "GET" || request.method === "HEAD")) {
            return new Response(request.method === "HEAD" ? null : privacyPage, { headers: {
                "Content-Type": "text/html; charset=utf-8",
                "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'",
                "X-Content-Type-Options": "nosniff",
                "Cache-Control": "public, max-age=300",
            } });
        }
        if (path === "/health" && request.method === "GET") {
            return response(env.REPORTS && env.REPORT_LIMIT ? 204 : 503);
        }
        if (path !== "/reports") return response(404);
        if (request.method !== "POST") return response(405);
        if (!/^application\/json(?:;|$)/i.test(request.headers.get("Content-Type") || "")) return response(415);
        if (Number(request.headers.get("Content-Length")) > maxBytes) return response(413);
        const visitor = request.headers.get("CF-Connecting-IP");
        if (!env.REPORTS || !env.REPORT_LIMIT || !visitor) return response(503);
        try {
            if (!(await env.REPORT_LIMIT.limit({ key: visitor })).success) return response(429);
            const report = await readBody(request);
            if (!valid(report)) return response(400);
            const key = `report:${report.id.toLowerCase()}`;
            if (await env.REPORTS.get(key) === null) {
                await env.REPORTS.put(key, JSON.stringify({ ...report, receivedAt: new Date().toISOString() }), {
                    expirationTtl: retention,
                });
            }
            return response(201);
        } catch {
            return response(503);
        }
    },
};
