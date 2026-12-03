"use client";

import React, { useState, useEffect, useRef } from "react";
import { Sheet, SheetContent, SheetHeader, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import {
    Bot,
    Send,
    Sparkles,
    Swords,
    Shield,
    BookOpen,
    Loader2,
    Wrench,
    Compass,
    X,
    Trash2
} from "lucide-react";
import { A2UiRenderer, A2UiSurfacePayload } from "@/components/a2ui/A2UiRenderer";
import { CoPilotMarkdown, CoPilotEntityHints } from "./CoPilotMarkdown";
import {
    LlmSettingsModal,
    LlmConnectionConfig,
    DEFAULT_LLM_CONFIG,
    loadSavedLlmConfig
} from "./LlmSettingsModal";

interface ChatTurn {
    id: string;
    role: "user" | "assistant";
    content: string;
    toolCalls?: string[];
    surfaces?: A2UiSurfacePayload[];
    usedSurfaceIds?: string[];
}

interface CoPilotSidebarProps {
    characterId: number;
    characterName: string;
    knownEntities?: CoPilotEntityHints;
    onOpenRollComposer: (rollRequest: any) => void;
    onQuickSimulatedRoll: (rollRequest: any) => void;
    onLearnAndPrepareSpell?: (spellId: string) => void;
    onAddQuestObjective?: (questId: number, description: string) => void;
    onAddQuestLog?: (questId: number, content: string) => void;
    onCreateExtractedQuest?: (questData: any) => void;
}

export function CoPilotSidebar({
    characterId,
    characterName,
    knownEntities,
    onOpenRollComposer,
    onQuickSimulatedRoll,
    onLearnAndPrepareSpell,
    onAddQuestObjective,
    onAddQuestLog,
    onCreateExtractedQuest
}: CoPilotSidebarProps) {
    const [open, setOpen] = useState(false);
    const [llmConfig, setLlmConfig] = useState<LlmConnectionConfig>(DEFAULT_LLM_CONFIG);
    const [targetAcInput, setTargetAcInput] = useState<string>("15");
    const targetAc = (() => {
        const n = parseInt(targetAcInput, 10);
        return Number.isFinite(n) ? Math.max(5, Math.min(30, n)) : 15;
    })();
    const [input, setInput] = useState("");
    const [isStreaming, setIsStreaming] = useState(false);
    const [turns, setTurns] = useState<ChatTurn[]>([]);
    const scrollRef = useRef<HTMLDivElement>(null);

    useEffect(() => {
        setLlmConfig(loadSavedLlmConfig());
    }, []);

    useEffect(() => {
        if (scrollRef.current) {
            scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
        }
    }, [turns, isStreaming]);

    const markSurfaceUsed = (turnId: string, surfaceId: string) => {
        setTurns((prev) =>
            prev.map((t) => {
                if (t.id !== turnId) return t;
                const existing = t.usedSurfaceIds || [];
                if (existing.includes(surfaceId)) return t;
                return { ...t, usedSurfaceIds: [...existing, surfaceId] };
            })
        );
    };

    const dismissSurface = (turnId: string, surfaceId: string) => {
        setTurns((prev) =>
            prev.map((t) =>
                t.id === turnId
                    ? { ...t, surfaces: (t.surfaces || []).filter((s) => s.surfaceId !== surfaceId) }
                    : t
            )
        );
    };

    const sendQuery = async (promptText: string, requestedHelper?: string) => {
        if (!promptText.trim() || isStreaming) return;

        // Clean up any unused A2UI action boxes from previous turns so they disappear once the conversation moves on
        const prunedHistory = turns.map((t) => {
            if (t.role !== "assistant" || !t.surfaces || t.surfaces.length === 0) return t;
            const used = new Set(t.usedSurfaceIds || []);
            return {
                ...t,
                surfaces: t.surfaces.filter((s) => used.has(s.surfaceId))
            };
        });

        const userTurn: ChatTurn = {
            id: `user-${Date.now()}`,
            role: "user",
            content: promptText.trim()
        };
        const assistantTurnId = `assistant-${Date.now() + 1}`;
        const initialAssistantTurn: ChatTurn = {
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
            const response = await fetch("/api/ag-ui/chat", {
                method: "POST",
                headers: {
                    "Content-Type": "application/json",
                    ...(llmConfig.apiKey ? { "X-LLM-Api-Key": llmConfig.apiKey } : {})
                },
                body: JSON.stringify({
                    characterId,
                    targetAc,
                    requestedHelper,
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
                    const dataLine = block
                        .split("\n")
                        .find((l) => l.startsWith("data: "));
                    if (!dataLine) continue;

                    try {
                        const evt = JSON.parse(dataLine.slice(6));
                        setTurns((prev) =>
                            prev.map((turn) => {
                                if (turn.id !== assistantTurnId) return turn;
                                if (evt.type === "TOOL_CALL_START") {
                                    const nextTools = [...(turn.toolCalls || []), evt.toolCallName];
                                    return { ...turn, toolCalls: nextTools };
                                }
                                if (evt.type === "CUSTOM" && evt.name === "a2ui_surface" && evt.value) {
                                    const nextSurfaces = [...(turn.surfaces || []), evt.value as A2UiSurfacePayload];
                                    return { ...turn, surfaces: nextSurfaces };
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
                        // Ignore malformed chunk
                    }
                }
            }
        } catch (err: any) {
            setTurns((prev) =>
                prev.map((turn) =>
                    turn.id === assistantTurnId
                        ? { ...turn, content: `Co-Pilot connection error: ${err.message}` }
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
                    className="h-8 px-2.5 sm:px-3 gap-1.5 text-xs bg-gradient-to-r from-indigo-600 to-purple-600 hover:from-indigo-500 hover:to-purple-500 text-white shadow-sm"
                >
                    <Bot className="w-4 h-4 shrink-0" />
                    <span className="hidden sm:inline">Tactical Co-Pilot</span>
                    <span className="sm:hidden">Co-Pilot</span>
                </Button>
            </SheetTrigger>

            <SheetContent
                side="right"
                className="w-full sm:max-w-lg bg-slate-950 border-slate-800 text-slate-100 flex flex-col p-0"
            >
                <SheetHeader className="p-3 sm:p-4 pb-2.5 sm:pb-3 border-b border-slate-800 bg-slate-900/60 space-y-0 text-left">
                    <div className="flex items-center justify-between gap-2 pr-8">
                        <div className="flex items-center gap-2 min-w-0">
                            <div className="p-1.5 rounded-lg bg-indigo-500/20 border border-indigo-500/30 text-indigo-400 shrink-0">
                                <Bot className="w-4 h-4" />
                            </div>
                            <div className="min-w-0">
                                <SheetTitle className="text-sm font-bold text-white flex items-center gap-1.5 truncate">
                                    <span className="truncate">Tactical Co-Pilot</span>
                                    <Badge variant="outline" className="hidden sm:inline-flex text-[9px] border-indigo-500/40 text-indigo-300 shrink-0">
                                        AG-UI + A2UI
                                    </Badge>
                                </SheetTitle>
                                <p className="hidden sm:block text-[11px] text-slate-400 truncate">
                                    Rules &amp; Turn Advisor for {characterName} (Player Assistant • No AI DM)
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

                    {/* Quick Helper Triggers & Target AC (Single-row horizontally scrollable on mobile) */}
                    <div className="flex flex-nowrap sm:flex-wrap overflow-x-auto items-center gap-1.5 pt-2 pb-0.5 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-indigo-500/30 bg-indigo-950/40 text-indigo-200 hover:bg-indigo-900/50"
                            onClick={() => sendQuery(`What is my highest-damage turn action against AC ${targetAc}?`, "tactical_advisor")}
                            disabled={isStreaming}
                        >
                            <Swords className="w-3 h-3 mr-1" />
                            Best Turn
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-emerald-500/30 bg-emerald-950/40 text-emerald-200 hover:bg-emerald-900/50"
                            onClick={() => sendQuery("Break down my Armor Class, Initiative, and Save DC.", "stat_breakdown")}
                            disabled={isStreaming}
                        >
                            <Shield className="w-3 h-3 mr-1" />
                            Stats
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-purple-500/30 bg-purple-950/40 text-purple-200 hover:bg-purple-900/50"
                            onClick={() => sendQuery("Which spells should I prepare and which are always prepared?", "spell_prep")}
                            disabled={isStreaming}
                        >
                            <BookOpen className="w-3 h-3 mr-1" />
                            Spells
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap border-amber-500/30 bg-amber-950/40 text-amber-200 hover:bg-amber-900/50"
                            onClick={() => sendQuery("Analyze my active quests and recommend the best skill checks, spells, and next objectives.", "quest_advisor")}
                            disabled={isStreaming}
                        >
                            <Compass className="w-3 h-3 mr-1" />
                            Quests
                        </Button>

                        <div className="sm:ml-auto flex items-center gap-1 text-[10px] text-slate-400 shrink-0 pl-1">
                            <span className="whitespace-nowrap">AC:</span>
                            <input
                                type="number"
                                inputMode="numeric"
                                min={5}
                                max={30}
                                value={targetAcInput}
                                placeholder="15"
                                onChange={(e) => setTargetAcInput(e.target.value)}
                                onBlur={() => setTargetAcInput(String(targetAc))}
                                className="w-12 h-7 sm:h-6 px-1 text-center rounded bg-slate-900 border border-slate-700 text-white font-mono font-bold text-base sm:text-xs"
                            />
                        </div>
                    </div>
                </SheetHeader>

                {/* Conversation & A2UI Helper Stream */}
                <div ref={scrollRef} className="flex-1 min-h-0 overflow-y-auto p-3 sm:p-4 space-y-4">
                    {turns.length === 0 && !isStreaming && (
                        <div className="h-full flex flex-col items-center justify-center text-center px-3 py-6 space-y-5">
                            <div className="space-y-2 max-w-sm">
                                <div className="w-12 h-12 mx-auto rounded-2xl bg-gradient-to-br from-indigo-500/20 to-purple-500/20 border border-indigo-500/30 flex items-center justify-center text-indigo-300 shadow-inner">
                                    <Sparkles className="w-6 h-6" />
                                </div>
                                <h3 className="text-sm font-bold text-white">
                                    How can I help {characterName} right now?
                                </h3>
                                <p className="text-xs text-slate-400 leading-relaxed">
                                    Ask any 5e (2024) rules question, check how your spells or gear work, or pick a quick suggestion below.
                                </p>
                            </div>

                            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 w-full max-w-md text-left">
                                {[
                                    {
                                        title: "Best Move This Turn",
                                        desc: `Rank my attacks & spells vs AC ${targetAc}`,
                                        icon: Swords,
                                        accent: "border-indigo-500/30 hover:border-indigo-400/70 bg-indigo-950/25 text-indigo-300",
                                        prompt: `What is my highest-damage turn action against AC ${targetAc}?`,
                                        helper: "tactical_advisor"
                                    },
                                    {
                                        title: "Explain My Stats",
                                        desc: "How are my AC, Initiative & Save DC calculated?",
                                        icon: Shield,
                                        accent: "border-emerald-500/30 hover:border-emerald-400/70 bg-emerald-950/25 text-emerald-300",
                                        prompt: "Break down my Armor Class, Initiative, and Save DC.",
                                        helper: "stat_breakdown"
                                    },
                                    {
                                        title: "Spell Prep Ideas",
                                        desc: "Review prepared spells & top picks for today",
                                        icon: BookOpen,
                                        accent: "border-purple-500/30 hover:border-purple-400/70 bg-purple-950/25 text-purple-300",
                                        prompt: "Which spells should I prepare and which are always prepared?",
                                        helper: "spell_prep"
                                    },
                                    {
                                        title: "Quest Strategy",
                                        desc: "Match my best skills & utility spells to quests",
                                        icon: Compass,
                                        accent: "border-amber-500/30 hover:border-amber-400/70 bg-amber-950/25 text-amber-300",
                                        prompt: "Analyze my active quests and recommend the best skill checks, spells, and next objectives.",
                                        helper: "quest_advisor"
                                    }
                                ].map((rec) => {
                                    const Icon = rec.icon;
                                    return (
                                        <button
                                            key={rec.title}
                                            type="button"
                                            onClick={() => sendQuery(rec.prompt, rec.helper)}
                                            className={`p-3 rounded-xl border transition-all text-left space-y-1 group ${rec.accent}`}
                                        >
                                            <div className="flex items-center gap-1.5 text-xs font-bold text-white group-hover:text-indigo-200">
                                                <Icon className="w-3.5 h-3.5 shrink-0" />
                                                <span>{rec.title}</span>
                                            </div>
                                            <p className="text-[11px] text-slate-400 leading-snug">{rec.desc}</p>
                                        </button>
                                    );
                                })}
                            </div>
                        </div>
                    )}

                    {turns.map((turn) => (
                        <div key={turn.id} className="space-y-2.5">
                            {turn.role === "user" ? (
                                <div className="flex justify-end">
                                    <div className="max-w-[85%] rounded-2xl rounded-tr-sm px-3.5 py-2 bg-indigo-600 text-white text-xs leading-relaxed">
                                        {turn.content}
                                    </div>
                                </div>
                            ) : (
                                <div className="space-y-2.5">
                                    {/* AG-UI Tool Call Pills */}
                                    {turn.toolCalls && turn.toolCalls.length > 0 && (
                                        <div className="flex flex-wrap gap-1.5">
                                            {turn.toolCalls.map((tc, i) => (
                                                <span
                                                    key={i}
                                                    className="inline-flex items-center gap-1 text-[10px] px-2 py-0.5 rounded-full bg-slate-900 border border-slate-800 text-slate-400 font-mono"
                                                >
                                                    <Wrench className="w-2.5 h-2.5 text-indigo-400" />
                                                    {tc}()
                                                </span>
                                            ))}
                                        </div>
                                    )}

                                    {/* Streamed Assistant Rich Markdown with D&D Entity Pills */}
                                    {turn.content && (
                                        <div className="rounded-2xl rounded-tl-sm p-3.5 bg-slate-900/95 border border-slate-800 shadow-sm">
                                            <CoPilotMarkdown content={turn.content} entities={knownEntities} />
                                        </div>
                                    )}

                                    {/* A2UI Declarative Helper Surfaces (Auto-cleared on next message if unused, or dismissible with ×) */}
                                    {turn.surfaces && turn.surfaces.length > 0 && (
                                        <div className="space-y-2.5">
                                            {turn.surfaces.map((surface) => (
                                                <div key={surface.surfaceId} className="relative group/a2ui">
                                                    <button
                                                        type="button"
                                                        onClick={() => dismissSurface(turn.id, surface.surfaceId)}
                                                        title="Dismiss action card"
                                                        className="absolute top-2 right-2 z-10 p-1 rounded-md bg-slate-950/80 border border-slate-700/80 text-slate-400 hover:text-white hover:bg-slate-800 opacity-75 hover:opacity-100 transition-opacity"
                                                    >
                                                        <X className="w-3 h-3" />
                                                    </button>
                                                    <A2UiRenderer
                                                        surface={surface}
                                                        onOpenRollComposer={(req) => {
                                                            markSurfaceUsed(turn.id, surface.surfaceId);
                                                            setOpen(false);
                                                            onOpenRollComposer(req);
                                                        }}
                                                        onQuickSimulatedRoll={(req) => {
                                                            markSurfaceUsed(turn.id, surface.surfaceId);
                                                            onQuickSimulatedRoll(req);
                                                        }}
                                                        onLearnAndPrepareSpell={
                                                            onLearnAndPrepareSpell
                                                                ? (spellId) => {
                                                                      markSurfaceUsed(turn.id, surface.surfaceId);
                                                                      onLearnAndPrepareSpell(spellId);
                                                                  }
                                                                : undefined
                                                        }
                                                        onAddQuestObjective={
                                                            onAddQuestObjective
                                                                ? (qId, desc) => {
                                                                      markSurfaceUsed(turn.id, surface.surfaceId);
                                                                      onAddQuestObjective(qId, desc);
                                                                  }
                                                                : undefined
                                                        }
                                                        onAddQuestLog={
                                                            onAddQuestLog
                                                                ? (qId, content) => {
                                                                      markSurfaceUsed(turn.id, surface.surfaceId);
                                                                      onAddQuestLog(qId, content);
                                                                  }
                                                                : undefined
                                                        }
                                                        onCreateExtractedQuest={
                                                            onCreateExtractedQuest
                                                                ? (qData) => {
                                                                      markSurfaceUsed(turn.id, surface.surfaceId);
                                                                      onCreateExtractedQuest(qData);
                                                                  }
                                                                : undefined
                                                        }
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
                        <div className="flex items-center gap-2 text-xs text-indigo-400 animate-pulse">
                            <Loader2 className="w-3.5 h-3.5 animate-spin" />
                            <span>Koog Co-Pilot is analyzing sheet & simulating dice outcomes...</span>
                        </div>
                    )}
                </div>

                {/* Input Bar */}
                <form
                    onSubmit={(e) => {
                        e.preventDefault();
                        sendQuery(input);
                    }}
                    className="p-2.5 sm:p-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] border-t border-slate-800 bg-slate-900/70 flex items-center gap-2 shrink-0"
                >
                    <Input
                        value={input}
                        onChange={(e) => setInput(e.target.value)}
                        placeholder="Ask about your best attack, rules, or spells..."
                        className="bg-slate-950 border-slate-800 text-base sm:text-xs h-10 sm:h-9 text-slate-100"
                        disabled={isStreaming}
                    />
                    <Button
                        type="submit"
                        size="icon"
                        disabled={!input.trim() || isStreaming}
                        className="bg-indigo-600 hover:bg-indigo-500 text-white shrink-0 h-10 w-10 sm:h-9 sm:w-9"
                    >
                        <Send className="w-4 h-4" />
                    </Button>
                </form>
            </SheetContent>
        </Sheet>
    );
}
