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
        errorLabel: "Mind Goblin connection error"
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
                    className="h-8 px-2.5 sm:px-3 gap-1.5 text-xs bg-primary hover:bg-primary/90 text-primary-foreground shadow-xs"
                >
                    <Bot className="w-4 h-4 shrink-0" />
                    <span>Mind Goblin</span>
                </Button>
            </SheetTrigger>

            <SheetContent
                side="right"
                className="w-full sm:max-w-lg bg-background border-border text-foreground flex flex-col p-0"
            >
                <SheetHeader className="p-3 sm:p-4 pb-2.5 sm:pb-3 border-b border-border bg-card/80 space-y-0 text-left">
                    <div className="flex items-center justify-between gap-2 pr-8">
                        <div className="flex items-center gap-2 min-w-0">
                            <div className="p-1.5 rounded-lg bg-primary/10 border border-primary/25 text-primary shrink-0">
                                <Bot className="w-4 h-4" />
                            </div>
                            <div className="min-w-0">
                                <SheetTitle className="font-display text-sm font-bold text-foreground flex items-center gap-1.5 truncate">
                                    <span className="truncate">Mind Goblin</span>
                                    <Badge variant="secondary" className="hidden sm:inline-flex text-[9px] font-mono shrink-0">
                                        Advisor
                                    </Badge>
                                </SheetTitle>
                                <p className="hidden sm:block text-[11px] text-muted-foreground truncate">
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
                                    className="h-8 sm:h-7 px-2 text-[11px] text-muted-foreground hover:text-foreground"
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
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            onClick={() => sendQuery(`What is my highest-damage turn action against AC ${targetAc}?`, "tactical_advisor")}
                            disabled={isStreaming}
                        >
                            <Swords className="w-3 h-3 mr-1 text-primary" />
                            Best Turn
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            onClick={() => sendQuery("Break down my Armor Class, Initiative, and Save DC.", "stat_breakdown")}
                            disabled={isStreaming}
                        >
                            <Shield className="w-3 h-3 mr-1 text-emerald-600 dark:text-emerald-400" />
                            Stats
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            onClick={() => sendQuery("Which spells should I prepare and which are always prepared?", "spell_prep")}
                            disabled={isStreaming}
                        >
                            <BookOpen className="w-3 h-3 mr-1 text-primary" />
                            Spells
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            onClick={() => sendQuery("Analyze my active quests and recommend the best skill checks, spells, and next objectives.", "quest_advisor")}
                            disabled={isStreaming}
                        >
                            <Compass className="w-3 h-3 mr-1 text-amber-600 dark:text-amber-400" />
                            Quests
                        </Button>

                        <div className="sm:ml-auto flex items-center gap-1 text-[10px] text-muted-foreground shrink-0 pl-1">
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
                                className="w-12 h-7 sm:h-6 px-1 text-center rounded bg-background border border-input text-foreground font-mono font-bold text-base sm:text-xs"
                            />
                        </div>
                    </div>
                </SheetHeader>

                {/* Conversation & A2UI Helper Stream */}
                <div ref={scrollRef} className="flex-1 min-h-0 overflow-y-auto p-3 sm:p-4 space-y-4">
                    {turns.length === 0 && !isStreaming && (
                        <div className="h-full flex flex-col items-center justify-center text-center px-3 py-6 space-y-5">
                            <div className="space-y-2 max-w-sm">
                                <div className="w-12 h-12 mx-auto rounded-2xl bg-primary/10 border border-primary/25 flex items-center justify-center text-primary shadow-xs">
                                    <Sparkles className="w-6 h-6" />
                                </div>
                                <h3 className="font-display text-sm font-bold text-foreground">
                                    How can I help {characterName} right now?
                                </h3>
                                <p className="text-xs text-muted-foreground leading-relaxed">
                                    Ask any 5e (2024) rules question, check how your spells or gear work, or pick a quick suggestion below.
                                </p>
                            </div>

                            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 w-full max-w-md text-left">
                                {[
                                    {
                                        title: "Best Move This Turn",
                                        desc: `Rank my attacks & spells vs AC ${targetAc}`,
                                        icon: Swords,
                                        iconColor: "text-primary",
                                        prompt: `What is my highest-damage turn action against AC ${targetAc}?`,
                                        helper: "tactical_advisor"
                                    },
                                    {
                                        title: "Explain My Stats",
                                        desc: "How are my AC, Initiative & Save DC calculated?",
                                        icon: Shield,
                                        iconColor: "text-emerald-600 dark:text-emerald-400",
                                        prompt: "Break down my Armor Class, Initiative, and Save DC.",
                                        helper: "stat_breakdown"
                                    },
                                    {
                                        title: "Spell Prep Ideas",
                                        desc: "Review prepared spells & top picks for today",
                                        icon: BookOpen,
                                        iconColor: "text-primary",
                                        prompt: "Which spells should I prepare and which are always prepared?",
                                        helper: "spell_prep"
                                    },
                                    {
                                        title: "Quest Strategy",
                                        desc: "Match my best skills & utility spells to quests",
                                        icon: Compass,
                                        iconColor: "text-amber-600 dark:text-amber-400",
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
                                            className="p-3 rounded-xl border border-border bg-card hover:bg-accent/60 hover:border-primary/40 transition-all text-left space-y-1 group shadow-2xs"
                                        >
                                            <div className="flex items-center gap-1.5 text-xs font-bold text-foreground group-hover:text-primary transition-colors">
                                                <Icon className={`w-3.5 h-3.5 shrink-0 ${rec.iconColor}`} />
                                                <span>{rec.title}</span>
                                            </div>
                                            <p className="text-[11px] text-muted-foreground leading-snug">{rec.desc}</p>
                                        </button>
                                    );
                                })}
                            </div>
                        </div>
                    )}

                    <AgUiTurnList
                        turns={turns}
                        isStreaming={isStreaming}
                        streamingLabel="Mind Goblin is analyzing sheet & simulating dice outcomes..."
                        accent="primary"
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
                    className="p-2.5 sm:p-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] border-t border-border bg-card/80 flex items-center gap-2 shrink-0"
                >
                    <Input
                        value={input}
                        onChange={(e) => setInput(e.target.value)}
                        placeholder="Ask about your best attack, rules, or spells..."
                        className="bg-background border-input text-base sm:text-xs h-10 sm:h-9 text-foreground"
                        disabled={isStreaming}
                    />
                    <Button
                        type="submit"
                        size="icon"
                        disabled={!input.trim() || isStreaming}
                        className="bg-primary hover:bg-primary/90 text-primary-foreground shrink-0 h-10 w-10 sm:h-9 sm:w-9"
                    >
                        <Send className="w-4 h-4" />
                    </Button>
                </form>
            </SheetContent>
        </Sheet>
    );
}
