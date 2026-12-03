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
    Compass,
    Trash2
} from "lucide-react";
import { CoPilotEntityHints } from "./CoPilotMarkdown";
import { LlmSettingsModal } from "./LlmSettingsModal";
import { useAgUiChat } from "./useAgUiChat";
import { AgUiTurnList } from "./AgUiTurnList";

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
    const [targetAcInput, setTargetAcInput] = useState<string>("15");
    const targetAc = (() => {
        const n = parseInt(targetAcInput, 10);
        return Number.isFinite(n) ? Math.max(5, Math.min(30, n)) : 15;
    })();
    const [input, setInput] = useState("");
    const scrollRef = useRef<HTMLDivElement>(null);

    const {
        llmConfig,
        setLlmConfig,
        turns,
        isStreaming,
        sendMessage,
        clearTurns,
        markSurfaceUsed,
        dismissSurface
    } = useAgUiChat({
        endpoint: "/api/ag-ui/chat",
        idPrefix: "player",
        errorLabel: "Co-Pilot connection error"
    });

    useEffect(() => {
        if (scrollRef.current) {
            scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
        }
    }, [turns, isStreaming]);

    const sendQuery = (promptText: string, requestedHelper?: string) => {
        if (!promptText.trim() || isStreaming) return;
        setInput("");
        void sendMessage(promptText, {
            characterId,
            targetAc,
            requestedHelper
        });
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
                                    onClick={clearTurns}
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

                    <AgUiTurnList
                        turns={turns}
                        isStreaming={isStreaming}
                        streamingLabel="Koog Co-Pilot is analyzing sheet & simulating dice outcomes..."
                        accent="indigo"
                        entities={knownEntities}
                        onDismissSurface={dismissSurface}
                        onMarkSurfaceUsed={markSurfaceUsed}
                        onOpenRollComposer={(req) => {
                            setOpen(false);
                            onOpenRollComposer(req);
                        }}
                        onQuickSimulatedRoll={onQuickSimulatedRoll}
                        onLearnAndPrepareSpell={onLearnAndPrepareSpell}
                        onAddQuestObjective={onAddQuestObjective}
                        onAddQuestLog={onAddQuestLog}
                        onCreateExtractedQuest={onCreateExtractedQuest}
                    />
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
