"use client";

import React, { useState, useEffect } from "react";
import {
    Dialog,
    DialogContent,
    DialogHeader,
    DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Checkbox } from "@/components/ui/checkbox";
import {
    Dices,
    Swords,
    Sparkles,
    Zap,
    Target,
    ShieldAlert,
    CheckCircle2,
    XCircle,
    Flame,
    Hand
} from "lucide-react";
import { cn } from "@/lib/utils";

export interface RollRequestPayload {
    rollType: string;
    targetId: string;
    diceMode?: "SIMULATED" | "PHYSICAL";
    advantageMode?: "NORMAL" | "ADVANTAGE" | "DISADVANTAGE";
    physicalD20Rolls?: number[];
    physicalDamageRolls?: number[];
    selectedRiderIds?: string[];
    useVersatileTwoHanded?: boolean;
    slotLevel?: number | null;
    usePactSlot?: boolean;
    isRitualCast?: boolean;
    useFreeCast?: boolean;
    addSpellcastingModToDamage?: boolean;
    targetAcOrDc?: number | null;
    smiteSlotLevel?: number | null;
    smiteVsUndeadOrFiend?: boolean;
    cunningStrikeIds?: string[];
    transmutedElement?: string | null;
    portentDieIndex?: number | null;
    consumeAmmo?: boolean;
    label?: string;
}

interface ActionRollComposerProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    initialRequest: RollRequestPayload | null;
    sheet: any;
    lastRollOutcome: any | null;
    onExecuteRoll: (req: RollRequestPayload) => Promise<void>;
    concentrationRequiredDc?: number | null;
    onDismissConcentrationPrompt?: () => void;
    defaultDiceMode?: "SIMULATED" | "PHYSICAL";
    onChangeDefaultDiceMode?: (mode: "SIMULATED" | "PHYSICAL") => void;
}

