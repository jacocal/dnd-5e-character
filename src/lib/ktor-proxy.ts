import { NextRequest, NextResponse } from "next/server";
import { spawn } from "child_process";
import path from "path";
import fs from "fs";

const KTOR_PORT = process.env.KTOR_PORT || "8081";
const KTOR_BASE_URL = process.env.KTOR_URL || `http://127.0.0.1:${KTOR_PORT}`;

declare global {
    var __dndKtorProxyShutdownHooked: boolean | undefined;
    var __dndKtorActiveStreams: Set<AbortController> | undefined;
    var __dndKtorSpawnedPid: number | null | undefined;
    var __dndKtorStartingPromise: Promise<void> | null | undefined;
}

// Store shared proxy state on globalThis so separate Next.js route bundles
// (/api/engine/*, /api/ag-ui/*) all share the SAME stream registry and Ktor PID!
const activeStreamControllers: Set<AbortController> =
    globalThis.__dndKtorActiveStreams ?? (globalThis.__dndKtorActiveStreams = new Set<AbortController>());

function getSpawnedKtorPid(): number | null {
    return globalThis.__dndKtorSpawnedPid ?? null;
}

function setSpawnedKtorPid(pid: number | null) {
    globalThis.__dndKtorSpawnedPid = pid;
}

function registerShutdownCleanup() {
    if (globalThis.__dndKtorProxyShutdownHooked) return;
    globalThis.__dndKtorProxyShutdownHooked = true;

    const handleShutdown = () => {
        // 1. Immediately abort all open SSE / streaming proxy requests across ALL route bundles
        for (const controller of activeStreamControllers) {
            try {
                controller.abort();
            } catch {
                // ignore
            }
        }
        activeStreamControllers.clear();

        // 2. If Next.js auto-spawned Ktor itself, terminate that process group cleanly too
        const pid = getSpawnedKtorPid();
        if (pid != null) {
            setSpawnedKtorPid(null);
            try {
                process.kill(-pid, "SIGTERM");
            } catch {
                try {
                    process.kill(pid, "SIGTERM");
                } catch {
                    // already exited
                }
            }
        }

        // 3. Guarantee clean exit even if a browser keeps a half-open HTTP keep-alive socket
        setTimeout(() => {
            process.exit(0);
        }, 250).unref();
    };

    process.once("SIGINT", handleShutdown);
    process.once("SIGTERM", handleShutdown);
}

registerShutdownCleanup();

async function isKtorHealthy(): Promise<boolean> {
    try {
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 600);
        const resp = await fetch(`${KTOR_BASE_URL}/api/engine/health`, {
            signal: controller.signal,
            cache: "no-store",
        });
        clearTimeout(timeout);
        return resp.ok;
    } catch {
        return false;
    }
}

/**
 * Ensures the Kotlin/Ktor backend server (:server) is running on port 8081.
 * If the user started only `npm run dev` without `make server`, this automatically
 * spawns the compiled Ktor server distribution in the background (~50ms startup).
 */
export async function ensureKtorServerRunning(): Promise<void> {
    if (await isKtorHealthy()) return;

    if (globalThis.__dndKtorStartingPromise) {
        await globalThis.__dndKtorStartingPromise;
        return;
    }

    globalThis.__dndKtorStartingPromise = (async () => {
        try {
            const binaryPath = path.join(process.cwd(), "server", "build", "install", "server", "bin", "server");
            if (fs.existsSync(binaryPath)) {
                console.log("[ktor-proxy] Auto-starting Ktor backend server on port", KTOR_PORT);
                const child = spawn(binaryPath, [], {
                    cwd: process.cwd(),
                    detached: true,
                    stdio: "ignore",
                    env: {
                        ...process.env,
                        JAVA_HOME: process.env.JAVA_HOME || "/opt/homebrew/opt/openjdk@21",
                        KTOR_PORT,
                        DATABASE_URL:
                            process.env.DATABASE_URL ||
                            "postgres://postgres:postgres@localhost:5432/dnd_character_db",
                    },
                });
                setSpawnedKtorPid(child.pid ?? null);
                child.unref();
            } else {
                console.warn("[ktor-proxy] Compiled Ktor binary not found at", binaryPath);
            }

            // Poll up to 4 seconds for Ktor to accept connections
            for (let i = 0; i < 25; i++) {
                await new Promise((r) => setTimeout(r, 150));
                if (await isKtorHealthy()) {
                    return;
                }
            }
        } finally {
            globalThis.__dndKtorStartingPromise = null;
        }
    })();

    await globalThis.__dndKtorStartingPromise;
}

