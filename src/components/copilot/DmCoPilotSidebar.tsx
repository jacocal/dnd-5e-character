"use client";

import React, { useState, useEffect, useRef } from "react";
import { Sheet, SheetContent, SheetHeader, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import {
    Bot,
    Send,
    Hammer,
    Store,
    FlaskConical,
    Skull,
    Loader2,
    Wrench,
    Sparkles,
    X,
    Trash2,
    Users,
    ScrollText,
    Swords
} from "lucide-react";
import { A2UiRenderer, A2UiSurfacePayload } from "@/components/a2ui/A2UiRenderer";
import { CoPilotMarkdown } from "./CoPilotMarkdown";
import {
    LlmSettingsModal,
    LlmConnectionConfig,
    DEFAULT_LLM_CONFIG,
    loadSavedLlmConfig
} from "./LlmSettingsModal";

interface DmChatTurn {
    id: string;
    role: "user" | "assistant";
    content: string;
    toolCalls?: string[];
    surfaces?: A2UiSurfacePayload[];
    usedSurfaceIds?: string[];
}

interface DmCoPilotSidebarProps {
    players: Array<{ id: number; name: string; level?: number; classSummary?: string }>;
    onCommitBulkItems: (
        items: any[],
        assignToCharacterIds: number[],
        isIdentified?: boolean
    ) => Promise<{ createdCount: number; assignedCount: number }>;
    onDispatchDmQuest?: (
        targetIds: number[],
        questData: {
            title: string;
            category?: string;
            giver?: string;
            location?: string;
            rewardXp?: number;
            rewardGp?: number;
            description?: string;
            objectives?: string[];
        }
    ) => Promise<void> | void;
}

export function DmCoPilotSidebar({
    players,
    onCommitBulkItems,
    onDispatchDmQuest
}: DmCoPilotSidebarProps) {
    const [open, setOpen] = useState(false);
    const [llmConfig, setLlmConfig] = useState<LlmConnectionConfig>(DEFAULT_LLM_CONFIG);
    const [itemCount, setItemCount] = useState<number>(5);
    const [input, setInput] = useState("");
    const [isStreaming, setIsStreaming] = useState(false);
    const [turns, setTurns] = useState<DmChatTurn[]>([]);
    const scrollRef = useRef<HTMLDivElement>(null);

    const avgLevel =
        players.length > 0
            ? Math.max(1, Math.round(players.reduce((acc, p) => acc + (p.level || 1), 0) / players.length))
            : 3;

    useEffect(() => {
        setLlmConfig(loadSavedLlmConfig());
    }, []);

    useEffect(() => {
        if (scrollRef.current) {
            scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
        }
    }, [turns, isStreaming]);

    const sendDmQuery = async (promptText: string, requestedHelper?: string) => {
        if (!promptText.trim() || isStreaming) return;

        // Auto-clear unused A2UI cards from earlier turns when sending a new prompt
        const prunedHistory = turns.map((t) => {
            if (t.role !== "assistant" || !t.surfaces || t.surfaces.length === 0) return t;
            const used = new Set(t.usedSurfaceIds || []);
            return { ...t, surfaces: t.surfaces.filter((s) => used.has(s.surfaceId)) };
        });

        const userTurn: DmChatTurn = {
            id: `dm-user-${Date.now()}`,
            role: "user",
            content: promptText.trim()
        };
        const assistantTurnId = `dm-assistant-${Date.now() + 1}`;
        const initialAssistantTurn: DmChatTurn = {
            id: assistantTurnId,
            role: "assistant",
            content: "",
            toolCalls: [],
            surfaces: [],
            usedSurfaceIds: []
        };

        const updatedHistory = [...prunedHistory, userTurn];
        setTurns([...updatedHistory, initialAssistantTurn]);
        setInput("");
        setIsStreaming(true);

        try {
            const response = await fetch("/api/ag-ui/dm/chat", {
                method: "POST",
                headers: {
                    "Content-Type": "application/json",
                    ...(llmConfig.apiKey ? { "X-LLM-Api-Key": llmConfig.apiKey } : {})
                },
                body: JSON.stringify({
                    partyLevel: avgLevel,
                    requestedHelper,
                    itemCount,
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

            while (true) {
                const { done, value } = await reader.read();
                if (done) break;
                buffer += decoder.decode(value, { stream: true });

                const lines = buffer.split("\n\n");
                buffer = lines.pop() || "";

                for (const block of lines) {
                    const dataLine = block.split("\n").find((l) => l.startsWith("data: "));
                    if (!dataLine) continue;
                    try {
                        const evt = JSON.parse(dataLine.slice(6));
                        setTurns((prev) =>
                            prev.map((turn) => {
                                if (turn.id !== assistantTurnId) return turn;
                                if (evt.type === "TOOL_CALL_START") {
                                    return { ...turn, toolCalls: [...(turn.toolCalls || []), evt.toolCallName] };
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
                }
            }
        } catch (err: any) {
            setTurns((prev) =>
                prev.map((turn) =>
                    turn.id === assistantTurnId
                        ? { ...turn, content: `DM Forge connection error: ${err.message}` }
                        : turn
                )
            );
        } finally {
            setIsStreaming(false);
        }
    };

    return (
        <Sheet open={open} onOpenChange={setOpen}>
            <SheetTrigger asChild>
                <Button
                    size="sm"
                    className="h-8 px-3 gap-1.5 text-xs bg-gradient-to-r from-amber-600 to-purple-600 hover:from-amber-500 hover:to-purple-500 text-white font-bold shadow-sm"
                >
                    <Sparkles className="w-3.5 h-3.5 shrink-0" />
                    <span>DM Prep Co-Pilot</span>
                </Button>
            </SheetTrigger>

            <SheetContent
                side="right"
                className="w-full sm:max-w-xl bg-slate-950 border-slate-800 text-slate-100 flex flex-col p-0"
            >
                <SheetHeader className="p-3 sm:p-4 pb-2.5 sm:pb-3 border-b border-slate-800 bg-slate-900/70 space-y-0 text-left">
                    <div className="flex items-center justify-between gap-2 pr-8">
                        <div className="flex items-center gap-2 min-w-0">
                            <div className="p-1.5 rounded-lg bg-amber-500/20 border border-amber-500/40 text-amber-400 shrink-0">
                                <Hammer className="w-4 h-4" />
                            </div>
                            <div className="min-w-0">
                                <SheetTitle className="text-sm font-bold text-white flex items-center gap-1.5 truncate">
                                    <span className="truncate">DM Prep Co-Pilot</span>
                                    <Badge variant="outline" className="hidden sm:inline-flex text-[9px] border-amber-500/40 text-amber-300 shrink-0">
                                        AG-UI + A2UI
                                    </Badge>
                                </SheetTitle>
                                <p className="hidden sm:block text-[11px] text-slate-400 truncate">
                                    Party telemetry, encounter math, quest drafts &amp; bulk loot forge • Human DM approves all drops
                                </p>
                            </div>
                        </div>
                        <div className="flex items-center gap-0.5 shrink-0">
                            {turns.length > 0 && (
                                <Button
                                    type="button"
                                    variant="ghost"
                                    size="sm"
                                    className="h-8 sm:h-7 px-2 text-[11px] text-slate-400 hover:text-white"
                                    onClick={() => setTurns([])}
                                    title="Clear conversation"
                                >
                                    <Trash2 className="w-3.5 h-3.5" />
                                </Button>
                            )}
                            <LlmSettingsModal config={llmConfig} onChange={setLlmConfig} />
                        </div>
                    </div>

                    {/* Quick DM Prep Triggers + Batch Count (Single-row scrollable on mobile) */}
                    <div className="flex flex-nowrap sm:flex-wrap overflow-x-auto items-center gap-1.5 pt-2 pb-0.5 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-cyan-500/35 bg-cyan-950/40 text-cyan-200 hover:bg-cyan-900/50"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    "Summarize the active party's AC, HP, Passive Perception, weakest saving throws, and notable magic items.",
                                    "party_summary"
                                )
                            }
                        >
                            <Users className="w-3 h-3 mr-1" />
                            Party Brief
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-emerald-500/35 bg-emerald-950/40 text-emerald-200 hover:bg-emerald-900/50"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Draft a punchy Level ${avgLevel} side quest hook with 3 clear objectives and fair XP/GP rewards for this party.`,
                                    "quest_draft"
                                )
                            }
                        >
                            <ScrollText className="w-3 h-3 mr-1" />
                            Draft Quest
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-amber-500/35 bg-amber-950/40 text-amber-200 hover:bg-amber-900/50"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Generate a Level ${avgLevel} boss encounter loot hoard with ${itemCount} engine-ready items (magic weapon with extra damage, charged wand, cloak, potion, and resistance ring).`,
                                    "boss_hoard"
                                )
                            }
                        >
                            <Hammer className="w-3 h-3 mr-1" />
                            Boss Loot
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-indigo-500/35 bg-indigo-950/40 text-indigo-200 hover:bg-indigo-900/50"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Generate a town blacksmith & magic shop inventory with ${itemCount} items for a Level ${avgLevel} party.`,
                                    "shop_inventory"
                                )
                            }
                        >
                            <Store className="w-3 h-3 mr-1" />
                            Shop Stock
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-teal-500/35 bg-teal-950/40 text-teal-200 hover:bg-teal-900/50"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Generate ${itemCount} useful potions, elixirs, and throwable consumables with structured healing, temp HP, or buffs.`,
                                    "potion_pack"
                                )
                            }
                        >
                            <FlaskConical className="w-3 h-3 mr-1" />
                            Potions
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-red-500/35 bg-red-950/40 text-red-200 hover:bg-red-900/50"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Generate 3 mysterious cursed magic items with enticing unidentified shownEffect and hidden cursed trueEffect for a Level ${avgLevel} party.`,
                                    "cursed_relics"
                                )
                            }
                        >
                            <Skull className="w-3 h-3 mr-1" />
                            Cursed Relics
                        </Button>

                        <div className="sm:ml-auto flex items-center gap-1 text-[10px] text-slate-400 shrink-0 pl-1">
                            <span>Qty:</span>
                            <select
                                value={itemCount}
                                onChange={(e) => setItemCount(parseInt(e.target.value, 10) || 5)}
                                className="h-7 sm:h-6 px-1.5 rounded bg-slate-900 border border-slate-700 text-amber-300 font-mono font-bold text-base sm:text-xs"
                            >
                                <option value={3}>3</option>
                                <option value={5}>5</option>
                                <option value={6}>6</option>
                                <option value={8}>8</option>
                            </select>
                        </div>
                    </div>
                </SheetHeader>

                {/* Conversation & A2UI DM Prep Stream */}
                <div ref={scrollRef} className="flex-1 min-h-0 overflow-y-auto p-3 sm:p-4 space-y-4">
                    {turns.length === 0 && (
                        <div className="py-5 px-3 flex flex-col items-center text-center space-y-4">
                            <div className="p-3 rounded-2xl bg-amber-500/10 border border-amber-500/30 text-amber-300">
                                <Bot className="w-6 h-6" />
                            </div>
                            <div className="space-y-1 max-w-sm">
                                <p className="text-sm font-bold text-white">
                                    DM Prep Co-Pilot Ready
                                </p>
                                <p className="text-[11px] text-slate-400 leading-relaxed">
                                    Ask any prep question directly, check encounter XP budgets against your live party, draft quests, or forge bulk engine-ready loot.
                                </p>
                            </div>
                            <div className="w-full space-y-1.5 text-left">
                                <p className="text-[10px] font-bold uppercase tracking-wider text-slate-500 px-1">
                                    Suggested Prompts (Optional)
                                </p>
                                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                                    <button
                                        type="button"
                                        disabled={isStreaming}
                                        onClick={() =>
                                            sendDmQuery(
                                                "Check our active party's weakest saving throws and highest Passive Perception."
                                            )
                                        }
                                        className="p-2.5 rounded-xl bg-slate-900/90 hover:bg-slate-800/90 border border-slate-800 hover:border-cyan-500/40 text-left transition-colors"
                                    >
                                        <div className="flex items-center gap-1.5 text-[11px] font-semibold text-cyan-300">
                                            <Users className="w-3.5 h-3.5 shrink-0" />
                                            <span>Party Weaknesses</span>
                                        </div>
                                        <p className="text-[10px] text-slate-400 mt-0.5">
                                            Inspect AC, saves, Passive Perception &amp; gear
                                        </p>
                                    </button>
                                    <button
                                        type="button"
                                        disabled={isStreaming}
                                        onClick={() =>
                                            sendDmQuery(
                                                "Is 4 Goblins (CR 1/4) and 1 Bugbear (CR 1) a balanced encounter for this party?"
                                            )
                                        }
                                        className="p-2.5 rounded-xl bg-slate-900/90 hover:bg-slate-800/90 border border-slate-800 hover:border-rose-500/40 text-left transition-colors"
                                    >
                                        <div className="flex items-center gap-1.5 text-[11px] font-semibold text-rose-300">
                                            <Swords className="w-3.5 h-3.5 shrink-0" />
                                            <span>Encounter Difficulty</span>
                                        </div>
                                        <p className="text-[10px] text-slate-400 mt-0.5">
                                            Calculate 2024 DMG XP budget vs live party
                                        </p>
                                    </button>
                                    <button
                                        type="button"
                                        disabled={isStreaming}
                                        onClick={() =>
                                            sendDmQuery(
                                                `Draft a mystery tavern quest hook for a Level ${avgLevel} party with 3 clear objectives.`
                                            )
                                        }
                                        className="p-2.5 rounded-xl bg-slate-900/90 hover:bg-slate-800/90 border border-slate-800 hover:border-emerald-500/40 text-left transition-colors"
                                    >
                                        <div className="flex items-center gap-1.5 text-[11px] font-semibold text-emerald-300">
                                            <ScrollText className="w-3.5 h-3.5 shrink-0" />
                                            <span>Draft a Quest Card</span>
                                        </div>
                                        <p className="text-[10px] text-slate-400 mt-0.5">
                                            Reviewable hook with 1-click party dispatch
                                        </p>
                                    </button>
                                    <button
                                        type="button"
                                        disabled={isStreaming}
                                        onClick={() =>
                                            sendDmQuery(
                                                `Forge ${itemCount} frost-themed dungeon loot items for a Level ${avgLevel} party.`
                                            )
                                        }
                                        className="p-2.5 rounded-xl bg-slate-900/90 hover:bg-slate-800/90 border border-slate-800 hover:border-amber-500/40 text-left transition-colors"
                                    >
                                        <div className="flex items-center gap-1.5 text-[11px] font-semibold text-amber-300">
                                            <Hammer className="w-3.5 h-3.5 shrink-0" />
                                            <span>Forge Custom Loot</span>
                                        </div>
                                        <p className="text-[10px] text-slate-400 mt-0.5">
                                            Engine-ready weapons, wands &amp; consumables
                                        </p>
                                    </button>
                                </div>
                            </div>
                        </div>
                    )}

                    {turns.map((turn) => (
                        <div key={turn.id} className="space-y-2.5">
                            {turn.role === "user" ? (
                                <div className="flex justify-end">
                                    <div className="max-w-[85%] rounded-2xl rounded-tr-sm px-3.5 py-2 bg-amber-600 text-white text-xs">
                                        {turn.content}
                                    </div>
                                </div>
                            ) : (
                                <div className="space-y-2.5">
                                    {turn.toolCalls && turn.toolCalls.length > 0 && (
                                        <div className="flex flex-wrap gap-1.5">
                                            {turn.toolCalls.map((tc, i) => (
                                                <span
                                                    key={i}
                                                    className="inline-flex items-center gap-1 text-[10px] px-2 py-0.5 rounded-full bg-slate-900 border border-slate-800 text-slate-400 font-mono"
                                                >
                                                    <Wrench className="w-2.5 h-2.5 text-amber-400" />
                                                    {tc}()
                                                </span>
                                            ))}
                                        </div>
                                    )}

                                    {turn.content && (
                                        <div className="rounded-2xl rounded-tl-sm p-3.5 bg-slate-900/95 border border-slate-800 shadow-sm">
                                            <CoPilotMarkdown content={turn.content} />
                                        </div>
                                    )}

                                    {turn.surfaces && turn.surfaces.length > 0 && (
                                        <div className="space-y-2.5">
                                            {turn.surfaces.map((surface) => (
                                                <div key={surface.surfaceId} className="relative">
                                                    <button
                                                        type="button"
                                                        onClick={() =>
                                                            setTurns((prev) =>
                                                                prev.map((t) =>
                                                                    t.id === turn.id
                                                                        ? {
                                                                              ...t,
                                                                              surfaces: (t.surfaces || []).filter(
                                                                                  (s) => s.surfaceId !== surface.surfaceId
                                                                              )
                                                                          }
                                                                        : t
                                                                )
                                                            )
                                                        }
                                                        title="Dismiss forge card"
                                                        className="absolute top-2 right-2 z-10 p-1 rounded-md bg-slate-950/80 border border-slate-700/80 text-slate-400 hover:text-white hover:bg-slate-800"
                                                    >
                                                        <X className="w-3 h-3" />
                                                    </button>
                                                    <A2UiRenderer
                                                        surface={surface}
                                                        dmPlayers={players}
                                                        onCommitBulkItems={async (items, ids, isId) => {
                                                            setTurns((prev) =>
                                                                prev.map((t) =>
                                                                    t.id === turn.id
                                                                        ? {
                                                                              ...t,
                                                                              usedSurfaceIds: [
                                                                                  ...(t.usedSurfaceIds || []),
                                                                                  surface.surfaceId
                                                                              ]
                                                                          }
                                                                        : t
                                                                )
                                                            );
                                                            return onCommitBulkItems(items, ids, isId);
                                                        }}
                                                        onDispatchDmQuest={async (targetIds, questData) => {
                                                            setTurns((prev) =>
                                                                prev.map((t) =>
                                                                    t.id === turn.id
                                                                        ? {
                                                                              ...t,
                                                                              usedSurfaceIds: [
                                                                                  ...(t.usedSurfaceIds || []),
                                                                                  surface.surfaceId
                                                                              ]
                                                                          }
                                                                        : t
                                                                )
                                                            );
                                                            if (onDispatchDmQuest) {
                                                                await onDispatchDmQuest(targetIds, questData);
                                                            }
                                                        }}
                                                    />
                                                </div>
                                            ))}
                                        </div>
                                    )}
                                </div>
                            )}
                        </div>
                    ))}

                    {isStreaming && (
                        <div className="flex items-center gap-2 text-xs text-amber-400 animate-pulse">
                            <Loader2 className="w-3.5 h-3.5 animate-spin" />
                            <span>Thinking &amp; running DM Prep tools...</span>
                        </div>
                    )}
                </div>

                {/* DM Prompt Bar */}
                <form
                    onSubmit={(e) => {
                        e.preventDefault();
                        sendDmQuery(input);
                    }}
                    className="p-2.5 sm:p-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] border-t border-slate-800 bg-slate-900/70 flex items-center gap-2 shrink-0"
                >
                    <Input
                        value={input}
                        onChange={(e) => setInput(e.target.value)}
                        placeholder="Ask about party balance, encounter XP, quests, or loot..."
                        className="bg-slate-950 border-slate-800 text-base sm:text-xs h-10 sm:h-9 text-slate-100"
                        disabled={isStreaming}
                    />
                    <Button
                        type="submit"
                        size="icon"
                        disabled={!input.trim() || isStreaming}
                        className="bg-amber-600 hover:bg-amber-500 text-white shrink-0 h-10 w-10 sm:h-9 sm:w-9"
                    >
                        <Send className="w-4 h-4" />
                    </Button>
                </form>
            </SheetContent>
        </Sheet>
    );
}
