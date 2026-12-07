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
    Sparkles,
    Trash2,
    Users,
    ScrollText,
    Swords
} from "lucide-react";
import { LlmSettingsModal } from "./LlmSettingsModal";
import { useAgUiChat } from "./useAgUiChat";
import { AgUiTurnList } from "./AgUiTurnList";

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
    const [itemCount, setItemCount] = useState<number>(5);
    const [input, setInput] = useState("");
    const scrollRef = useRef<HTMLDivElement>(null);

    const avgLevel =
        players.length > 0
            ? Math.max(1, Math.round(players.reduce((acc, p) => acc + (p.level || 1), 0) / players.length))
            : 3;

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
        endpoint: "/api/ag-ui/dm/chat",
        idPrefix: "dm",
        errorLabel: "DM Prep Co-Pilot connection error"
    });

    useEffect(() => {
        if (scrollRef.current) {
            scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
        }
    }, [turns, isStreaming]);

    const sendDmQuery = (promptText: string, requestedHelper?: string) => {
        if (!promptText.trim() || isStreaming) return;
        setInput("");
        void sendMessage(promptText, {
            partyLevel: avgLevel,
            requestedHelper,
            itemCount
        });
    };

    return (
        <Sheet open={open} onOpenChange={setOpen}>
            <SheetTrigger asChild>
                <Button
                    size="sm"
                    className="h-8 px-3 gap-1.5 text-xs bg-primary hover:bg-primary/90 text-primary-foreground font-semibold shadow-xs"
                >
                    <Sparkles className="w-3.5 h-3.5 shrink-0" />
                    <span>DM Prep Co-Pilot</span>
                </Button>
            </SheetTrigger>

            <SheetContent
                side="right"
                className="w-full sm:max-w-xl bg-background border-border text-foreground flex flex-col p-0"
            >
                <SheetHeader className="p-3 sm:p-4 pb-2.5 sm:pb-3 border-b border-border bg-card/80 space-y-0 text-left">
                    <div className="flex items-center justify-between gap-2 pr-8">
                        <div className="flex items-center gap-2 min-w-0">
                            <div className="p-1.5 rounded-lg bg-amber-500/15 border border-amber-500/30 text-amber-700 dark:text-amber-400 shrink-0">
                                <Hammer className="w-4 h-4" />
                            </div>
                            <div className="min-w-0">
                                <SheetTitle className="font-display text-sm font-bold text-foreground flex items-center gap-1.5 truncate">
                                    <span className="truncate">DM Prep Co-Pilot</span>
                                    <Badge variant="secondary" className="hidden sm:inline-flex text-[9px] font-mono shrink-0">
                                        DM Tools
                                    </Badge>
                                </SheetTitle>
                                <p className="hidden sm:block text-[11px] text-muted-foreground truncate">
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

                    {/* Quick DM Prep Triggers + Batch Count (Single-row scrollable on mobile) */}
                    <div className="flex flex-nowrap sm:flex-wrap overflow-x-auto items-center gap-1.5 pt-2 pb-0.5 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    "Summarize the active party's AC, HP, Passive Perception, weakest saving throws, and notable magic items.",
                                    "party_summary"
                                )
                            }
                        >
                            <Users className="w-3 h-3 mr-1 text-primary" />
                            Party Brief
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Draft a punchy Level ${avgLevel} side quest hook with 3 clear objectives and fair XP/GP rewards for this party.`,
                                    "quest_draft"
                                )
                            }
                        >
                            <ScrollText className="w-3 h-3 mr-1 text-emerald-600 dark:text-emerald-400" />
                            Draft Quest
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Generate a Level ${avgLevel} boss encounter loot hoard with ${itemCount} engine-ready items (magic weapon with extra damage, charged wand, cloak, potion, and resistance ring).`,
                                    "boss_hoard"
                                )
                            }
                        >
                            <Hammer className="w-3 h-3 mr-1 text-amber-600 dark:text-amber-400" />
                            Boss Loot
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Generate a town blacksmith & magic shop inventory with ${itemCount} items for a Level ${avgLevel} party.`,
                                    "shop_inventory"
                                )
                            }
                        >
                            <Store className="w-3 h-3 mr-1 text-primary" />
                            Shop Stock
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Generate ${itemCount} useful potions, elixirs, and throwable consumables with structured healing, temp HP, or buffs.`,
                                    "potion_pack"
                                )
                            }
                        >
                            <FlaskConical className="w-3 h-3 mr-1 text-emerald-600 dark:text-emerald-400" />
                            Potions
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-7 sm:h-6 text-[11px] sm:text-[10px] px-2.5 sm:px-2 shrink-0 whitespace-nowrap bg-background hover:bg-accent border-border text-foreground"
                            disabled={isStreaming}
                            onClick={() =>
                                sendDmQuery(
                                    `Generate 3 mysterious cursed magic items with enticing unidentified shownEffect and hidden cursed trueEffect for a Level ${avgLevel} party.`,
                                    "cursed_relics"
                                )
                            }
                        >
                            <Skull className="w-3 h-3 mr-1 text-destructive" />
                            Cursed Relics
                        </Button>

                        <div className="sm:ml-auto flex items-center gap-1 text-[10px] text-muted-foreground shrink-0 pl-1">
                            <span>Qty:</span>
                            <select
                                value={itemCount}
                                onChange={(e) => setItemCount(parseInt(e.target.value, 10) || 5)}
                                className="h-7 sm:h-6 px-1.5 rounded bg-background border border-input text-foreground font-mono font-bold text-base sm:text-xs"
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
                            <div className="p-3 rounded-2xl bg-amber-500/12 border border-amber-500/30 text-amber-700 dark:text-amber-400">
                                <Bot className="w-6 h-6" />
                            </div>
                            <div className="space-y-1 max-w-sm">
                                <p className="font-display text-sm font-bold text-foreground">
                                    DM Prep Co-Pilot Ready
                                </p>
                                <p className="text-[11px] text-muted-foreground leading-relaxed">
                                    Ask any prep question directly, check encounter XP budgets against your live party, draft quests, or forge bulk engine-ready loot.
                                </p>
                            </div>
                            <div className="w-full space-y-1.5 text-left">
                                <p className="text-[10px] font-bold uppercase tracking-wider text-muted-foreground px-1">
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
                                        className="p-2.5 rounded-xl bg-card hover:bg-accent/60 border border-border hover:border-primary/40 text-left transition-colors shadow-2xs"
                                    >
                                        <div className="flex items-center gap-1.5 text-[11px] font-semibold text-foreground">
                                            <Users className="w-3.5 h-3.5 shrink-0 text-primary" />
                                            <span>Party Weaknesses</span>
                                        </div>
                                        <p className="text-[10px] text-muted-foreground mt-0.5">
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
                                        className="p-2.5 rounded-xl bg-card hover:bg-accent/60 border border-border hover:border-primary/40 text-left transition-colors shadow-2xs"
                                    >
                                        <div className="flex items-center gap-1.5 text-[11px] font-semibold text-foreground">
                                            <Swords className="w-3.5 h-3.5 shrink-0 text-destructive" />
                                            <span>Encounter Difficulty</span>
                                        </div>
                                        <p className="text-[10px] text-muted-foreground mt-0.5">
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
                                        className="p-2.5 rounded-xl bg-card hover:bg-accent/60 border border-border hover:border-primary/40 text-left transition-colors shadow-2xs"
                                    >
                                        <div className="flex items-center gap-1.5 text-[11px] font-semibold text-foreground">
                                            <ScrollText className="w-3.5 h-3.5 shrink-0 text-emerald-600 dark:text-emerald-400" />
                                            <span>Draft a Quest Card</span>
                                        </div>
                                        <p className="text-[10px] text-muted-foreground mt-0.5">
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
                                        className="p-2.5 rounded-xl bg-card hover:bg-accent/60 border border-border hover:border-primary/40 text-left transition-colors shadow-2xs"
                                    >
                                        <div className="flex items-center gap-1.5 text-[11px] font-semibold text-foreground">
                                            <Hammer className="w-3.5 h-3.5 shrink-0 text-amber-600 dark:text-amber-400" />
                                            <span>Forge Custom Loot</span>
                                        </div>
                                        <p className="text-[10px] text-muted-foreground mt-0.5">
                                            Engine-ready weapons, wands &amp; consumables
                                        </p>
                                    </button>
                                </div>
                            </div>
                        </div>
                    )}

                    <AgUiTurnList
                        turns={turns}
                        isStreaming={isStreaming}
                        streamingLabel="Thinking & running DM Prep tools..."
                        accent="amber"
                        onDismissSurface={dismissSurface}
                        onMarkSurfaceUsed={markSurfaceUsed}
                        dmPlayers={players}
                        onCommitBulkItems={onCommitBulkItems}
                        onDispatchDmQuest={onDispatchDmQuest}
                    />
                </div>

                {/* DM Prompt Bar */}
                <form
                    onSubmit={(e) => {
                        e.preventDefault();
                        sendDmQuery(input);
                    }}
                    className="p-2.5 sm:p-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] border-t border-border bg-card/80 flex items-center gap-2 shrink-0"
                >
                    <Input
                        value={input}
                        onChange={(e) => setInput(e.target.value)}
                        placeholder="Ask about party balance, encounter XP, quests, or loot..."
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
