"use client";

import React, { useMemo, useState, useEffect } from "react";
import { useKmpCharacter } from "./KmpCharacterProvider";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
    Select,
    SelectContent,
    SelectGroup,
    SelectItem,
    SelectLabel,
    SelectTrigger,
    SelectValue
} from "@/components/ui/select";
import {
    PawPrint,
    Dices,
    Minus,
    Plus,
    Shield,
    Footprints,
    Eye,
    Sparkles,
    RotateCcw,
    Pencil,
    Check,
    X,
    MapPin,
    Heart
} from "lucide-react";

const ABILITIES = [
    { key: "str", label: "STR" },
    { key: "dex", label: "DEX" },
    { key: "con", label: "CON" },
    { key: "int", label: "INT" },
    { key: "wis", label: "WIS" },
    { key: "cha", label: "CHA" }
] as const;

const STEED_VARIANTS = [
    { id: "celestial", label: "Celestial", hint: "Radiant • Healing Touch" },
    { id: "fey", label: "Fey", hint: "Psychic • Fey Step 60ft" },
    { id: "fiend", label: "Fiend", hint: "Necrotic • Fell Glare" }
];

function abilityMod(score: number): number {
    return Math.floor((score - 10) / 2);
}

function fmtMod(mod: number): string {
    return mod >= 0 ? `+${mod}` : `${mod}`;
}