export function ActionRollComposer({
    open,
    onOpenChange,
    initialRequest,
    sheet,
    lastRollOutcome,
    onExecuteRoll,
    concentrationRequiredDc,
    onDismissConcentrationPrompt,
    defaultDiceMode = "PHYSICAL",
    onChangeDefaultDiceMode
}: ActionRollComposerProps) {
    const [diceMode, setDiceMode] = useState<"SIMULATED" | "PHYSICAL">(defaultDiceMode);
    const [advantageMode, setAdvantageMode] = useState<"NORMAL" | "ADVANTAGE" | "DISADVANTAGE">("NORMAL");
    const [selectedRiderIds, setSelectedRiderIds] = useState<string[]>([]);
    const [useVersatile, setUseVersatile] = useState(false);
    const [slotLevel, setSlotLevel] = useState<number | null>(null);
    const [usePactSlot, setUsePactSlot] = useState(false);
    const [isRitualCast, setIsRitualCast] = useState(false);
    const [useFreeCast, setUseFreeCast] = useState(false);
    const [addSpellModToDmg, setAddSpellModToDmg] = useState(false);
    const [smiteSlotLevel, setSmiteSlotLevel] = useState<number | null>(null);
    const [smiteVsUndeadOrFiend, setSmiteVsUndeadOrFiend] = useState(false);
    const [cunningStrikeIds, setCunningStrikeIds] = useState<string[]>([]);
    const [transmutedElement, setTransmutedElement] = useState<string>("fire");
    const [portentDieIndex, setPortentDieIndex] = useState<number | null>(null);
    const [consumeAmmo, setConsumeAmmo] = useState(false);
    const [targetAcOrDc, setTargetAcOrDc] = useState<string>("");
    const [physD20First, setPhysD20First] = useState<string>("15");
    const [physD20Second, setPhysD20Second] = useState<string>("12");
    const [physDamageRaw, setPhysDamageRaw] = useState<string>("6");
    const [customDiceFormula, setCustomDiceFormula] = useState<string>("1d20");
    const [submitting, setSubmitting] = useState(false);

    const matchedAction = (sheet?.actions || []).find(
        (a: any) => a.id === initialRequest?.targetId
    );
    const matchedSkill = (sheet?.skills || []).find(
        (s: any) => s.key === initialRequest?.targetId || s.name.toLowerCase() === initialRequest?.targetId?.toLowerCase()
    );
    const matchedSave = (sheet?.savingThrows || []).find(
        (s: any) => s.ability.toLowerCase() === initialRequest?.targetId?.toLowerCase()
    );
    const matchingGrantSlot = (sheet?.spellGrantSlots || []).find(
        (g: any) => g.selectedSpellId === initialRequest?.targetId && g.grantsFreeCastPerLongRest && !g.freeCastUsed
    );

    const eligibleRiders: any[] =
        matchedAction?.eligibleRiders ||
        (sheet?.availableRiders || []).filter((r: any) => {
            if (initialRequest?.rollType === "skill" || initialRequest?.rollType === "ability_check") {
                return r.appliesTo?.includes("ability_check") || r.appliesTo?.includes("skill") || r.appliesTo?.includes("d20_test");
            }
            if (initialRequest?.rollType === "saving_throw" || initialRequest?.rollType === "concentration_save") {
                return r.appliesTo?.includes("saving_throw") || r.appliesTo?.includes("save") || r.appliesTo?.includes("d20_test");
            }
            return false;
        });

    useEffect(() => {
        if (!initialRequest) return;
        setDiceMode(initialRequest.diceMode || defaultDiceMode || "PHYSICAL");
        const defaultAdv =
            initialRequest.advantageMode ||
            (matchedSkill?.advantageState as any) ||
            (matchedSave?.advantageState as any) ||
            "NORMAL";
        setAdvantageMode(defaultAdv);
        setSelectedRiderIds(initialRequest.selectedRiderIds || []);
        setUseVersatile(initialRequest.useVersatileTwoHanded || false);
        setSlotLevel(initialRequest.slotLevel ?? matchedAction?.spellLevel ?? null);
        setUsePactSlot(initialRequest.usePactSlot || false);
        setIsRitualCast(initialRequest.isRitualCast || false);
        setUseFreeCast(!!matchingGrantSlot && (initialRequest.useFreeCast ?? true));
        setAddSpellModToDmg(initialRequest.addSpellcastingModToDamage || false);
        setSmiteSlotLevel(initialRequest.smiteSlotLevel ?? null);
        setSmiteVsUndeadOrFiend(initialRequest.smiteVsUndeadOrFiend || false);
        setCunningStrikeIds(initialRequest.cunningStrikeIds || []);
        setTransmutedElement(initialRequest.transmutedElement || "fire");
        setPortentDieIndex(initialRequest.portentDieIndex ?? null);
        setConsumeAmmo(initialRequest.consumeAmmo || false);
        if (initialRequest.rollType === "custom_dice" && initialRequest.targetId) {
            setCustomDiceFormula(initialRequest.targetId);
        }
        setTargetAcOrDc(initialRequest.targetAcOrDc != null ? String(initialRequest.targetAcOrDc) : "");
    }, [initialRequest, matchedAction?.id, matchedSkill?.key, matchedSave?.ability, matchingGrantSlot?.slotId]);

    useEffect(() => {
        if (concentrationRequiredDc && concentrationRequiredDc > 0 && !open) {
            onOpenChange(true);
        }
    }, [concentrationRequiredDc]);

    if (!initialRequest && !concentrationRequiredDc) return null;

    const effectiveRollType = concentrationRequiredDc && !initialRequest
        ? "concentration_save"
        : (initialRequest?.rollType || "skill");
    const effectiveTargetId = concentrationRequiredDc && !initialRequest
        ? "con"
        : (initialRequest?.targetId || "perception");

    const title =
        initialRequest?.label ||
        matchedAction?.name ||
        (matchedSkill ? `${matchedSkill.name} (${matchedSkill.ability.toUpperCase()}) Check` : null) ||
        (matchedSave ? `${matchedSave.ability.toUpperCase()} Saving Throw` : null) ||
        (effectiveRollType === "concentration_save" ? `Concentration CON Save (DC ${concentrationRequiredDc})` : null) ||
        (effectiveRollType === "initiative" ? "Initiative Roll" : `${effectiveTargetId.toUpperCase()} Roll`);

    const BONUS_ACTION_SMITE_IDS = new Set([
        "rider-divine-smite",
        "spell-divine-smite",
        "spell-searing-smite",
        "spell-thunderous-smite",
        "spell-wrathful-smite",
        "spell-shining-smite",
        "spell-blinding-smite",
        "spell-staggering-smite",
        "spell-banishing-smite",
        "spell-ensnaring-strike",
        "spell-hail-of-thorns",
        "spell-lightning-arrow"
    ]);

    const toggleRider = (id: string) => {
        setSelectedRiderIds((prev) => {
            if (prev.includes(id)) {
                if (id === "rider-divine-smite" || id === "spell-divine-smite") {
                    setUseFreeCast(false);
                }
                return prev.filter((x) => x !== id);
            }
            let next = [...prev];
            if (id === "rider-brutal-strike") {
                next = next.filter((x) => x !== "rider-reckless");
            } else if (id === "rider-reckless") {
                next = next.filter((x) => x !== "rider-brutal-strike");
            }
            // 2024 PHB: Only 1 Bonus Action Smite/Strike spell may be cast per attack
            if (BONUS_ACTION_SMITE_IDS.has(id)) {
                next = next.filter((x) => !BONUS_ACTION_SMITE_IDS.has(x));
                if (id !== "rider-divine-smite" && id !== "spell-divine-smite") {
                    setUseFreeCast(false);
                }
                setSmiteSlotLevel(null);
            }
            return [...next, id];
        });
    };

    const handleRoll = async (overrideMode?: "SIMULATED" | "PHYSICAL") => {
        const modeToUse = overrideMode || diceMode;
        setSubmitting(true);
        try {
            const d20List: number[] = [];
            if (modeToUse === "PHYSICAL") {
                const r1 = Math.max(1, Math.min(20, parseInt(physD20First) || 10));
                d20List.push(r1);
                if (advantageMode !== "NORMAL") {
                    const r2 = Math.max(1, Math.min(20, parseInt(physD20Second) || 10));
                    d20List.push(r2);
                }
            }
            const dmgList: number[] =
                modeToUse === "PHYSICAL"
                    ? physDamageRaw
                          .split(",")
                          .map((s) => parseInt(s.trim()))
                          .filter((n) => !isNaN(n) && n >= 1)
                    : [];

            const parsedTarget =
                targetAcOrDc.trim() !== ""
                    ? parseInt(targetAcOrDc)
                    : concentrationRequiredDc || null;

            await onExecuteRoll({
                rollType: effectiveRollType,
                targetId: effectiveRollType === "custom_dice" ? customDiceFormula : effectiveTargetId,
                diceMode: modeToUse,
                advantageMode,
                physicalD20Rolls: d20List,
                physicalDamageRolls: dmgList,
                selectedRiderIds,
                useVersatileTwoHanded: useVersatile,
                slotLevel,
                usePactSlot,
                isRitualCast,
                useFreeCast,
                addSpellcastingModToDamage: addSpellModToDmg,
                smiteSlotLevel,
                smiteVsUndeadOrFiend,
                cunningStrikeIds: selectedRiderIds.includes("rider-sneak-attack") ? cunningStrikeIds : [],
                transmutedElement: selectedRiderIds.includes("mm-transmuted") ? transmutedElement : null,
                portentDieIndex,
                consumeAmmo,
                targetAcOrDc: parsedTarget
            });
            if (concentrationRequiredDc && onDismissConcentrationPrompt) {
                onDismissConcentrationPrompt();
            }
        } finally {
            setSubmitting(false);
        }
    };

    const baseSpellLvl = matchedAction?.spellLevel ?? 0;
    const isWandMagicMissiles = effectiveRollType === "spell" && effectiveTargetId === "item-spell-wand-magic-missiles-magic-missile";
    const availableSlotLevels: number[] = [];
    if (isWandMagicMissiles) {
        const wandInv = (sheet?.inventoryItems || []).find((i: any) => i.item?.id === "wand-magic-missiles");
        const wandCharges = Math.min(7, Number(wandInv?.currentUses ?? wandInv?.item?.uses ?? wandInv?.item?.usesMax ?? 0));
        for (let chg = 1; chg <= wandCharges; chg++) availableSlotLevels.push(chg);
    } else if (effectiveRollType === "spell" && baseSpellLvl > 0 && sheet?.spellSlots?.slots) {
        for (let lvl = baseSpellLvl; lvl <= 9; lvl++) {
            const maxForLvl = sheet.spellSlots.slots[lvl] || 0;
            if (maxForLvl > 0) availableSlotLevels.push(lvl);
        }
    }

    const needsD20 =
        effectiveRollType === "skill" ||
        effectiveRollType === "ability_check" ||
        effectiveRollType === "saving_throw" ||
        effectiveRollType === "concentration_save" ||
        effectiveRollType === "initiative" ||
        effectiveRollType === "death_save" ||
        effectiveRollType === "weapon_attack" ||
        ((effectiveRollType === "spell" || effectiveRollType === "concentration" || effectiveRollType === "feature") &&
            matchedAction?.toHitBonus != null);

    const hasDamageOrHealing =
        effectiveRollType === "weapon_attack" ||
        effectiveRollType === "hit_die" ||
        effectiveRollType === "custom_dice" ||
        !!matchedAction?.baseDamageDice ||
        !!matchedAction?.healingDice;

    return (
        <Dialog open={open} onOpenChange={onOpenChange}>
            <DialogContent className="sm:max-w-lg bg-card border-border text-foreground max-h-[90dvh] overflow-y-auto">
                <DialogHeader className="border-b border-border pb-3">
                    <div className="flex items-center justify-between pr-6">
                        <DialogTitle className="font-display flex items-center gap-2 text-base font-bold text-foreground">
                            {effectiveRollType === "weapon_attack" ? (
                                <Swords className="w-4 h-4 text-amber-600 dark:text-amber-400" />
                            ) : effectiveRollType === "spell" || effectiveRollType === "concentration" ? (
                                <Flame className="w-4 h-4 text-violet-600 dark:text-violet-400" />
                            ) : (
                                <Dices className="w-4 h-4 text-primary" />
                            )}
                            <span>{title}</span>
                        </DialogTitle>
                        <Badge variant="secondary" className="text-[10px] uppercase">
                            {effectiveRollType === "concentration" ? "Active Conc. • 0 Slots" : effectiveRollType.replace("_", " ")}
                        </Badge>
                    </div>
                    {matchedAction?.breakdown && (
                        <p className="text-xs text-muted-foreground font-mono mt-1">{matchedAction.breakdown}</p>
                    )}
                    {matchedAction?.activeTriggers && matchedAction.activeTriggers.length > 0 && (
                        <div className="flex flex-wrap gap-1 mt-2">
                            {matchedAction.activeTriggers.map((trig: string, idx: number) => (
                                <span
                                    key={idx}
                                    className="text-[9px] px-1.5 py-0.5 rounded bg-indigo-500/10 border border-indigo-500/25 text-indigo-700 dark:text-indigo-200 font-medium"
                                >
                                    ⚡ {trig}
                                </span>
                            ))}
                        </div>
                    )}
                </DialogHeader>

                <div className="space-y-4 py-2 text-xs">
                    {/* Custom Tabletop Dice Tray Presets & Formula Input */}
                    {effectiveRollType === "custom_dice" && (
                        <div className="p-3 rounded-xl bg-slate-900 border border-indigo-500/40 space-y-2.5">
                            <Label className="text-[10px] font-bold uppercase tracking-wider text-indigo-300">
                                Quick Dice Presets & Custom Formula (XdY+Z)
                            </Label>
                            <div className="flex flex-wrap gap-1.5">
                                {["1d4", "1d6", "1d8", "1d10", "1d12", "1d20", "1d100", "2d4+2", "4d4+4", "8d6"].map((preset) => (
                                    <button
                                        key={preset}
                                        type="button"
                                        onClick={() => setCustomDiceFormula(preset)}
                                        className={cn(
                                            "px-2.5 py-1 rounded-md font-mono text-xs border transition-all",
                                            customDiceFormula === preset
                                                ? "bg-indigo-600 border-indigo-400 text-white font-bold"
                                                : "bg-slate-950 border-slate-800 text-slate-300 hover:border-indigo-500/40"
                                        )}
                                    >
                                        {preset}
                                    </button>
                                ))}
                            </div>
                            <Input
                                value={customDiceFormula}
                                onChange={(e) => setCustomDiceFormula(e.target.value)}
                                placeholder="e.g. 2d6+3, 1d20+5, 8d6"
                                className="h-9 sm:h-8 bg-slate-950 border-indigo-500/40 text-white font-mono text-base sm:text-xs"
                            />
                        </div>
                    )}

                    {concentrationRequiredDc && (
                        <div className="p-3 rounded-lg bg-purple-950/60 border border-purple-500/50 text-purple-200 flex items-center justify-between gap-2">
                            <div className="flex items-center gap-2">
                                <ShieldAlert className="w-4 h-4 text-purple-400 shrink-0 animate-pulse" />
                                <div>
                                    <div className="font-bold">Concentration Check Triggered!</div>
                                    <div className="text-[11px] text-purple-300">
                                        You took damage while concentrating on <strong>{sheet?.concentrationSpellName}</strong>. Roll a <strong>DC {concentrationRequiredDc} CON Save</strong>.
                                    </div>
                                </div>
                            </div>
                        </div>
                    )}

                    {/* Advantage / Normal / Disadvantage Toggle + Target AC/DC (only for d20 rolls) */}
                    {needsD20 && (
                        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 items-end">
                            <div className="sm:col-span-2 space-y-1.5">
                                <Label className="text-muted-foreground text-[10px] uppercase font-bold tracking-wider">
                                    d20 Roll State
                                </Label>
                                <div className="grid grid-cols-3 gap-1 bg-muted/60 p-1 rounded-lg border border-border">
                                    {(["DISADVANTAGE", "NORMAL", "ADVANTAGE"] as const).map((mode) => (
                                        <button
                                            key={mode}
                                            type="button"
                                            onClick={() => setAdvantageMode(mode)}
                                            className={cn(
                                                "py-1.5 px-2 rounded-md text-[10px] font-bold uppercase transition-all",
                                                advantageMode === mode
                                                    ? mode === "ADVANTAGE"
                                                        ? "bg-emerald-600 text-white shadow-xs"
                                                        : mode === "DISADVANTAGE"
                                                        ? "bg-destructive text-white shadow-xs"
                                                        : "bg-primary text-primary-foreground shadow-xs"
                                                    : "text-muted-foreground hover:text-foreground"
                                            )}
                                        >
                                            {mode === "DISADVANTAGE" ? "Disadv" : mode === "ADVANTAGE" ? "Advantage" : "Normal"}
                                        </button>
                                    ))}
                                </div>
                            </div>

                            <div className="space-y-1.5">
                                <Label className="text-muted-foreground text-[10px] uppercase font-bold tracking-wider flex items-center gap-1">
                                    <Target className="w-3 h-3 text-primary" />
                                    Target AC / DC
                                </Label>
                                <Input
                                    type="number"
                                    inputMode="numeric"
                                    value={targetAcOrDc}
                                    onChange={(e) => setTargetAcOrDc(e.target.value)}
                                    placeholder={matchedAction?.saveDC ? `DC ${matchedAction.saveDC}` : "Optional"}
                                    className="h-9 bg-background border-border text-foreground font-mono text-base sm:text-xs"
                                />
                            </div>
                        </div>
                    )}

                    {/* Diviner Wizard Portent Die Selector (replaces any d20 roll!) */}
                    {(() => {
                        const portentDice: number[] = Array.isArray(sheet?.character?.proficiencies?.portentDice)
                            ? sheet.character.proficiencies.portentDice
                            : [];
                        if (!needsD20 || portentDice.length === 0) return null;
                        return (
                            <div className="p-2.5 rounded-lg bg-violet-500/10 border border-violet-500/35 flex items-center justify-between gap-2 flex-wrap">
                                <div className="text-[11px] text-violet-900 dark:text-violet-200">
                                    <strong className="text-violet-700 dark:text-violet-300">Diviner Portent:</strong> Replace this d20 roll
                                </div>
                                <div className="flex items-center gap-1.5">
                                    {portentDice.map((val, idx) => (
                                        <button
                                            key={`composer-portent-${idx}`}
                                            type="button"
                                            onClick={() => setPortentDieIndex(portentDieIndex === idx ? null : idx)}
                                            className={cn(
                                                "px-2.5 py-1 rounded-md text-xs font-mono font-bold border transition-all",
                                                portentDieIndex === idx
                                                    ? "bg-violet-600 border-violet-500 text-white shadow-xs"
                                                    : "bg-background border-violet-500/40 text-violet-800 dark:text-violet-200 hover:border-violet-500"
                                            )}
                                        >
                                            d20 = {val}
                                        </button>
                                    ))}
                                </div>
                            </div>
                        );
                    })()}

                    {/* Optional Ranged Ammunition Auto-Decrement (opt-in) */}
                    {effectiveRollType === "weapon_attack" &&
                        Array.isArray(matchedAction?.properties) &&
                        matchedAction.properties.some((p: string) => String(p).toLowerCase() === "ammunition") && (() => {
                            const wpnLower = `${effectiveTargetId} ${matchedAction?.name || ""}`.toLowerCase();
                            const ammoId = wpnLower.includes("crossbow")
                                ? "bolts"
                                : wpnLower.includes("pistol") || wpnLower.includes("musket") || wpnLower.includes("firearm")
                                  ? "bullets-firearm"
                                  : wpnLower.includes("sling")
                                    ? "bullets-sling"
                                    : "arrows";
                            const ammoEntry = (sheet?.inventoryItems || []).find(
                                (i: any) => String(i.item?.id || "").toLowerCase() === ammoId
                            );
                            const ammoCount = ammoEntry?.quantity ?? 0;
                            return (
                                <label className="p-2 rounded-lg bg-slate-900/80 border border-slate-800 flex items-center justify-between gap-2 cursor-pointer text-xs text-slate-300">
                                    <span className="flex items-center gap-2">
                                        <input
                                            type="checkbox"
                                            checked={consumeAmmo}
                                            onChange={(e) => setConsumeAmmo(e.target.checked)}
                                            className="rounded border-slate-600 bg-slate-950 text-indigo-500 focus:ring-indigo-500"
                                        />
                                        <span>Auto-decrement Ammunition (-1 {ammoEntry?.item?.name || ammoId})</span>
                                    </span>
                                    <span className="font-mono text-[11px] text-amber-300">{ammoCount} left</span>
                                </label>
                            );
                        })()}

                    {effectiveRollType === "concentration" && (
                        <div className="p-2.5 rounded-lg bg-violet-500/10 border border-violet-500/35 text-violet-900 dark:text-violet-200 flex items-center justify-between gap-2 text-xs">
                            <div className="flex items-center gap-2">
                                <Sparkles className="w-4 h-4 text-violet-500 shrink-0" />
                                <span>
                                    <strong>Active Concentration Follow-Up</strong> — 0 Spell Slots expended; Concentration remains active.
                                </span>
                            </div>
                        </div>
                    )}

                    {/* Versatile 2H, 1/Long Rest Free Cast, Spellcasting Mod to Damage & Spell Slot Upcast Selector */}
                    {effectiveRollType !== "concentration" && (matchedAction?.versatileDamageDice ||
                        matchingGrantSlot ||
                        availableSlotLevels.length > 0 ||
                        (effectiveRollType === "spell" && matchedAction?.baseDamageDice)) && (
                        <div className="p-3 rounded-xl bg-muted/45 border border-border space-y-3">
                            {effectiveRollType === "spell" && matchedAction?.baseDamageDice && (
                                <label className="flex items-center justify-between p-2 rounded-lg bg-primary/8 border border-primary/25 cursor-pointer select-none hover:border-primary/50 transition-colors">
                                    <div className="flex items-center gap-2">
                                        <Flame className="w-4 h-4 text-primary shrink-0" />
                                        <div>
                                            <div className="font-semibold text-foreground">
                                                Add Spellcasting Modifier (
                                                {sheet?.spellcastingStats?.[0]?.modifier >= 0
                                                    ? `+${sheet?.spellcastingStats?.[0]?.modifier}`
                                                    : sheet?.spellcastingStats?.[0]?.modifier ?? "+3"}{" "}
                                                {sheet?.spellcastingStats?.[0]?.ability || "INT"}) to Damage
                                            </div>
                                            <div className="text-[10px] text-muted-foreground">
                                                {matchedAction?.damageBonus > 0
                                                    ? `Base damage already includes +${matchedAction.damageBonus} modifier bonus.`
                                                    : `Your +${sheet?.spellcastingStats?.[0]?.modifier ?? 0} ${
                                                          sheet?.spellcastingStats?.[0]?.ability || "Spell"
                                                      } mod is applied to Spell Attack/Save DC. Check to also add it to damage.`}
                                            </div>
                                        </div>
                                    </div>
                                    <Checkbox
                                        checked={addSpellModToDmg}
                                        onCheckedChange={(v) => setAddSpellModToDmg(!!v)}
                                        className="border-primary/50 data-[state=checked]:bg-primary shrink-0"
                                    />
                                </label>
                            )}

                            {matchedAction?.versatileDamageDice && (
                                <label className="flex items-center justify-between p-1.5 rounded cursor-pointer select-none hover:bg-muted transition-colors">
                                    <div className="flex items-center gap-2">
                                        <Hand className="w-4 h-4 text-amber-600 dark:text-amber-400" />
                                        <div>
                                            <div className="font-semibold text-foreground">Versatile Two-Handed Grip</div>
                                            <div className="text-[10px] text-muted-foreground">
                                                Upgrades base weapon dice from {matchedAction.baseDamageDice} to {matchedAction.versatileDamageDice}
                                            </div>
                                        </div>
                                    </div>
                                    <Checkbox
                                        checked={useVersatile}
                                        onCheckedChange={(v) => setUseVersatile(!!v)}
                                        className="border-border data-[state=checked]:bg-amber-600 shrink-0"
                                    />
                                </label>
                            )}

                            {matchingGrantSlot && (
                                <label className="flex items-center justify-between p-2 rounded-lg bg-emerald-500/10 border border-emerald-500/35 cursor-pointer select-none hover:border-emerald-500/60 transition-colors">
                                    <div className="flex items-center gap-2">
                                        <Sparkles className="w-4 h-4 text-emerald-600 dark:text-emerald-400 shrink-0" />
                                        <div>
                                            <div className="font-semibold text-emerald-900 dark:text-emerald-200">
                                                Use 1/Long Rest Free Cast ({matchingGrantSlot.sourceName})
                                            </div>
                                            <div className="text-[10px] text-emerald-800/80 dark:text-emerald-300/80">
                                                {useFreeCast
                                                    ? `Casts at Level ${baseSpellLvl} without expending any spell slot.`
                                                    : `Unchecked — will expend a Level ${slotLevel ?? baseSpellLvl} spell slot and save your 1/LR Free Cast.`}
                                            </div>
                                        </div>
                                    </div>
                                    <Checkbox
                                        checked={useFreeCast}
                                        onCheckedChange={(v) => {
                                            setUseFreeCast(!!v);
                                            if (v) setSlotLevel(baseSpellLvl);
                                            else if (slotLevel == null || slotLevel < baseSpellLvl) {
                                                setSlotLevel(availableSlotLevels[0] ?? baseSpellLvl);
                                            }
                                        }}
                                        className="border-emerald-500 data-[state=checked]:bg-emerald-600 shrink-0"
                                    />
                                </label>
                            )}

                            {availableSlotLevels.length > 0 && !useFreeCast && (
                                <div className="space-y-1.5">
                                    <Label className="text-[10px] font-bold uppercase text-violet-700 dark:text-violet-300">
                                        Cast at Spell Slot Level (Upcasting Scales Automatically)
                                    </Label>
                                    <div className="flex flex-wrap gap-1.5">
                                        {availableSlotLevels.map((lvl) => {
                                            const maxSlots = sheet?.spellSlots?.slots?.[lvl] || 0;
                                            const usedSlots = sheet?.character?.usedSpellSlots?.slots?.[String(lvl)] || 0;
                                            const rem = Math.max(0, maxSlots - usedSlots);
                                            return (
                                                <button
                                                    key={lvl}
                                                    type="button"
                                                    onClick={() => setSlotLevel(lvl)}
                                                    className={cn(
                                                        "px-2.5 py-1 rounded-md text-xs font-mono border transition-all",
                                                        slotLevel === lvl
                                                            ? "bg-violet-600 border-violet-500 text-white font-bold"
                                                            : "bg-background border-border text-foreground hover:border-violet-500/50"
                                                    )}
                                                >
                                                    Lvl {lvl} ({rem}/{maxSlots})
                                                </button>
                                            );
                                        })}
                                    </div>
                                </div>
                            )}
                        </div>
                    )}

                    {/* Multi-Skill & Combat Rider Stacking */}
                    {eligibleRiders.length > 0 && (
                        <div className="space-y-2">
                            <Label className="text-[10px] font-bold uppercase tracking-wider text-amber-700 dark:text-amber-400 flex items-center gap-1.5">
                                <Zap className="w-3.5 h-3.5" />
                                Stack Combat Riders & Class Skills ({selectedRiderIds.length} active)
                            </Label>
                            <div className="grid grid-cols-1 gap-1.5 max-h-44 overflow-y-auto pr-1">
                                {eligibleRiders.map((rider: any) => {
                                    const isChecked = selectedRiderIds.includes(rider.id);
                                    const rIdLower = String(rider.id || "").toLowerCase();
                                    const requiredResCost =
                                        rIdLower === "mm-quickened" || rIdLower === "mm-heightened" ? 2 : 1;
                                    const trackedRes = rider.consumesResourceId
                                        ? (sheet?.trackedResources || []).find(
                                              (tr: any) =>
                                                  String(tr.resource?.id || "").toLowerCase() ===
                                                  String(rider.consumesResourceId).toLowerCase()
                                          )
                                        : null;
                                    const remRes = trackedRes
                                        ? Math.max(0, (trackedRes.max ?? 0) - (trackedRes.used ?? 0))
                                        : 99;
                                    const isResourceBlocked =
                                        !isChecked && !!rider.consumesResourceId && remRes < requiredResCost;
                                    return (
                                        <label
                                            key={rider.id}
                                            className={cn(
                                                "p-2.5 rounded-lg border select-none transition-all flex items-center justify-between gap-2",
                                                isResourceBlocked
                                                    ? "opacity-45 cursor-not-allowed bg-muted/40 border-border text-muted-foreground"
                                                    : isChecked
                                                      ? "cursor-pointer bg-amber-500/15 border-amber-500/50 text-foreground"
                                                      : "cursor-pointer bg-muted/40 border-border text-foreground hover:border-amber-500/40"
                                            )}
                                        >
                                            <div className="flex items-center gap-2.5 min-w-0">
                                                <Checkbox
                                                    checked={isChecked}
                                                    disabled={isResourceBlocked}
                                                    onCheckedChange={() => {
                                                        if (!isResourceBlocked) toggleRider(rider.id);
                                                    }}
                                                    className="border-border data-[state=checked]:bg-amber-600 shrink-0"
                                                />
                                                <div className="min-w-0">
                                                    <div className="font-semibold text-xs flex items-center gap-1.5 flex-wrap">
                                                        <span>{rider.name}</span>
                                                        {rider.source && (
                                                            <span className="text-[9px] px-1.5 py-0.2 rounded bg-muted text-muted-foreground">
                                                                {rider.source}
                                                            </span>
                                                        )}
                                                        {(rider.consumesSlotLevel || rider.consumesResourceId) && (
                                                            <span className="text-[9px] px-1.5 py-0.2 rounded bg-violet-500/15 text-violet-700 dark:text-violet-300 border border-violet-500/30">
                                                                Uses {rider.consumesResourceId || `Slot Lv ${rider.consumesSlotLevel}`}
                                                            </span>
                                                        )}
                                                    </div>
                                                </div>
                                            </div>

                                            <div className="font-mono font-bold text-xs text-amber-700 dark:text-amber-400 shrink-0">
                                                {rider.dice ? `+${rider.dice}` : ""}
                                                {rider.diceFormula ? ` +${rider.diceFormula.replace("_", " ")}` : ""}
                                                {rider.formula ? ` +${rider.formula.replace("_", " ")}` : ""}
                                                {rider.damageType ? ` ${rider.damageType}` : ""}
                                            </div>
                                        </label>
                                    );
                                })}
                            </div>

                            {/* Dynamic Smite / Strike Slot Level Picker + Fiend/Undead Bonus (+1d8) */}
                            {effectiveRollType === "weapon_attack" && (() => {
                                const SMITE_RIDER_IDS = new Set([
                                    "rider-divine-smite",
                                    "spell-divine-smite",
                                    "spell-searing-smite",
                                    "spell-thunderous-smite",
                                    "spell-wrathful-smite",
                                    "spell-shining-smite",
                                    "spell-blinding-smite",
                                    "spell-staggering-smite",
                                    "spell-banishing-smite",
                                    "spell-ensnaring-strike",
                                    "spell-hail-of-thorns",
                                    "spell-lightning-arrow"
                                ]);
                                const selectedSmiteRider = eligibleRiders.find(
                                    (r: any) => selectedRiderIds.includes(r.id) && SMITE_RIDER_IDS.has(r.id)
                                );
                                if (!selectedSmiteRider) return null;
                                const isDivine =
                                    selectedSmiteRider.id === "rider-divine-smite" ||
                                    selectedSmiteRider.id === "spell-divine-smite";
                                const minSmiteLvl = selectedSmiteRider.consumesSlotLevel || 1;
                                const freePaladinSmiteAvail =
                                    isDivine &&
                                    (sheet?.spellGrantSlots || []).some(
                                        (g: any) =>
                                            g.slotId === "class:paladin:smite:divine-smite" &&
                                            g.grantsFreeCastPerLongRest &&
                                            !g.freeCastUsed
                                    );
                                const slotLvls: number[] = [];
                                const maxMap = sheet?.spellSlots?.slots || {};
                                for (let lvl = minSmiteLvl; lvl <= 9; lvl++) {
                                    if ((maxMap[lvl] || maxMap[String(lvl)] || 0) > 0) slotLvls.push(lvl);
                                }
                                const baseMatch = String(selectedSmiteRider.dice || "2d8").match(/^(\d+)d(\d+)$/);
                                const baseCount = baseMatch ? parseInt(baseMatch[1], 10) : 2;
                                const baseSides = baseMatch ? parseInt(baseMatch[2], 10) : 8;
                                const activeLvl = smiteSlotLevel ?? minSmiteLvl;

                                return (
                                    <div className="p-2.5 rounded-lg bg-amber-950/35 border border-amber-500/40 space-y-2 mt-2">
                                        <div className="flex items-center justify-between gap-2 flex-wrap">
                                            <span className="text-[10px] font-bold uppercase tracking-wider text-amber-300">
                                                Smite Slot Level ({selectedSmiteRider.name.split("(")[0].trim()})
                                            </span>
                                            {freePaladinSmiteAvail && (
                                                <label className="inline-flex items-center gap-1.5 text-[10px] font-bold text-emerald-300 cursor-pointer">
                                                    <Checkbox
                                                        checked={useFreeCast && activeLvl === 1}
                                                        onCheckedChange={(v) => {
                                                            setUseFreeCast(!!v);
                                                            if (v) setSmiteSlotLevel(1);
                                                        }}
                                                        className="border-emerald-500 data-[state=checked]:bg-emerald-600 h-3.5 w-3.5"
                                                    />
                                                    Use 1/LR Free Cast (0 Slots)
                                                </label>
                                            )}
                                        </div>
                                        {slotLvls.length > 0 && !(freePaladinSmiteAvail && useFreeCast) && (
                                            <div className="flex flex-wrap gap-1.5">
                                                {slotLvls.map((lvl) => {
                                                    const maxS = maxMap[lvl] || maxMap[String(lvl)] || 0;
                                                    const usedS = sheet?.character?.usedSpellSlots?.slots?.[String(lvl)] || 0;
                                                    const rem = Math.max(0, maxS - usedS);
                                                    const scaledCount = baseCount + (lvl - minSmiteLvl) + (isDivine && smiteVsUndeadOrFiend ? 1 : 0);
                                                    return (
                                                        <button
                                                            key={lvl}
                                                            type="button"
                                                            disabled={rem <= 0}
                                                            onClick={() => setSmiteSlotLevel(lvl)}
                                                            className={cn(
                                                                "px-2 py-1 rounded text-[10px] font-mono border transition-all",
                                                                rem <= 0
                                                                    ? "opacity-40 cursor-not-allowed bg-slate-950 border-slate-800 text-slate-500"
                                                                    : activeLvl === lvl
                                                                      ? "bg-amber-500 border-amber-300 text-slate-950 font-bold"
                                                                      : "bg-slate-950 border-slate-700 text-slate-300 hover:border-amber-500/60"
                                                            )}
                                                        >
                                                            Lvl {lvl} ({scaledCount}d{baseSides}) • {rem}/{maxS}
                                                        </button>
                                                    );
                                                })}
                                            </div>
                                        )}
                                        {isDivine && (
                                            <label className="flex items-center justify-between pt-1 border-t border-amber-500/20 text-[11px] text-amber-200 cursor-pointer">
                                                <span>Target is a Fiend or Undead (+1d8 Radiant)</span>
                                                <Checkbox
                                                    checked={smiteVsUndeadOrFiend}
                                                    onCheckedChange={(v) => setSmiteVsUndeadOrFiend(!!v)}
                                                    className="border-amber-500 data-[state=checked]:bg-amber-500"
                                                />
                                            </label>
                                        )}
                                    </div>
                                );
                            })()}

                            {/* Rogue 2024 Cunning Strike (Lv 5+) & Devious Strikes (Lv 14+) Sneak Attack Die Trade-Off */}
                            {effectiveRollType === "weapon_attack" &&
                                selectedRiderIds.includes("rider-sneak-attack") &&
                                (() => {
                                    const rogueLvl =
                                        (sheet?.character?.classes || []).find(
                                            (c: any) => String(c.classId).toLowerCase() === "rogue"
                                        )?.level || 0;
                                    if (rogueLvl < 5) return null;
                                    const baseSneakDice = Math.max(1, Math.ceil(rogueLvl / 2));
                                    const maxEffects = rogueLvl >= 11 ? 2 : 1;
                                    const pb = sheet?.combatStats?.proficiencyBonus ?? 2;
                                    const dexMod =
                                        (sheet?.abilityScores || []).find(
                                            (a: any) => String(a.ability).toLowerCase() === "dex"
                                        )?.modifier ?? 0;
                                    const csDc = 8 + pb + dexMod;
                                    const csOptions = [
                                        { id: "cunning-trip", label: "Trip (DEX Prone)", cost: 1, minLvl: 5 },
                                        { id: "cunning-poison", label: "Poison (CON)", cost: 1, minLvl: 5 },
                                        { id: "cunning-withdraw", label: "Withdraw (½ Speed)", cost: 1, minLvl: 5 },
                                        { id: "devious-daze", label: "Daze (CON)", cost: 2, minLvl: 14 },
                                        { id: "devious-obscure", label: "Obscure (DEX Blind)", cost: 3, minLvl: 14 },
                                        { id: "devious-knock-out", label: "Knock Out (CON)", cost: 6, minLvl: 14 }
                                    ].filter((o) => rogueLvl >= o.minLvl);

                                    const tradedDice = cunningStrikeIds.reduce((sum, id) => {
                                        const opt = csOptions.find((o) => o.id === id);
                                        return sum + (opt ? opt.cost : 0);
                                    }, 0);
                                    const remDice = Math.max(0, baseSneakDice - tradedDice);

                                    return (
                                        <div className="p-2.5 rounded-lg bg-rose-950/30 border border-rose-500/40 space-y-2 mt-2">
                                            <div className="flex items-center justify-between gap-2 flex-wrap">
                                                <span className="text-[10px] font-bold uppercase tracking-wider text-rose-300">
                                                    Cunning Strike (DC {csDc} • Max {maxEffects} effect{maxEffects > 1 ? "s" : ""})
                                                </span>
                                                <span className="text-[10px] font-mono text-rose-200">
                                                    Sneak Attack: {baseSneakDice}d6 →{" "}
                                                    <strong className="text-amber-300">{remDice}d6</strong>
                                                </span>
                                            </div>
                                            <div className="flex flex-wrap gap-1.5">
                                                {csOptions.map((opt) => {
                                                    const isSelected = cunningStrikeIds.includes(opt.id);
                                                    const disabled =
                                                        !isSelected &&
                                                        (cunningStrikeIds.length >= maxEffects ||
                                                            tradedDice + opt.cost > baseSneakDice);
                                                    return (
                                                        <button
                                                            key={opt.id}
                                                            type="button"
                                                            disabled={disabled}
                                                            onClick={() =>
                                                                setCunningStrikeIds((prev) =>
                                                                    prev.includes(opt.id)
                                                                        ? prev.filter((x) => x !== opt.id)
                                                                        : [...prev, opt.id]
                                                                )
                                                            }
                                                            className={cn(
                                                                "px-2 py-1 rounded text-[10px] font-mono border transition-all",
                                                                disabled
                                                                    ? "opacity-35 cursor-not-allowed bg-slate-950 border-slate-800 text-slate-500"
                                                                    : isSelected
                                                                      ? "bg-rose-600 border-rose-400 text-white font-bold"
                                                                      : "bg-slate-950 border-slate-700 text-slate-300 hover:border-rose-500/60"
                                                            )}
                                                        >
                                                            {opt.label} (-{opt.cost}d6)
                                                        </button>
                                                    );
                                                })}
                                            </div>
                                        </div>
                                    );
                                })()}

                            {/* Sorcerer Transmuted Spell Element Selector */}
                            {effectiveRollType === "spell" && selectedRiderIds.includes("mm-transmuted") && (
                                <div className="p-2.5 rounded-lg bg-purple-950/35 border border-purple-500/40 space-y-1.5 mt-2">
                                    <span className="text-[10px] font-bold uppercase tracking-wider text-purple-300">
                                        Transmuted Spell Element (1 SP)
                                    </span>
                                    <div className="flex flex-wrap gap-1.5">
                                        {["acid", "cold", "fire", "lightning", "poison", "thunder"].map((elem) => (
                                            <button
                                                key={elem}
                                                type="button"
                                                onClick={() => setTransmutedElement(elem)}
                                                className={cn(
                                                    "px-2 py-0.5 rounded text-[10px] font-mono uppercase border transition-all",
                                                    transmutedElement === elem
                                                        ? "bg-purple-600 border-purple-400 text-white font-bold"
                                                        : "bg-slate-950 border-slate-700 text-slate-300 hover:border-purple-500/60"
                                                )}
                                            >
                                                {elem}
                                            </button>
                                        ))}
                                    </div>
                                </div>
                            )}
                        </div>
                    )}

                    {/* Execution Mode Tabs: Physical Tabletop Dice (Default) vs Simulated Auto-Roll */}
                    <div className="p-3 rounded-xl bg-muted/50 border border-border space-y-3">
                        <div className="flex items-center justify-between gap-2 flex-wrap">
                            <span className="text-[10px] font-bold uppercase tracking-wider text-muted-foreground">
                                Dice Input Mode
                            </span>
                            <div className="flex gap-1 bg-background p-1 rounded-lg border border-border">
                                <button
                                    type="button"
                                    onClick={() => {
                                        setDiceMode("PHYSICAL");
                                        onChangeDefaultDiceMode?.("PHYSICAL");
                                    }}
                                    className={cn(
                                        "px-2.5 py-1 rounded text-[10px] font-bold uppercase transition-colors",
                                        diceMode === "PHYSICAL"
                                            ? "bg-amber-600 text-white"
                                            : "text-muted-foreground hover:text-foreground"
                                    )}
                                >
                                    Physical Tabletop Dice
                                </button>
                                <button
                                    type="button"
                                    onClick={() => {
                                        setDiceMode("SIMULATED");
                                        onChangeDefaultDiceMode?.("SIMULATED");
                                    }}
                                    className={cn(
                                        "px-2.5 py-1 rounded text-[10px] font-bold uppercase transition-colors",
                                        diceMode === "SIMULATED"
                                            ? "bg-primary text-primary-foreground"
                                            : "text-muted-foreground hover:text-foreground"
                                    )}
                                >
                                    Simulated Auto-Roll
                                </button>
                            </div>
                        </div>

                        {diceMode === "PHYSICAL" && (needsD20 || hasDamageOrHealing) && (
                            <div
                                className={cn(
                                    "grid grid-cols-1 gap-3 items-end pt-2 border-t border-border animate-in fade-in duration-150",
                                    needsD20 && hasDamageOrHealing && "sm:grid-cols-2"
                                )}
                            >
                                {needsD20 && (
                                    <div className="space-y-1.5">
                                        <Label className="block text-[10px] leading-none text-amber-700 dark:text-amber-400 font-semibold">
                                            Physical d20 (1–20)
                                        </Label>
                                        {portentDieIndex !== null &&
                                        Array.isArray(sheet?.character?.proficiencies?.portentDice) &&
                                        sheet.character.proficiencies.portentDice[portentDieIndex] != null ? (
                                            <div className="h-9 px-3 rounded-md bg-violet-500/15 border border-violet-500/40 text-violet-900 dark:text-violet-200 font-mono text-xs flex items-center justify-between">
                                                <span>
                                                    Portent Die ={" "}
                                                    <strong className="font-bold">
                                                        {sheet.character.proficiencies.portentDice[portentDieIndex]}
                                                    </strong>
                                                </span>
                                                <span className="text-[10px] opacity-80">d20 replaced</span>
                                            </div>
                                        ) : (
                                            <div className="flex gap-2">
                                                <Input
                                                    type="number"
                                                    inputMode="numeric"
                                                    min={1}
                                                    max={20}
                                                    value={physD20First}
                                                    onFocus={(e) => e.currentTarget.select()}
                                                    onChange={(e) => setPhysD20First(e.target.value)}
                                                    onKeyDown={(e) => {
                                                        if (e.key === "Enter") handleRoll("PHYSICAL");
                                                    }}
                                                    className="h-9 bg-background border-amber-500/45 text-foreground font-mono text-base sm:text-sm"
                                                    placeholder="d20 #1"
                                                />
                                                {advantageMode !== "NORMAL" && (
                                                    <Input
                                                        type="number"
                                                        inputMode="numeric"
                                                        min={1}
                                                        max={20}
                                                        value={physD20Second}
                                                        onFocus={(e) => e.currentTarget.select()}
                                                        onChange={(e) => setPhysD20Second(e.target.value)}
                                                        onKeyDown={(e) => {
                                                            if (e.key === "Enter") handleRoll("PHYSICAL");
                                                        }}
                                                        className="h-9 bg-background border-amber-500/45 text-foreground font-mono text-base sm:text-sm"
                                                        placeholder="d20 #2"
                                                    />
                                                )}
                                            </div>
                                        )}
                                    </div>
                                )}

                                {hasDamageOrHealing && (
                                    <div className="space-y-1.5">
                                        <Label
                                            className="block text-[10px] leading-none text-amber-700 dark:text-amber-400 font-semibold"
                                            title="Enter comma-separated physical damage or healing dice values (e.g. 6, 4, 5)"
                                        >
                                            {effectiveRollType === "hit_die"
                                                ? "Physical Hit Die Roll"
                                                : "Damage / Heal Dice (comma-sep.)"}
                                        </Label>
                                        <Input
                                            value={physDamageRaw}
                                            onFocus={(e) => e.currentTarget.select()}
                                            onChange={(e) => setPhysDamageRaw(e.target.value)}
                                            onKeyDown={(e) => {
                                                if (e.key === "Enter") handleRoll("PHYSICAL");
                                            }}
                                            className="h-9 bg-background border-amber-500/45 text-foreground font-mono text-base sm:text-sm"
                                            placeholder={effectiveRollType === "hit_die" ? "e.g. 4" : "e.g. 6, 4, 5"}
                                        />
                                    </div>
                                )}
                            </div>
                        )}

                        <div className="flex gap-2 pt-1">
                            <Button
                                type="button"
                                onClick={() => handleRoll()}
                                disabled={submitting}
                                className={cn(
                                    "flex-1 font-bold text-xs py-2.5 shadow-sm",
                                    diceMode === "PHYSICAL"
                                        ? "bg-amber-600 hover:bg-amber-500 text-white"
                                        : "bg-primary hover:bg-primary/90 text-primary-foreground"
                                )}
                            >
                                <Dices className="w-4 h-4 mr-2" />
                                {submitting
                                    ? "Resolving..."
                                    : !needsD20 && !hasDamageOrHealing && effectiveRollType === "spell"
                                      ? `Cast ${title}`
                                      : diceMode === "PHYSICAL"
                                        ? "Resolve Physical Roll"
                                        : "Execute Digital Roll"}
                            </Button>

                            {diceMode === "PHYSICAL" && (needsD20 || hasDamageOrHealing) && (
                                <Button
                                    type="button"
                                    variant="outline"
                                    disabled={submitting}
                                    onClick={() => handleRoll("SIMULATED")}
                                    title="Roll digital dice once without changing your Physical default"
                                    className="px-3 text-xs font-semibold shrink-0"
                                >
                                    <Zap className="w-3.5 h-3.5 mr-1 text-amber-500" />
                                    Auto-Roll
                                </Button>
                            )}
                        </div>
                    </div>

                    {/* Latest Roll Outcome Display */}
                    {lastRollOutcome && (
                        <div
                            className={cn(
                                "p-3.5 rounded-xl border space-y-2.5 animate-in fade-in slide-in-from-bottom-2 duration-200",
                                lastRollOutcome.isCriticalHit
                                    ? "bg-amber-500/15 border-amber-500/50 text-foreground"
                                    : lastRollOutcome.isCriticalFail
                                      ? "bg-destructive/15 border-destructive/50 text-foreground"
                                      : "bg-muted/60 border-border text-foreground"
                            )}
                        >
                            <div className="flex items-start justify-between gap-2">
                                <div>
                                    <div className="flex items-center gap-2 flex-wrap">
                                        <span className="font-display font-bold text-sm">{lastRollOutcome.title}</span>
                                        {lastRollOutcome.isCriticalHit && (
                                            <Badge className="bg-amber-500 text-slate-950 font-black text-[10px]">
                                                CRITICAL HIT!
                                            </Badge>
                                        )}
                                        {lastRollOutcome.isCriticalFail && (
                                            <Badge className="bg-destructive text-white font-black text-[10px]">
                                                CRITICAL FAIL!
                                            </Badge>
                                        )}
                                        {lastRollOutcome.isSuccess === true && (
                                            <Badge className="bg-emerald-600 text-white text-[10px] gap-1">
                                                <CheckCircle2 className="w-3 h-3" /> HIT / PASS
                                            </Badge>
                                        )}
                                        {lastRollOutcome.isSuccess === false && (
                                            <Badge className="bg-rose-700 text-white text-[10px] gap-1">
                                                <XCircle className="w-3 h-3" /> MISS / FAIL
                                            </Badge>
                                        )}
                                    </div>
                                    <div className="text-[11px] text-muted-foreground font-mono mt-1">
                                        {lastRollOutcome.detailedFormula || lastRollOutcome.summary}
                                    </div>
                                </div>

                                <div className="text-right shrink-0">
                                    {lastRollOutcome.totalD20Result != null && (
                                        <div>
                                            <div className="text-[9px] uppercase text-muted-foreground">d20 Total</div>
                                            <div className="font-display text-2xl font-bold tabular-nums text-foreground leading-none">
                                                {lastRollOutcome.totalD20Result}
                                            </div>
                                        </div>
                                    )}
                                </div>
                            </div>

                            {lastRollOutcome.triggeredEffects && lastRollOutcome.triggeredEffects.length > 0 && (
                                <div className="pt-2 border-t border-border space-y-1">
                                    <div className="text-[10px] font-bold uppercase text-primary flex items-center gap-1">
                                        <Sparkles className="w-3 h-3" />
                                        Triggered Effects
                                    </div>
                                    <div className="space-y-1">
                                        {lastRollOutcome.triggeredEffects.map((eff: string, idx: number) => (
                                            <div
                                                key={idx}
                                                className="text-[11px] px-2 py-1 rounded bg-primary/10 border border-primary/20 text-foreground"
                                            >
                                                ⚡ {eff}
                                            </div>
                                        ))}
                                    </div>
                                </div>
                            )}

                            {lastRollOutcome.damageParts && lastRollOutcome.damageParts.length > 0 && (
                                <div className="pt-2 border-t border-border space-y-1">
                                    <div className="flex items-center justify-between text-xs font-bold">
                                        <span className="text-muted-foreground uppercase text-[10px]">Damage Breakdown</span>
                                        <span className="font-display text-base font-bold text-amber-700 dark:text-amber-400">
                                            {lastRollOutcome.totalDamage} Total Damage
                                        </span>
                                    </div>
                                    {lastRollOutcome.damageParts.map((part: any, i: number) => (
                                        <div key={i} className="flex items-center justify-between text-[11px] font-mono text-muted-foreground">
                                            <span>
                                                {part.source} ({part.diceFormula})
                                                {part.rolledValues?.length > 0 && ` [${part.rolledValues.join(", ")}]`}
                                            </span>
                                            <span className="font-bold text-foreground">
                                                {part.subtotal} <span className="text-muted-foreground text-[10px]">{part.damageType}</span>
                                            </span>
                                        </div>
                                    ))}
                                </div>
                            )}

                            {lastRollOutcome.totalHealing > 0 && (
                                <div className="pt-2 border-t border-border flex items-center justify-between text-xs font-bold text-emerald-700 dark:text-emerald-400">
                                    <span>Healing Applied</span>
                                    <span className="font-display text-base font-bold">+{lastRollOutcome.totalHealing} HP</span>
                                </div>
                            )}
                            {lastRollOutcome.totalTempHp > 0 && (
                                <div className="pt-2 border-t border-border flex items-center justify-between text-xs font-bold text-sky-700 dark:text-sky-400">
                                    <span>Temporary HP Granted</span>
                                    <span className="font-display text-base font-bold">+{lastRollOutcome.totalTempHp} Temp HP</span>
                                </div>
                            )}
                        </div>
                    )}
                </div>
            </DialogContent>
        </Dialog>
    );
}
