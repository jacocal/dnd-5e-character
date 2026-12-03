"use client";

import React, { useState, useMemo } from "react";
import { Sheet, SheetContent, SheetHeader, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import {
    HelpCircle,
    Footprints,
    Swords,
    Zap,
    Shield,
    Sparkles,
    Search,
    BookOpen,
    AlertTriangle,
    Focus
} from "lucide-react";
import { cn } from "@/lib/utils";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";

const COMBAT_ACTIONS_2024 = [
    {
        name: "Attack",
        tag: "Weapon / Unarmed",
        desc: "Make a weapon attack or Unarmed Strike (including Grapple or Shove). Characters with Extra Attack can make multiple attacks."
    },
    {
        name: "Magic",
        tag: "Spell / Item",
        desc: "Cast a spell with a casting time of 1 Action, activate a magic item, or use a magical class feature."
    },
    {
        name: "Dash",
        tag: "Movement",
        desc: "Gain extra movement equal to your Speed for the current turn (after applying any speed modifiers)."
    },
    {
        name: "Disengage",
        tag: "Safe Retreat",
        desc: "Your movement doesn't provoke Opportunity Attacks for the rest of the current turn."
    },
    {
        name: "Dodge",
        tag: "Defense",
        desc: "Until your next turn, attack rolls against you have Disadvantage (if you can see the attacker) and you have Advantage on DEX saves."
    },
    {
        name: "Help",
        tag: "Teamwork",
        desc: "Assist an ally's ability check (giving Advantage) or distract an enemy within 5 ft. so the next attack roll against them has Advantage."
    },
    {
        name: "Hide",
        tag: "Stealth",
        desc: "Make a DC 15 DEX (Stealth) check while Heavily Obscured or behind Three-Quarters/Total Cover to gain the Invisible condition until spotted."
    },
    {
        name: "Ready",
        tag: "Uses Reaction",
        desc: "Choose a perceivable trigger and an action. When the trigger happens before your next turn, use your Reaction to act. Readying a spell requires Concentration."
    },
    {
        name: "Influence",
        tag: "Social (2024)",
        desc: "Urge a monster or NPC to do something via CHA (Deception, Intimidation, Performance, Persuasion) or WIS (Animal Handling)."
    },
    {
        name: "Search",
        tag: "Perception",
        desc: "Make a WIS (Insight, Medicine, Perception, or Survival) check to discern something hidden or unclear."
    },
    {
        name: "Study",
        tag: "Knowledge (2024)",
        desc: "Make an INT (Arcana, History, Investigation, Nature, or Religion) check to study clues, creatures, or magic."
    },
    {
        name: "Utilize",
        tag: "Object / Gear",
        desc: "Use a nonmagical object that requires an action (drink a potion is a Bonus Action in 2024, while Administer/use tools/open a stuck door uses Utilize)."
    }
];

export function KmpTurnCheatSheet() {
    const { state, catalog } = useKmpCharacter();
    const [tab, setTab] = useState<"turn" | "actions" | "conditions">("turn");
    const [condQuery, setCondQuery] = useState("");

    const speedFt = state?.resolvedCombatStats?.speed ?? state?.character?.speed ?? 30;
    const extraAttacks = state?.resolvedCombatStats?.extraAttacks ?? 1;
    const conditions: any[] = catalog?.conditions || [];

    const filteredConditions = useMemo(() => {
        const q = condQuery.trim().toLowerCase();
        if (!q) return conditions;
        return conditions.filter(
            (c: any) =>
                (c.name || "").toLowerCase().includes(q) ||
                (c.description || "").toLowerCase().includes(q)
        );
    }, [conditions, condQuery]);

    return (
        <Sheet>
            <SheetTrigger asChild>
                <Button
                    variant="outline"
                    size="sm"
                    className="h-8 px-2 sm:px-2.5 gap-1.5 text-xs"
                    title="New-Player Turn Cheat Sheet & 2024 Conditions Glossary"
                >
                    <HelpCircle size={14} className="text-sky-500 shrink-0" />
                    <span className="hidden xl:inline">Rules</span>
                </Button>
            </SheetTrigger>

            <SheetContent
                side="right"
                className="w-full sm:max-w-md bg-slate-950 border-slate-800 text-slate-100 flex flex-col p-0"
            >
                <SheetHeader className="p-3 sm:p-4 pb-2.5 border-b border-slate-800 bg-slate-900/70 space-y-0 text-left">
                    <div className="flex items-center gap-2 pr-8">
                        <div className="p-1.5 rounded-lg bg-sky-500/20 border border-sky-500/30 text-sky-400 shrink-0">
                            <BookOpen className="w-4 h-4" />
                        </div>
                        <div className="min-w-0">
                            <SheetTitle className="text-sm font-bold text-white flex items-center gap-1.5">
                                <span>5e (2024) Turn Cheat Sheet</span>
                                <Badge variant="outline" className="hidden sm:inline-flex text-[9px] border-sky-500/40 text-sky-300">
                                    Instant Reference
                                </Badge>
                            </SheetTitle>
                            <p className="hidden sm:block text-[11px] text-slate-400">
                                Quick tabletop reference — zero waiting, always up to date
                            </p>
                        </div>
                    </div>

                    <div className="grid grid-cols-3 gap-1 pt-2.5">
                        {[
                            { id: "turn" as const, label: "My Turn" },
                            { id: "actions" as const, label: "12 Actions" },
                            { id: "conditions" as const, label: `Conditions (${conditions.length})` }
                        ].map((t) => (
                            <button
                                key={t.id}
                                type="button"
                                onClick={() => setTab(t.id)}
                                className={cn(
                                    "py-1.5 px-2 rounded-lg text-[11px] font-bold transition-colors",
                                    tab === t.id
                                        ? "bg-sky-600 text-white shadow-sm"
                                        : "bg-slate-900 text-slate-400 hover:text-slate-200 border border-slate-800"
                                )}
                            >
                                {t.label}
                            </button>
                        ))}
                    </div>
                </SheetHeader>

                <div className="flex-1 min-h-0 overflow-y-auto p-3 sm:p-4 pb-[max(1rem,env(safe-area-inset-bottom))] space-y-3 text-xs">
                    {tab === "turn" && (
                        <>
                            <div className="p-3 rounded-xl bg-slate-900/90 border border-slate-800 space-y-2.5">
                                <div className="text-[10px] font-bold uppercase tracking-wider text-sky-400">
                                    Every Combat Turn You Get
                                </div>

                                <div className="space-y-2">
                                    <div className="flex items-start gap-2.5 p-2 rounded-lg bg-slate-950/70 border border-slate-800/80">
                                        <Footprints className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
                                        <div>
                                            <div className="font-bold text-white">
                                                Movement — up to <span className="text-emerald-300 font-mono">{speedFt} ft.</span>
                                            </div>
                                            <p className="text-[11px] text-slate-400 mt-0.5">
                                                Split before/after your Action. Difficult terrain costs 2 ft. per 1 ft. Standing up from Prone costs half your Speed ({Math.floor(speedFt / 2)} ft.).
                                            </p>
                                        </div>
                                    </div>

                                    <div className="flex items-start gap-2.5 p-2 rounded-lg bg-slate-950/70 border border-slate-800/80">
                                        <Swords className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
                                        <div>
                                            <div className="font-bold text-white">
                                                1 Action{extraAttacks > 1 ? ` (${extraAttacks} Attacks on Attack Action)` : ""}
                                            </div>
                                            <p className="text-[11px] text-slate-400 mt-0.5">
                                                Attack, cast a 1-Action Spell, Dash, Disengage, Dodge, Help, Hide, Ready, or Utilize an item.
                                            </p>
                                        </div>
                                    </div>

                                    <div className="flex items-start gap-2.5 p-2 rounded-lg bg-slate-950/70 border border-slate-800/80">
                                        <Zap className="w-4 h-4 text-purple-400 shrink-0 mt-0.5" />
                                        <div>
                                            <div className="font-bold text-white">1 Bonus Action (if available)</div>
                                            <p className="text-[11px] text-slate-400 mt-0.5">
                                                Only when a spell, class feature, Light off-hand weapon, or Drinking a Potion (2024 rule!) says &ldquo;Bonus Action.&rdquo;
                                            </p>
                                        </div>
                                    </div>

                                    <div className="flex items-start gap-2.5 p-2 rounded-lg bg-slate-950/70 border border-slate-800/80">
                                        <Shield className="w-4 h-4 text-sky-400 shrink-0 mt-0.5" />
                                        <div>
                                            <div className="font-bold text-white">1 Reaction per Round</div>
                                            <p className="text-[11px] text-slate-400 mt-0.5">
                                                Triggers off-turn — e.g. Opportunity Attack when an enemy leaves your reach, or casting <em>Shield</em> / <em>Counterspell</em>. Refreshes at the start of your next turn.
                                            </p>
                                        </div>
                                    </div>

                                    <div className="flex items-start gap-2.5 p-2 rounded-lg bg-slate-950/70 border border-slate-800/80">
                                        <Sparkles className="w-4 h-4 text-indigo-400 shrink-0 mt-0.5" />
                                        <div>
                                            <div className="font-bold text-white">1 Free Object Interaction</div>
                                            <p className="text-[11px] text-slate-400 mt-0.5">
                                                Open an unlocked door, pick up a dropped weapon, or speak a brief sentence during your turn.
                                            </p>
                                        </div>
                                    </div>
                                </div>
                            </div>

                            <div className="p-3 rounded-xl bg-purple-950/25 border border-purple-500/30 space-y-1.5">
                                <div className="font-bold text-purple-300 flex items-center gap-1.5">
                                    <Focus className="w-3.5 h-3.5" />
                                    Concentration Reminder
                                </div>
                                <ul className="list-disc pl-4 space-y-1 text-[11px] text-slate-300">
                                    <li>You can concentrate on <strong>only 1 spell</strong> at a time; casting another Concentration spell immediately ends the first.</li>
                                    <li>Taking damage triggers a <strong>CON Save</strong>: DC = <strong>10 or half the damage</strong> (whichever is higher, max DC 30 in 2024).</li>
                                    <li>You can drop Concentration at any time (no action required).</li>
                                </ul>
                            </div>

                            <div className="p-3 rounded-xl bg-amber-950/25 border border-amber-500/30 space-y-1.5">
                                <div className="font-bold text-amber-300 flex items-center gap-1.5">
                                    <AlertTriangle className="w-3.5 h-3.5" />
                                    Quick Combat Reminders (2024)
                                </div>
                                <ul className="list-disc pl-4 space-y-1 text-[11px] text-slate-300">
                                    <li><strong>Advantage / Disadvantage:</strong> Roll 2d20, take higher / lower. Any mix cancels to a normal 1d20 roll.</li>
                                    <li><strong>Critical Hit (Nat 20 on Attack):</strong> Always hits and doubles all damage dice (not flat modifiers).</li>
                                    <li><strong>Spell Slot Rule (2024):</strong> Only 1 spell cast using a <em>spell slot</em> per turn (Cantrips &amp; free casts can still pair with a Bonus Action slotted spell!).</li>
                                    <li><strong>Cover:</strong> Half Cover = +2 AC &amp; DEX saves • Three-Quarters = +5 AC &amp; DEX saves.</li>
                                </ul>
                            </div>
                        </>
                    )}

                    {tab === "actions" && (
                        <div className="space-y-2">
                            {COMBAT_ACTIONS_2024.map((act) => (
                                <div
                                    key={act.name}
                                    className="p-2.5 rounded-xl bg-slate-900/90 border border-slate-800 space-y-1"
                                >
                                    <div className="flex items-center justify-between gap-2">
                                        <span className="font-bold text-white text-xs">{act.name}</span>
                                        <Badge variant="outline" className="text-[9px] h-4 px-1.5 border-slate-700 text-slate-300">
                                            {act.tag}
                                        </Badge>
                                    </div>
                                    <p className="text-[11px] text-slate-300 leading-relaxed">{act.desc}</p>
                                </div>
                            ))}
                        </div>
                    )}

                    {tab === "conditions" && (
                        <div className="space-y-2.5">
                            <div className="relative">
                                <Search className="w-3.5 h-3.5 text-slate-400 absolute left-2.5 top-1/2 -translate-y-1/2" />
                                <Input
                                    value={condQuery}
                                    onChange={(e) => setCondQuery(e.target.value)}
                                    placeholder="Filter conditions (e.g. Grappled, Prone, Restrained)..."
                                    className="pl-8 h-9 sm:h-8 bg-slate-900 border-slate-700 text-base sm:text-xs text-slate-100"
                                />
                            </div>
                            {filteredConditions.length === 0 ? (
                                <p className="text-center text-slate-400 py-6 text-xs">
                                    No conditions matching &ldquo;{condQuery}&rdquo;.
                                </p>
                            ) : (
                                filteredConditions.map((c: any) => (
                                    <div
                                        key={c.id}
                                        className="p-2.5 rounded-xl bg-slate-900/90 border border-slate-800 space-y-1"
                                    >
                                        <div className="font-bold text-amber-300 text-xs">{c.name}</div>
                                        <p className="text-[11px] text-slate-300 leading-relaxed whitespace-pre-line">
                                            {c.description}
                                        </p>
                                    </div>
                                ))
                            )}
                        </div>
                    )}
                </div>
            </SheetContent>
        </Sheet>
    );
}