export function KmpCompanionPanel() {
    const { state, viewModel, openRollComposer } = useKmpCharacter();
    const availableCompanions: any[] = state?.availableCompanions || [];
    const activeCompanion: any | null = state?.activeCompanion || null;
    const companionHp: number = state?.companionHpCurrent ?? 0;
    const trackedResources: any[] = state?.resolvedResources || [];

    const [spendWildShapeCharge, setSpendWildShapeCharge] = useState(true);
    const [editingName, setEditingName] = useState(false);
    const [nameDraft, setNameDraft] = useState("");
    const [rollMode, setRollMode] = useState<"check" | "save">("save");

    useEffect(() => {
        setNameDraft(activeCompanion?.customName || "");
        setEditingName(false);
    }, [activeCompanion?.id, activeCompanion?.customName]);

    const groupedCompanions = useMemo(() => {
        const groups = new Map<string, any[]>();
        for (const c of availableCompanions) {
            const cat = c.category || "Companions";
            if (!groups.has(cat)) groups.set(cat, []);
            groups.get(cat)!.push(c);
        }
        return Array.from(groups.entries());
    }, [availableCompanions]);

    const wildShapeResource = useMemo(
        () =>
            trackedResources.find(
                (r: any) =>
                    r?.resource?.id?.toLowerCase() === "wild-shape" ||
                    r?.resource?.name?.toLowerCase().includes("wild shape")
            ),
        [trackedResources]
    );

    if (availableCompanions.length === 0) return null;

    const isWildShape = Boolean(activeCompanion?.isWildShape);
    const isStarryForm = Boolean(activeCompanion?.id?.startsWith("starry-"));
    const isSpectralUtility = !isWildShape && !isStarryForm && (activeCompanion?.maxHp ?? 0) <= 0;
    const isMageHand = activeCompanion?.id === "conjured-mage-hand";
    const isFindSteed = activeCompanion?.id === "steed-otherworldly";
    const isUpcastable = Boolean(
        isFindSteed ||
        activeCompanion?.id?.startsWith("spirit-") ||
        activeCompanion?.id === "conjured-spiritual-weapon" ||
        activeCompanion?.id === "conjured-flaming-sphere" ||
        activeCompanion?.id === "conjured-bigbys-hand"
    );
    const minUpcastSlot = activeCompanion?.id === "conjured-bigbys-hand" ? 5 : 2;
    const hasRollableAttack = Boolean(activeCompanion?.damageDice && activeCompanion.damageDice.trim().length > 0);
    const displayName = activeCompanion?.customName || activeCompanion?.name || "";
    const traits: string[] = Array.isArray(activeCompanion?.traits) ? activeCompanion.traits : [];
    const primalBondBonus: number = activeCompanion?.primalBondBonus || 0;

    const handleSelectCompanion = (val: string) => {
        if (val === "none") {
            viewModel?.setCompanionForm(null);
            return;
        }
        const chosen = availableCompanions.find((c) => c.id === val);
        viewModel?.setCompanionForm(val, {
            variant: chosen?.variant ?? undefined,
            upcastLevel: chosen?.upcastLevel ?? undefined,
            spendCharge: (chosen?.isWildShape || chosen?.id?.startsWith("starry-")) ? spendWildShapeCharge : false
        });
    };

    const handleSaveName = () => {
        viewModel?.renameCompanion(nameDraft.trim() || null);
        setEditingName(false);
    };

    return (
        <div className="p-4 rounded-xl border border-emerald-500/30 bg-emerald-50/20 dark:bg-emerald-950/15 space-y-3">
            {/* Header & Form Selector */}
            <div className="flex items-center justify-between gap-2 flex-wrap">
                <div className="flex items-center gap-2">
                    <PawPrint className="w-4 h-4 text-emerald-500 shrink-0" />
                    <div>
                        <h4 className="text-xs font-bold uppercase text-emerald-700 dark:text-emerald-300">
                            Wild Shape, Familiar, Steed &amp; Companions
                        </h4>
                        <p className="text-[10px] text-slate-500 dark:text-slate-400">
                            2024 statblocks, rollable checks &amp; saves, and automatic live Battle Map token sync
                        </p>
                    </div>
                </div>

                <div className="flex items-center gap-2 w-full sm:w-auto flex-wrap">
                    {wildShapeResource && (
                        <label className="inline-flex items-center gap-1.5 text-[10px] font-medium text-emerald-700 dark:text-emerald-300 bg-emerald-500/10 border border-emerald-500/25 rounded-md px-2 py-1 cursor-pointer select-none">
                            <input
                                type="checkbox"
                                checked={spendWildShapeCharge}
                                onChange={(e) => setSpendWildShapeCharge(e.target.checked)}
                                className="accent-emerald-500 rounded"
                            />
                            Spend Wild Shape ({Math.max(0, wildShapeResource.max - wildShapeResource.used)}/{wildShapeResource.max})
                        </label>
                    )}

                    <Select
                        value={activeCompanion?.id || "none"}
                        onValueChange={handleSelectCompanion}
                    >
                        <SelectTrigger className="h-8 text-xs w-full sm:w-64 bg-white dark:bg-slate-900">
                            <SelectValue placeholder="Select Wild Shape / Companion..." />
                        </SelectTrigger>
                        <SelectContent>
                            <SelectItem value="none">No Active Form / Companion</SelectItem>
                            {groupedCompanions.map(([category, items]) => (
                                <SelectGroup key={category}>
                                    <SelectLabel className="text-[10px] uppercase tracking-wider text-emerald-600 dark:text-emerald-400">
                                        {category}
                                    </SelectLabel>
                                    {items.map((c: any) => (
                                        <SelectItem key={c.id} value={c.id}>
                                            {c.name}
                                            {c.challengeRating ? ` [CR ${c.challengeRating}]` : ""}
                                            {c.id?.startsWith("starry-")
                                                ? " — Starry Form"
                                                : c.maxHp <= 0 && !c.isWildShape
                                                ? " — Spectral Utility"
                                                : ` — AC ${c.armorClass}${c.isWildShape ? ` • +${c.tempHpGrant} THP` : ` • ${c.maxHp} HP`}`}
                                        </SelectItem>
                                    ))}
                                </SelectGroup>
                            ))}
                        </SelectContent>
                    </Select>
                </div>
            </div>

            {/* Active Companion / Wild Shape Mini-Statblock */}
            {activeCompanion && (
                <div className="p-3.5 rounded-lg bg-white dark:bg-slate-900 border border-emerald-500/35 space-y-3 shadow-sm">
                    {/* Title Row + Rename / HP / Revert */}
                    <div className="flex items-start justify-between gap-3 flex-wrap">
                        <div className="space-y-1 min-w-0">
                            <div className="flex items-center gap-2 flex-wrap">
                                {!editingName ? (
                                    <>
                                        <span className="font-bold text-sm text-slate-900 dark:text-white">
                                            {displayName}
                                        </span>
                                        {!isWildShape && !isStarryForm && (
                                            <button
                                                type="button"
                                                onClick={() => setEditingName(true)}
                                                title="Give your companion a custom name"
                                                className="text-slate-400 hover:text-emerald-500 transition-colors"
                                            >
                                                <Pencil className="w-3 h-3" />
                                            </button>
                                        )}
                                    </>
                                ) : (
                                    <div className="flex items-center gap-1">
                                        <Input
                                            value={nameDraft}
                                            onChange={(e) => setNameDraft(e.target.value)}
                                            onKeyDown={(e) => {
                                                if (e.key === "Enter") handleSaveName();
                                                if (e.key === "Escape") setEditingName(false);
                                            }}
                                            placeholder={activeCompanion.name}
                                            className="h-7 text-xs w-44"
                                            autoFocus
                                        />
                                        <Button size="sm" variant="ghost" className="h-7 w-7 p-0 text-emerald-500" onClick={handleSaveName}>
                                            <Check className="w-3.5 h-3.5" />
                                        </Button>
                                        <Button size="sm" variant="ghost" className="h-7 w-7 p-0 text-slate-400" onClick={() => setEditingName(false)}>
                                            <X className="w-3.5 h-3.5" />
                                        </Button>
                                    </div>
                                )}

                                <Badge variant="outline" className="text-[9px] border-emerald-500/40 text-emerald-600 dark:text-emerald-400">
                                    {activeCompanion.category}
                                </Badge>
                                {activeCompanion.challengeRating && (
                                    <Badge variant="outline" className="text-[9px] border-amber-500/40 text-amber-600 dark:text-amber-400 font-mono">
                                        CR {activeCompanion.challengeRating}
                                    </Badge>
                                )}
                                <Badge variant="outline" className="text-[9px] border-sky-500/40 text-sky-600 dark:text-sky-400 gap-1">
                                    <MapPin className="w-2.5 h-2.5" />
                                    {isWildShape
                                        ? `Map Token Morphed (${activeCompanion.sizeCategory})`
                                        : isStarryForm
                                        ? "Self-Transformation (No Separate Token)"
                                        : `Map Token Synced (${activeCompanion.sizeCategory})`}
                                </Badge>
                            </div>

                            {activeCompanion.customName && (
                                <div className="text-[10px] text-slate-400">
                                    Form: {activeCompanion.name}
                                </div>
                            )}

                            <div className="flex items-center gap-3 text-[11px] text-slate-600 dark:text-slate-300 font-mono flex-wrap">
                                {!isSpectralUtility && !isStarryForm && activeCompanion.armorClass > 0 && (
                                    <span className="inline-flex items-center gap-1">
                                        <Shield className="w-3 h-3 text-sky-500" />
                                        AC {activeCompanion.armorClass}
                                    </span>
                                )}
                                <span className="inline-flex items-center gap-1">
                                    <Footprints className="w-3 h-3 text-emerald-500" />
                                    {activeCompanion.speed}
                                </span>
                                <span className="inline-flex items-center gap-1">
                                    <Eye className="w-3 h-3 text-purple-400" />
                                    {activeCompanion.senses || "Normal"}
                                </span>
                            </div>
                        </div>

                        {/* Right Controls: Wild Shape Revert, Starry Form, Spectral Dismiss, OR Companion HP Controls */}
                        {isWildShape ? (
                            <div className="flex items-center gap-2 flex-wrap">
                                <div className="px-2.5 py-1 rounded-md bg-emerald-500/10 border border-emerald-500/30 text-[11px] font-mono font-bold text-emerald-700 dark:text-emerald-300">
                                    Temp HP: {state?.character?.tempHp ?? 0} (+{activeCompanion.tempHpGrant} grant)
                                </div>
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-7 text-xs gap-1 border-amber-500/40 text-amber-600 dark:text-amber-300 hover:bg-amber-500/10"
                                    onClick={() => viewModel?.setCompanionForm(null)}
                                >
                                    <RotateCcw className="w-3 h-3" />
                                    Revert Form
                                </Button>
                            </div>
                        ) : isStarryForm ? (
                            <div className="flex items-center gap-2 flex-wrap">
                                <div className="px-2.5 py-1 rounded-md bg-indigo-500/10 border border-indigo-500/30 text-[11px] font-mono font-bold text-indigo-700 dark:text-indigo-300">
                                    ✨ Constellation Active (10 min)
                                </div>
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-7 text-xs gap-1 border-amber-500/40 text-amber-600 dark:text-amber-300 hover:bg-amber-500/10"
                                    onClick={() => viewModel?.setCompanionForm(null)}
                                >
                                    <RotateCcw className="w-3 h-3" />
                                    End Starry Form
                                </Button>
                            </div>
                        ) : isSpectralUtility ? (
                            <div className="flex items-center gap-2 flex-wrap">
                                <div className="px-2.5 py-1 rounded-md bg-purple-500/10 border border-purple-500/30 text-[11px] font-mono font-bold text-purple-700 dark:text-purple-300">
                                    ✨ Spectral Effect • Invulnerable
                                </div>
                                <Button
                                    size="sm"
                                    variant="ghost"
                                    className="h-7 px-2 text-[10px] text-slate-400 hover:text-red-400"
                                    onClick={() => viewModel?.setCompanionForm(null)}
                                >
                                    Dismiss
                                </Button>
                            </div>
                        ) : (
                            <div className="flex items-center gap-1 flex-wrap">
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-7 px-2 text-xs text-red-500"
                                    onClick={() => viewModel?.updateCompanionHp(-5)}
                                >
                                    -5
                                </Button>
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-7 w-7 p-0 text-red-500"
                                    onClick={() => viewModel?.updateCompanionHp(-1)}
                                >
                                    <Minus className="w-3 h-3" />
                                </Button>
                                <div className="px-2.5 py-1 rounded bg-emerald-500/10 border border-emerald-500/30 font-mono font-bold text-xs text-emerald-700 dark:text-emerald-300 inline-flex items-center gap-1">
                                    <Heart className="w-3 h-3 text-emerald-500" />
                                    {companionHp} / {activeCompanion.maxHp}
                                </div>
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-7 w-7 p-0 text-emerald-500"
                                    onClick={() => viewModel?.updateCompanionHp(1)}
                                >
                                    <Plus className="w-3 h-3" />
                                </Button>
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-7 px-2 text-xs text-emerald-500"
                                    onClick={() => viewModel?.updateCompanionHp(5)}
                                >
                                    +5
                                </Button>
                                {companionHp < activeCompanion.maxHp && (
                                    <Button
                                        size="sm"
                                        variant="ghost"
                                        className="h-7 px-2 text-[10px] text-emerald-600 dark:text-emerald-400"
                                        onClick={() => viewModel?.updateCompanionHp(activeCompanion.maxHp - companionHp)}
                                    >
                                        Full
                                    </Button>
                                )}
                                <Button
                                    size="sm"
                                    variant="ghost"
                                    className="h-7 px-2 text-[10px] text-slate-400 hover:text-red-400"
                                    onClick={() => viewModel?.setCompanionForm(null)}
                                >
                                    Dismiss
                                </Button>
                            </div>
                        )}
                    </div>

                    {/* Find Steed Variant & Upcast Slot Selector / Summon & Spectral Slot Selector */}
                    {isUpcastable && (
                        <div className="flex items-center gap-3 flex-wrap p-2 rounded-md bg-slate-50 dark:bg-slate-950/60 border border-slate-200 dark:border-slate-800">
                            {isFindSteed && (
                                <div className="flex items-center gap-1.5 flex-wrap">
                                    <span className="text-[10px] font-bold uppercase text-slate-500">Type:</span>
                                    {STEED_VARIANTS.map((v) => {
                                        const active = (activeCompanion.variant || "fey") === v.id;
                                        return (
                                            <button
                                                key={v.id}
                                                type="button"
                                                title={v.hint}
                                                onClick={() =>
                                                    viewModel?.setCompanionForm(activeCompanion.id, {
                                                        variant: v.id,
                                                        upcastLevel: activeCompanion.upcastLevel ?? 2
                                                    })
                                                }
                                                className={`px-2 py-0.5 rounded text-[11px] font-semibold border transition-colors ${
                                                    active
                                                        ? "bg-emerald-600 text-white border-emerald-500"
                                                        : "bg-white dark:bg-slate-900 text-slate-600 dark:text-slate-300 border-slate-200 dark:border-slate-700 hover:border-emerald-400"
                                                }`}
                                            >
                                                {v.label}
                                            </button>
                                        );
                                    })}
                                </div>
                            )}
                            <div className="flex items-center gap-1.5">
                                <span className="text-[10px] font-bold uppercase text-slate-500">Slot Level:</span>
                                {[2, 3, 4, 5, 6, 7, 8, 9].filter((lvl) => lvl >= minUpcastSlot).map((lvl) => {
                                    const active = (activeCompanion.upcastLevel ?? minUpcastSlot) === lvl;
                                    return (
                                        <button
                                            key={lvl}
                                            type="button"
                                            onClick={() =>
                                                viewModel?.setCompanionForm(activeCompanion.id, {
                                                    variant: activeCompanion.variant ?? undefined,
                                                    upcastLevel: lvl
                                                })
                                            }
                                            className={`w-6 h-6 rounded text-[11px] font-mono font-bold border transition-colors ${
                                                active
                                                    ? "bg-indigo-600 text-white border-indigo-500"
                                                    : "bg-white dark:bg-slate-900 text-slate-600 dark:text-slate-300 border-slate-200 dark:border-slate-700 hover:border-indigo-400"
                                            }`}
                                        >
                                            {lvl}
                                        </button>
                                    );
                                })}
                                {isFindSteed && (activeCompanion.upcastLevel ?? 2) >= 4 && (
                                    <Badge className="text-[9px] bg-sky-500/15 text-sky-400 border-sky-500/30">
                                        Fly 60 ft. Unlocked
                                    </Badge>
                                )}
                            </div>
                        </div>
                    )}

                    {/* 6-Ability Stat Grid with 1-Click Companion Check / Save Rolls (creatures only) */}
                    {!isSpectralUtility && !isStarryForm && (
                    <div className="space-y-1.5">
                        <div className="flex items-center justify-between gap-2">
                            <span className="text-[10px] font-bold uppercase tracking-wider text-slate-500">
                                {isWildShape
                                    ? "Beast Physical Stats (STR/DEX/CON active on your sheet; INT/WIS/CHA retained)"
                                    : `Companion Ability Scores ${primalBondBonus > 0 ? `(Primal Bond +${primalBondBonus} included)` : ""}`}
                            </span>
                            {!isWildShape && (
                                <div className="inline-flex rounded border border-slate-200 dark:border-slate-700 overflow-hidden text-[10px]">
                                    <button
                                        type="button"
                                        onClick={() => setRollMode("save")}
                                        className={`px-2 py-0.5 font-semibold ${
                                            rollMode === "save"
                                                ? "bg-emerald-600 text-white"
                                                : "bg-transparent text-slate-500 hover:text-slate-300"
                                        }`}
                                    >
                                        Roll Save
                                    </button>
                                    <button
                                        type="button"
                                        onClick={() => setRollMode("check")}
                                        className={`px-2 py-0.5 font-semibold ${
                                            rollMode === "check"
                                                ? "bg-emerald-600 text-white"
                                                : "bg-transparent text-slate-500 hover:text-slate-300"
                                        }`}
                                    >
                                        Roll Check
                                    </button>
                                </div>
                            )}
                        </div>

                        <div className="grid grid-cols-6 gap-1.5">
                            {ABILITIES.map(({ key, label }) => {
                                const score = Number(activeCompanion[key] ?? 10);
                                const mod = abilityMod(score) + (isWildShape ? 0 : primalBondBonus);
                                const isPhysical = key === "str" || key === "dex" || key === "con";
                                return (
                                    <button
                                        key={key}
                                        type="button"
                                        onClick={() =>
                                            openRollComposer({
                                                rollType: isWildShape
                                                    ? "saving_throw"
                                                    : rollMode === "save"
                                                    ? "companion_save"
                                                    : "companion_check",
                                                targetId: isWildShape ? key : `${activeCompanion.id}:${key}`,
                                                label: isWildShape
                                                    ? `${label} Saving Throw`
                                                    : `${displayName}: ${label} ${rollMode === "save" ? "Save" : "Check"}`
                                            })
                                        }
                                        title={`Click to roll ${label} ${isWildShape ? "Saving Throw" : rollMode}`}
                                        className={`p-1.5 rounded-md border text-center transition-colors hover:border-emerald-400 ${
                                            isWildShape && isPhysical
                                                ? "bg-emerald-500/10 border-emerald-500/35"
                                                : "bg-slate-50 dark:bg-slate-950/70 border-slate-200 dark:border-slate-800"
                                        }`}
                                    >
                                        <div className="text-[9px] font-bold text-slate-500">{label}</div>
                                        <div className="text-xs font-mono font-bold text-slate-900 dark:text-white">
                                            {fmtMod(mod)}
                                        </div>
                                        <div className="text-[9px] font-mono text-slate-400">{score}</div>
                                    </button>
                                );
                            })}
                        </div>
                    </div>
                    )}

                    {/* Traits & Special Action */}
                    {(traits.length > 0 || activeCompanion.specialAction) && (
                        <div className="space-y-1.5">
                            {traits.length > 0 && (
                                <div className="flex flex-wrap gap-1">
                                    {traits.map((t, i) => (
                                        <Badge
                                            key={i}
                                            variant="secondary"
                                            className="text-[10px] font-medium bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200"
                                        >
                                            {t}
                                        </Badge>
                                    ))}
                                </div>
                            )}
                            {activeCompanion.specialAction && (
                                <div className="text-[11px] px-2.5 py-1.5 rounded bg-indigo-500/10 border border-indigo-500/25 text-indigo-700 dark:text-indigo-200 flex items-start gap-1.5">
                                    <Sparkles className="w-3.5 h-3.5 text-indigo-400 shrink-0 mt-0.5" />
                                    <span>{activeCompanion.specialAction}</span>
                                </div>
                            )}
                        </div>
                    )}

                    {/* Primary & Secondary Attack Actions (or Spectral Utility Action) */}
                    <div className="space-y-2 pt-2 border-t border-slate-100 dark:border-slate-800">
                        {!hasRollableAttack ? (
                            <div className="flex items-center justify-between gap-2 flex-wrap">
                                <div className="text-xs text-slate-700 dark:text-slate-200">
                                    <span className="font-bold">{activeCompanion.attackName}</span>
                                </div>
                                {isMageHand && activeCompanion.name?.includes("Legerdemain") && (
                                    <Button
                                        size="sm"
                                        className="h-7 text-xs bg-purple-600 hover:bg-purple-500 text-white gap-1.5"
                                        onClick={() =>
                                            openRollComposer({
                                                rollType: "skill",
                                                targetId: "sleight_of_hand",
                                                label: "Mage Hand Legerdemain (Sleight of Hand)"
                                            })
                                        }
                                    >
                                        <Dices className="w-3.5 h-3.5" />
                                        Roll Sleight of Hand
                                    </Button>
                                )}
                            </div>
                        ) : (
                        <div className="flex items-center justify-between gap-2 flex-wrap">
                            <div className="text-xs text-slate-700 dark:text-slate-200">
                                <span className="font-bold">{activeCompanion.attackName}:</span>{" "}
                                <span className="font-mono text-emerald-700 dark:text-emerald-300">
                                    +{activeCompanion.attackBonus} to hit • {activeCompanion.damageDice}
                                    {activeCompanion.damageBonus !== 0
                                        ? activeCompanion.damageBonus > 0
                                            ? `+${activeCompanion.damageBonus}`
                                            : activeCompanion.damageBonus
                                        : ""}{" "}
                                    {activeCompanion.damageType}
                                </span>
                            </div>
                            <Button
                                size="sm"
                                className="h-7 text-xs bg-emerald-600 hover:bg-emerald-500 text-white gap-1.5"
                                onClick={() =>
                                    openRollComposer({
                                        rollType: "companion_attack",
                                        targetId: activeCompanion.id,
                                        label: `${displayName}: ${activeCompanion.attackName}`
                                    })
                                }
                            >
                                <Dices className="w-3.5 h-3.5" />
                                Roll Attack
                            </Button>
                        </div>
                        )}

                        {activeCompanion.secondaryAttackName && activeCompanion.secondaryDamageDice && (
                            <div className="flex items-center justify-between gap-2 flex-wrap pt-1.5 border-t border-slate-100/70 dark:border-slate-800/70">
                                <div className="text-xs text-slate-700 dark:text-slate-200">
                                    <span className="font-bold">{activeCompanion.secondaryAttackName}:</span>{" "}
                                    <span className="font-mono text-amber-700 dark:text-amber-300">
                                        +{activeCompanion.secondaryAttackBonus ?? activeCompanion.attackBonus} to hit •{" "}
                                        {activeCompanion.secondaryDamageDice}
                                        {activeCompanion.secondaryDamageBonus
                                            ? activeCompanion.secondaryDamageBonus > 0
                                                ? `+${activeCompanion.secondaryDamageBonus}`
                                                : activeCompanion.secondaryDamageBonus
                                            : ""}{" "}
                                        {activeCompanion.secondaryDamageType}
                                    </span>
                                </div>
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-7 text-xs border-amber-500/40 text-amber-600 dark:text-amber-300 hover:bg-amber-500/10 gap-1.5"
                                    onClick={() =>
                                        openRollComposer({
                                            rollType: "companion_attack",
                                            targetId: `${activeCompanion.id}:secondary`,
                                            label: `${displayName}: ${activeCompanion.secondaryAttackName}`
                                        })
                                    }
                                >
                                    <Dices className="w-3.5 h-3.5" />
                                    Roll Secondary
                                </Button>
                            </div>
                        )}

                        <div className="text-[11px] text-slate-400">{activeCompanion.notes}</div>
                    </div>
                </div>
            )}
        </div>
    );
}
