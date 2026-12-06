"use client";

import { useState, useEffect, useCallback } from "react";
import { A2UiSurfacePayload } from "@/components/a2ui/A2UiRenderer";
import {
    LlmConnectionConfig,
    DEFAULT_LLM_CONFIG,
    loadEffectiveLlmConfig,
    LLM_CONFIG_CHANGED_EVENT
} from "./LlmSettingsModal";

export interface AgUiChatTurn {
    id: string;
    role: "user" | "assistant";
    content: string;
    toolCalls?: string[];
    surfaces?: A2UiSurfacePayload[];
    usedSurfaceIds?: string[];
}

export interface UseAgUiChatOptions {
    endpoint: "/api/ag-ui/chat" | "/api/ag-ui/dm/chat";
    idPrefix?: string;
    errorLabel?: string;
    resetKey?: string | number | null;
}

export function useAgUiChat({
    endpoint,
    idPrefix = "agui",
    errorLabel = "Co-Pilot connection error",
    resetKey
}: UseAgUiChatOptions) {
    const [llmConfig, setLlmConfig] = useState<LlmConnectionConfig>(DEFAULT_LLM_CONFIG);
    const [turns, setTurns] = useState<AgUiChatTurn[]>([]);
    const [isStreaming, setIsStreaming] = useState(false);

    useEffect(() => {
        let active = true;
        loadEffectiveLlmConfig().then((cfg) => {
            if (active) setLlmConfig(cfg);
        });

        const handleConfigSync = (ev: Event) => {
            const detail = (ev as CustomEvent<LlmConnectionConfig>).detail;
            if (detail) {
                setLlmConfig(detail);
            } else {
                loadEffectiveLlmConfig().then((cfg) => {
                    if (active) setLlmConfig(cfg);
                });
            }
        };

        window.addEventListener(LLM_CONFIG_CHANGED_EVENT, handleConfigSync);
        return () => {
            active = false;
            window.removeEventListener(LLM_CONFIG_CHANGED_EVENT, handleConfigSync);
        };
    }, []);

    useEffect(() => {
        if (resetKey === undefined) return;
        setTurns([]);
    }, [resetKey]);

    const clearTurns = useCallback(() => {
        setTurns([]);
    }, []);

    const markSurfaceUsed = useCallback((turnId: string, surfaceId: string) => {
        setTurns((prev) =>
            prev.map((t) =>
                t.id === turnId
                    ? {
                          ...t,
                          usedSurfaceIds: Array.from(new Set([...(t.usedSurfaceIds || []), surfaceId]))
                      }
                    : t
            )
        );
    }, []);

    const dismissSurface = useCallback((turnId: string, surfaceId: string) => {
        setTurns((prev) =>
            prev.map((t) =>
                t.id === turnId
                    ? { ...t, surfaces: (t.surfaces || []).filter((s) => s.surfaceId !== surfaceId) }
                    : t
            )
        );
    }, []);

    const sendMessage = useCallback(
        async (promptText: string, extraPayload: Record<string, any> = {}) => {
            const trimmed = promptText.trim();
            if (!trimmed || isStreaming) return;

            // Auto-clear unused A2UI cards from earlier turns when sending a new message
            const prunedHistory = turns.map((t) => {
                if (t.role !== "assistant" || !t.surfaces || t.surfaces.length === 0) return t;
                const used = new Set(t.usedSurfaceIds || []);
                return { ...t, surfaces: t.surfaces.filter((s) => used.has(s.surfaceId)) };
            });

            const userTurn: AgUiChatTurn = {
                id: `${idPrefix}-user-${Date.now()}`,
                role: "user",
                content: trimmed
            };
            const assistantTurnId = `${idPrefix}-assistant-${Date.now() + 1}`;
            const initialAssistantTurn: AgUiChatTurn = {
                id: assistantTurnId,
                role: "assistant",
                content: "",
                toolCalls: [],
                surfaces: [],
                usedSurfaceIds: []
            };

            const updatedHistory = [...prunedHistory, userTurn];
            setTurns([...updatedHistory, initialAssistantTurn]);
            setIsStreaming(true);

            try {
                const response = await fetch(endpoint, {
                    method: "POST",
                    headers: {
                        "Content-Type": "application/json",
                        ...(llmConfig.apiKey ? { "X-LLM-Api-Key": llmConfig.apiKey } : {})
                    },
                    body: JSON.stringify({
                        ...extraPayload,
                        llmConfig,
                        messages: updatedHistory.map((t) => ({
                            role: t.role,
                            content: t.content
                        }))
                    })
                });

                if (!response.ok || !response.body) {
                    throw new Error(`HTTP ${response.status}`);
                }

                const reader = response.body.getReader();
                const decoder = new TextDecoder();
                let buffer = "";

                const processSseBlock = (block: string) => {
                    const dataLine = block.split("\n").find((l) => l.startsWith("data: "));
                    if (!dataLine) return;
                    try {
                        const evt = JSON.parse(dataLine.slice(6));
                        setTurns((prev) =>
                            prev.map((turn) => {
                                if (turn.id !== assistantTurnId) return turn;
                                if (evt.type === "TOOL_CALL_START" && evt.toolCallName) {
                                    return {
                                        ...turn,
                                        toolCalls: [...(turn.toolCalls || []), evt.toolCallName]
                                    };
                                }
                                if (evt.type === "CUSTOM" && evt.name === "a2ui_surface" && evt.value) {
                                    return {
                                        ...turn,
                                        surfaces: [...(turn.surfaces || []), evt.value as A2UiSurfacePayload]
                                    };
                                }
                                if (evt.type === "TEXT_MESSAGE_CONTENT" && evt.delta) {
                                    return { ...turn, content: turn.content + evt.delta };
                                }
                                if (evt.type === "RUN_ERROR") {
                                    return { ...turn, content: `Error: ${evt.message}` };
                                }
                                return turn;
                            })
                        );
                    } catch {
                        // ignore malformed SSE chunk
                    }
                };

                while (true) {
                    const { done, value } = await reader.read();
                    if (done) {
                        buffer += decoder.decode().replace(/\r\n/g, "\n");
                        if (buffer.trim()) {
                            for (const block of buffer.split("\n\n")) {
                                processSseBlock(block);
                            }
                        }
                        break;
                    }
                    buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, "\n");

                    const blocks = buffer.split("\n\n");
                    buffer = blocks.pop() || "";

                    for (const block of blocks) {
                        processSseBlock(block);
                    }
                }
            } catch (err: any) {
                setTurns((prev) =>
                    prev.map((turn) =>
                        turn.id === assistantTurnId
                            ? { ...turn, content: `${errorLabel}: ${err.message}` }
                            : turn
                    )
                );
            } finally {
                setIsStreaming(false);
            }
        },
        [endpoint, errorLabel, idPrefix, isStreaming, llmConfig, turns]
    );

    return {
        llmConfig,
        setLlmConfig,
        turns,
        isStreaming,
        sendMessage,
        clearTurns,
        markSurfaceUsed,
        dismissSurface
    };
}
