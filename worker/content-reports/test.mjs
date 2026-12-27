import assert from "node:assert/strict";
import test from "node:test";
import worker from "./index.mjs";

const sample = {
    id: "920dfd5d-d06f-4d11-8863-a226035882a6", source: "draft",
    reason: "harmful", version: "0.10.0", build: 16,
};

function fixture() {
    const stored = new Map();
    const env = {
        REPORT_LIMIT: { limit: async () => ({ success: true }) },
        REPORTS: {
            get: async (key) => stored.get(key)?.body ?? null,
            put: async (key, body, options) => stored.set(key, { body, options }),
        },
    };
    const submit = (body) => worker.fetch(new Request("https://sesle.example/reports", {
        method: "POST", headers: { "Content-Type": "application/json", "CF-Connecting-IP": "192.0.2.1" },
        body: JSON.stringify(body),
    }), env);
    return { stored, submit };
}

test("metadata-only reports exclude excerpts and client IP, and retries reuse the same record", async () => {
    const { stored, submit } = fixture();
    assert.equal((await submit(sample)).status, 201);
    assert.equal((await submit({ ...sample, excerpt: "A second attempt" })).status, 201);
    assert.equal(stored.size, 1);
    const { body, options } = [...stored.values()][0];
    assert.equal(JSON.parse(body).excerpt, undefined);
    assert.equal(JSON.parse(body).ip, undefined);
    assert.equal(options.expirationTtl, 30 * 24 * 60 * 60);
});

test("optional excerpts are accepted; unrelated or oversized fields are rejected", async () => {
    const { stored, submit } = fixture();
    assert.equal((await submit({ ...sample, credentials: "fixture only" })).status, 400);
    assert.equal((await submit({ ...sample, excerpt: "x".repeat(1501) })).status, 400);
    assert.equal(stored.size, 0);
    assert.equal((await submit({ ...sample, excerpt: "User-selected excerpt" })).status, 201);
    assert.equal(JSON.parse([...stored.values()][0].body).excerpt, "User-selected excerpt");
});
