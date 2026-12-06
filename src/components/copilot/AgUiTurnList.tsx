"use client";

import React from "react";
import { Loader2, Wrench, X } from "lucide-react";
import { A2UiRenderer, A2UiSurfacePayload } from "@/components/a2ui/A2UiRenderer";
import { CoPilotMarkdown, CoPilotEntityHints } from "./CoPilotMarkdown";
import { AgUiChatTurn } from "./useAgUiChat";

interface AgUiTurnListProps {
    turns: AgUiChatTurn[];
    isStreaming: boolean;
    streamingLabel?: string;
    accent?: "primary" | "indigo" | "amber";
    entities?: CoPilotEntityHints;
    onDismissSurface: (turnId: string, surfaceId: string) => void;
    onMarkSurfaceUsed: (turnId: string, surfaceId: string) => void;
    // Player A2UI callbacks
    onOpenRollComposer?: (req: any) => void;
    onQuickSimulatedRoll?: (req: any) => void;
    onLearnAndPrepareSpell?: (spellId: string) => void;
    onAddQuestObjective?: (questId: number, description: string) => void;
    onAddQuestLog?: (questId: number, content: string) => void;
    onCreateExtractedQuest?: (questData: any) => void;
    // DM A2UI callbacks
    dmPlayers?: Array<{ id: number; name: string; classSummary?: string }>;
    onCommitBulkItems?: (
        items: any[],
        assignToCharacterIds: number[],
        isIdentified?: boolean
    ) => Promise<{ createdCount: number; assignedCount: number } | void>;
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

export function AgUiTurnList({
    turns,
    isStreaming,
    streamingLabel = "Co-Pilot is thinking...",
    accent = "indigo",
    entities,
    onDismissSurface,
    onMarkSurfaceUsed,
    onOpenRollComposer,
    onQuickSimulatedRoll,
    onLearnAndPrepareSpell,
    onAddQuestObjective,
    onAddQuestLog,
    onCreateExtractedQuest,
    dmPlayers,
    onCommitBulkItems,
    onDispatchDmQuest
}: AgUiTurnListProps) {
    const userBubbleBg =
        accent === "amber"
            ? "bg-amber-600 text-white"
            : "bg-primary text-primary-foreground";
    const wrenchColor =
        accent === "amber" ? "text-amber-600 dark:text-amber-400" : "text-primary";
    const streamColor =
        accent === "amber" ? "text-amber-700 dark:text-amber-400" : "text-primary";

    return (
        <>
            {turns.map((turn) => (
                <div key={turn.id} className="space-y-2.5">
                    {turn.role === "user" ? (
                        <div className="flex justify-end">
                            <div
                                className={`max-w-[88%] sm:max-w-[85%] rounded-2xl rounded-tr-sm px-3.5 py-2 ${userBubbleBg} text-xs shadow-xs`}
                            >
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
                                            className="inline-flex items-center gap-1 text-[10px] px-2 py-0.5 rounded-full bg-muted border border-border text-muted-foreground font-mono"
                                        >
                                            <Wrench className={`w-2.5 h-2.5 ${wrenchColor}`} />
                                            {tc}()
                                        </span>
                                    ))}
                                </div>
                            )}

                            {/* Model Answer FIRST (Rich Markdown + D&D Entity Pills) */}
                            {turn.content && (
                                <div className="rounded-2xl rounded-tl-sm p-3.5 bg-card border border-border text-card-foreground shadow-xs">
                                    <CoPilotMarkdown content={turn.content} entities={entities} />
                                </div>
                            )}

                            {/* Interactive A2UI Helper Cards UNDERNEATH (Dismissible, auto-cleared if unused on next turn) */}
                            {turn.surfaces && turn.surfaces.length > 0 && (
                                <div className="space-y-2.5">
                                    {turn.surfaces.map((surface: A2UiSurfacePayload) => (
                                        <div key={surface.surfaceId} className="relative">
                                            <button
                                                type="button"
                                                onClick={() => onDismissSurface(turn.id, surface.surfaceId)}
                                                title="Dismiss card"
                                                className="absolute top-2 right-2 z-10 p-1 rounded-md bg-card/90 border border-border text-muted-foreground hover:text-foreground hover:bg-accent transition-colors"
                                            >
                                                <X className="w-3 h-3" />
                                            </button>
                                            <A2UiRenderer
                                                surface={surface}
                                                dmPlayers={dmPlayers}
                                                onOpenRollComposer={
                                                    onOpenRollComposer
                                                        ? (req) => {
                                                              onMarkSurfaceUsed(turn.id, surface.surfaceId);
                                                              onOpenRollComposer(req);
                                                          }
                                                        : undefined
                                                }
                                                onQuickSimulatedRoll={
                                                    onQuickSimulatedRoll
                                                        ? (req) => {
                                                              onMarkSurfaceUsed(turn.id, surface.surfaceId);
                                                              onQuickSimulatedRoll(req);
                                                          }
                                                        : undefined
                                                }
                                                onLearnAndPrepareSpell={
                                                    onLearnAndPrepareSpell
                                                        ? (spId) => {
                                                              onMarkSurfaceUsed(turn.id, surface.surfaceId);
                                                              onLearnAndPrepareSpell(spId);
                                                          }
                                                        : undefined
                                                }
                                                onAddQuestObjective={
                                                    onAddQuestObjective
                                                        ? (qId, desc) => {
                                                              onMarkSurfaceUsed(turn.id, surface.surfaceId);
                                                              onAddQuestObjective(qId, desc);
                                                          }
                                                        : undefined
                                                }
                                                onAddQuestLog={
                                                    onAddQuestLog
                                                        ? (qId, content) => {
                                                              onMarkSurfaceUsed(turn.id, surface.surfaceId);
                                                              onAddQuestLog(qId, content);
                                                          }
                                                        : undefined
                                                }
                                                onCreateExtractedQuest={
                                                    onCreateExtractedQuest
                                                        ? (qData) => {
                                                              onMarkSurfaceUsed(turn.id, surface.surfaceId);
                                                              onCreateExtractedQuest(qData);
                                                          }
                                                        : undefined
                                                }
                                                onCommitBulkItems={
                                                    onCommitBulkItems
                                                        ? async (items, ids, isId) => {
                                                              onMarkSurfaceUsed(turn.id, surface.surfaceId);
                                                              return onCommitBulkItems(items, ids, isId);
                                                          }
                                                        : undefined
                                                }
                                                onDispatchDmQuest={
                                                    onDispatchDmQuest
                                                        ? async (targetIds, questData) => {
                                                              onMarkSurfaceUsed(turn.id, surface.surfaceId);
                                                              await onDispatchDmQuest(targetIds, questData);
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
                <div className={`flex items-center gap-2 text-xs ${streamColor} animate-pulse`}>
                    <Loader2 className="w-3.5 h-3.5 animate-spin" />
                    <span>{streamingLabel}</span>
                </div>
            )}
        </>
    );
}
