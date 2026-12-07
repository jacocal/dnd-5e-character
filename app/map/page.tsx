"use client";

import React, { useEffect, useState, Suspense } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { BattleMapCanvas } from "@/components/map/BattleMapCanvas";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Separator } from "@/components/ui/separator";
import { ArrowLeft, Heart, Shield, Users } from "lucide-react";

interface MapCharacterContext {
    name: string;
    hpCurrent: number;
    hpMax: number;
    tempHp: number;
    ac: number;
    actions: any[];
}

function BattleMapPageContent() {
    const searchParams = useSearchParams();
    const queryCharId = searchParams.get("characterId");
    const parsedQueryCharId = queryCharId ? parseInt(queryCharId, 10) : NaN;
    const [storedCharId, setStoredCharId] = useState<number | undefined>(() => {
        if (typeof window === "undefined") return undefined;
        const saved = window.localStorage.getItem("dnd_battlemap_char_id");
        const parsed = saved ? parseInt(saved, 10) : NaN;
        return !isNaN(parsed) ? parsed : undefined;
    });
    const [charCtx, setCharCtx] = useState<MapCharacterContext | null>(null);
    const [archivedNoticeName, setArchivedNoticeName] = useState<string | null>(null);

    const activeCharId = !isNaN(parsedQueryCharId) ? parsedQueryCharId : storedCharId;

    useEffect(() => {
        if (!isNaN(parsedQueryCharId) && typeof window !== "undefined") {
            window.localStorage.setItem("dnd_battlemap_char_id", String(parsedQueryCharId));
        }
    }, [parsedQueryCharId]);

    useEffect(() => {
        if (!activeCharId) return;
        let cancelled = false;
        fetch(`/api/engine/characters/${activeCharId}`, { cache: "no-store" })
            .then((res) => (res.ok ? res.json() : null))
            .then((sheet) => {
                if (cancelled || !sheet?.character) return;
                if (sheet.character.isArchived) {
                    setCharCtx(null);
                    setArchivedNoticeName(sheet.character.name || `Character #${activeCharId}`);
                    setStoredCharId(undefined);
                    if (typeof window !== "undefined") {
                        window.localStorage.removeItem("dnd_battlemap_char_id");
                    }
                    return;
                }
                setArchivedNoticeName(null);
                setCharCtx({
                    name: sheet.character.name || `Character #${activeCharId}`,
                    hpCurrent: sheet.character.hpCurrent ?? 0,
                    hpMax: sheet.character.hpMax ?? 10,
                    tempHp: sheet.character.tempHp ?? 0,
                    ac: sheet.combatStats?.armorClass ?? sheet.character.armorClass ?? 10,
                    actions: Array.isArray(sheet.actions) ? sheet.actions : []
                });
            })
            .catch(() => {
                // Non-fatal: canvas still works without character actions
            });
        return () => {
            cancelled = true;
        };
    }, [activeCharId]);

    const effectiveMapCharId = archivedNoticeName ? undefined : activeCharId;

    return (
        <div className="min-h-screen bg-slate-950 text-slate-100 flex flex-col p-3 sm:p-4 gap-3">
            <header className="flex items-center justify-between gap-3 flex-wrap rounded-2xl bg-slate-900/90 border border-slate-800 px-3.5 py-2.5">
                <div className="flex items-center gap-2.5 flex-wrap min-w-0">
                    {activeCharId ? (
                        <Link href={`/character/${activeCharId}`}>
                            <Button
                                size="sm"
                                className="h-8 gap-1.5 text-xs font-semibold bg-indigo-600 hover:bg-indigo-500 text-white"
                            >
                                <ArrowLeft className="w-3.5 h-3.5" />
                                {charCtx ? `Back to ${charCtx.name}'s Sheet` : `Back to Sheet (#${activeCharId})`}
                            </Button>
                        </Link>
                    ) : (
                        <Link href="/">
                            <Button
                                variant="outline"
                                size="sm"
                                className="h-8 gap-1.5 text-xs border-slate-700 bg-slate-900 text-slate-200 hover:bg-slate-800"
                            >
                                <ArrowLeft className="w-3.5 h-3.5" />
                                Party Roster
                            </Button>
                        </Link>
                    )}

                    {charCtx && (
                        <>
                            <Separator orientation="vertical" className="h-5 bg-slate-700 hidden sm:block" />
                            <div className="flex items-center gap-2 text-xs font-mono tabular-nums">
                                <span className="font-sans font-semibold text-white">{charCtx.name}</span>
                                <Badge
                                    variant="outline"
                                    className="gap-1 border-slate-700 bg-slate-950/70 text-slate-200 font-mono text-[11px]"
                                >
                                    <Heart className="w-3 h-3 text-rose-400 fill-rose-400/20" />
                                    {charCtx.hpCurrent}/{charCtx.hpMax}
                                    {charCtx.tempHp > 0 && (
                                        <span className="text-sky-400">+{charCtx.tempHp}</span>
                                    )}
                                </Badge>
                                <Badge
                                    variant="outline"
                                    className="gap-1 border-slate-700 bg-slate-950/70 text-slate-200 font-mono text-[11px]"
                                >
                                    <Shield className="w-3 h-3 text-indigo-400" />
                                    AC {charCtx.ac}
                                </Badge>
                            </div>
                        </>
                    )}
                </div>

                <div className="flex items-center gap-2 shrink-0">
                    {activeCharId && (
                        <Link href="/">
                            <Button
                                variant="ghost"
                                size="sm"
                                className="h-8 gap-1.5 text-xs text-slate-400 hover:text-white hover:bg-slate-800"
                            >
                                <Users className="w-3.5 h-3.5" />
                                <span className="hidden sm:inline">Roster</span>
                            </Button>
                        </Link>
                    )}
                    <Link href="/dm">
                        <Button
                            variant="outline"
                            size="sm"
                            className="h-8 gap-1.5 text-xs border-amber-500/40 bg-amber-950/30 text-amber-300 hover:bg-amber-950/60"
                        >
                            <Shield className="w-3.5 h-3.5" />
                            DM Center
                        </Button>
                    </Link>
                </div>
            </header>

            {archivedNoticeName && (
                <div className="px-3.5 py-2 rounded-xl bg-amber-500/15 border border-amber-500/40 text-amber-200 text-xs flex items-center justify-between gap-2 flex-wrap">
                    <span>
                        <strong>{archivedNoticeName}</strong> is archived and cannot join the Battle Map. Restore them from the Party Roster to re-enable.
                    </span>
                    <Link href="/" className="font-semibold underline text-amber-300 hover:text-amber-100 shrink-0">
                        Go to Party Roster →
                    </Link>
                </div>
            )}

            <BattleMapCanvas
                role="player"
                allowRoleSwitch={true}
                characterId={effectiveMapCharId}
                characterName={charCtx?.name}
                characterActions={charCtx?.actions || []}
                className="flex-1"
            />
        </div>
    );
}

export default function StandaloneBattleMapPage() {
    return (
        <Suspense
            fallback={
                <div className="min-h-screen bg-slate-950 text-slate-300 flex items-center justify-center text-xs">
                    Loading Battle Map...
                </div>
            }
        >
            <BattleMapPageContent />
        </Suspense>
    );
}