export async function proxyToKtor(req: NextRequest, targetPath: string): Promise<Response> {
    await ensureKtorServerRunning();

    const search = req.nextUrl.search || "";
    const url = `${KTOR_BASE_URL}${targetPath}${search}`;

    const headers = new Headers();
    req.headers.forEach((value, key) => {
        const lower = key.toLowerCase();
        if (lower !== "host" && lower !== "connection" && lower !== "content-length") {
            headers.set(key, value);
        }
    });

    const method = req.method.toUpperCase();
    const hasBody = method !== "GET" && method !== "HEAD";
    const bodyText = hasBody ? await req.text() : undefined;

    const controller = new AbortController();
    const onClientAbort = () => controller.abort();
    if (req.signal.aborted) {
        controller.abort();
    } else {
        req.signal.addEventListener("abort", onClientAbort, { once: true });
    }
    activeStreamControllers.add(controller);

    const cleanupController = () => {
        req.signal.removeEventListener("abort", onClientAbort);
        activeStreamControllers.delete(controller);
    };

    try {
        const upstream = await fetch(url, {
            method,
            headers,
            body: bodyText,
            cache: "no-store",
            signal: controller.signal,
        });

        const respHeaders = new Headers();
        upstream.headers.forEach((value, key) => {
            const lower = key.toLowerCase();
            if (lower !== "transfer-encoding" && lower !== "content-encoding") {
                respHeaders.set(key, value);
            }
        });

        const isEventStream = (upstream.headers.get("content-type") || "").includes("text/event-stream");
        if (!isEventStream || !upstream.body) {
            cleanupController();
            return new Response(upstream.body, {
                status: upstream.status,
                headers: respHeaders,
            });
        }

        // Wrap SSE stream so client disconnect OR process SIGINT/SIGTERM closes the response cleanly immediately
        const reader = upstream.body.getReader();
        const stream = new ReadableStream<Uint8Array>({
            async start(streamCtrl) {
                const onAbort = () => {
                    try {
                        reader.cancel().catch(() => {});
                    } catch {
                        // ignore
                    }
                    try {
                        streamCtrl.close();
                    } catch {
                        // already closed
                    }
                    cleanupController();
                };
                controller.signal.addEventListener("abort", onAbort, { once: true });

                try {
                    while (!controller.signal.aborted) {
                        const { done, value } = await reader.read();
                        if (done) break;
                        if (value) streamCtrl.enqueue(value);
                    }
                } catch {
                    // aborted or upstream closed
                } finally {
                    controller.signal.removeEventListener("abort", onAbort);
                    cleanupController();
                    try {
                        streamCtrl.close();
                    } catch {
                        // already closed
                    }
                }
            },
            cancel() {
                controller.abort();
                reader.cancel().catch(() => {});
                cleanupController();
            },
        });

        return new Response(stream, {
            status: upstream.status,
            headers: respHeaders,
        });
    } catch (err: any) {
        cleanupController();
        if (controller.signal.aborted) {
            return new Response(null, { status: 499 });
        }
        console.error(`[ktor-proxy] Upstream request to ${url} failed:`, err);
        return NextResponse.json(
            {
                error: `Ktor Engine unreachable at ${url}: ${err.message || "Connection failed"}`,
            },
            { status: 502 }
        );
    }
}
