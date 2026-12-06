"use client";

import React, { useMemo, useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { getAutomaticImmunities, getAutomaticResistances } from "@/components/character/kmp/KmpCombatStats";
import { CONDITIONS_LIST } from "@/components/character/kmp/KmpConditionsPanel";
import { KmpPortentEditorPanel } from "@/components/character/kmp/KmpPortentControls";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Separator } from "@/components/ui/separator";
import { ScrollArea } from "@/components/ui/scroll-area";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@/components/ui/tooltip";
import { cn } from "@/lib/utils";
import {
    Heart,
    Shield,
    Zap,
    Sparkles,
    Plus,
    Minus,
    X,
    Check,
    Search,
    Sun,
    Moon,
    Dices,
    Skull,
    Footprints,
    Star,
    RefreshCw,
    AlertTriangle,
    Flame,
    Wind
} from "lucide-react";

const DAMAGE_TYPES = [
    { value: "physical", label: "Physical" },
    { value: "slashing", label: "Slashing" },
    { value: "piercing", label: "Piercing" },
    { value: "bludgeoning", label: "Bludgeoning" },
    { value: "fire", label: "Fire" },
    { value: "cold", label: "Cold" },
    { value: "lightning", label: "Lightning" },
    { value: "thunder", label: "Thunder" },
    { value: "acid", label: "Acid" },
    { value: "poison", label: "Poison" },
    { value: "necrotic", label: "Necrotic" },
    { value: "radiant", label: "Radiant" },
    { value: "psychic", label: "Psychic" },
    { value: "force", label: "Force" }
];

const DRAGON_BREATH_ELEMENTS = ["fire", "cold", "acid", "lightning", "poison"];
const PROTECTION_ELEMENTS = ["fire", "cold", "acid", "lightning", "thunder"];

function getNextInCycle(current: string, list: string[]): string {
    const idx = list.findIndex((e) => e.toLowerCase() === current.toLowerCase());
    return list[(idx + 1) % list.length];
}

export function KmpVitalsStatusStrip({ onOpenShortRest }: { onOpenShortRest?: () => void } = {}) {
    const { state, sheet, viewModel, executeInstantRoll, openRollComposer } = useKmpCharacter();
    const [hpPopoverOpen, setHpPopoverOpen] = useState(false);
    const [hpPopoverTab, setHpPopoverTab] = useState<"damage" | "heal" | "temp">("damage");
    const [mobileVitalsOpen, setMobileVitalsOpen] = useState(false);
    const [desktopStatusOpen, setDesktopStatusOpen] = useState(false);
    const [mobileStatusOpen, setMobileStatusOpen] = useState(false);
    const [desktopPortentOpen, setDesktopPortentOpen] = useState(false);
    const [mobilePortentOpen, setMobilePortentOpen] = useState(false);
    const [statusSearch, setStatusSearch] = useState("");
    const [amountInput, setAmountInput] = useState<string>("5");
    const [damageType, setDamageType] = useState<string>("physical");

    const character = state?.character;

    const groupedModifiers = useMemo(() => {
        const raw: any[] = state?.activeModifiers || character?.activeModifiers || [];
        const map: Record<string, { sourceId: string; sourceName: string; expiresOn: string; modifiers: any[] }> = {};
        for (const am of raw) {
            if (!am?.sourceId) continue;
            if (!map[am.sourceId]) {
                map[am.sourceId] = {
                    sourceId: am.sourceId,
                    sourceName: am.sourceName || am.sourceId,
                    expiresOn: am.expiresOn || "manual_disable",
                    modifiers: []
                };
            }
            if (am.modifier) map[am.sourceId].modifiers.push(am.modifier);
        }
        return Object.values(map);
    }, [state?.activeModifiers, character?.activeModifiers]);

    if (!character) return null;

    const parsedAmount = (() => {
        const n = parseInt(amountInput, 10);
        return Number.isFinite(n) && n > 0 ? n : 0;
    })();

    const hpCurrent: number = character.hpCurrent ?? 0;
    const effectiveMaxHp: number = viewModel?.getEffectiveMaxHp?.() ?? character.hpMax ?? 10;
    const tempHp: number = character.tempHp ?? 0;
    const hpPercent = effectiveMaxHp > 0 ? Math.min(100, Math.max(0, (hpCurrent / effectiveMaxHp) * 100)) : 0;
    const isDying = hpCurrent === 0;
    const isBloodied = hpCurrent > 0 && hpCurrent <= Math.floor(effectiveMaxHp / 2);

    const combatStats = state?.resolvedCombatStats;
    const primarySpellStat = (state?.resolvedSpellcastingStats || [])[0];
    const ac: number = combatStats?.armorClass ?? character.armorClass ?? 10;
    const acBreakdown: string = combatStats?.armorClassBreakdown || `AC ${ac}`;
    const initiative: number = combatStats?.initiative ?? 0;
    const speed: number = combatStats?.speed ?? 30;
    const climbSpeed: number = combatStats?.climbSpeed ?? 0;
    const swimSpeed: number = combatStats?.swimSpeed ?? 0;
    const flySpeed: number = combatStats?.flySpeed ?? 0;
    const inspiration: boolean = !!character.inspiration;
    const exhaustion: number = character.exhaustion ?? 0;
    const deathSaveSuccess: number = character.deathSaveSuccess ?? 0;
    const deathSaveFailure: number = character.deathSaveFailure ?? 0;

    const charClasses: any[] = character.classes || [];

    const activeConditions: any[] = state?.resolvedConditions || [];
    const activeConditionIds = new Set(
        activeConditions.map((c: any) => String(c.condition?.id || c.conditionId || "").toLowerCase())
    );
    const concentrationSpell = (state?.resolvedSpells || []).find((s: any) => s.isConcentrating);
    const concSpellName = concentrationSpell?.spell?.name || sheet?.concentrationSpellName;
    const concFollowUpAction = (state?.actions || []).find((a: any) => a.actionCategory === "concentration");
    const ongoingActions: any[] = (state?.actions || []).filter((a: any) => a.actionCategory === "ongoing");
    const activeCompanion = state?.activeCompanion;
    const isWildShapeOrStarry = activeCompanion?.isWildShape || activeCompanion?.id?.startsWith("starry-");

    const isDraconicFlightActive = groupedModifiers.some((g) => g.sourceId.toLowerCase() === "draconic-flight");

    const abjurerCls = charClasses.find(
        (c: any) =>
            String(c.classId).toLowerCase() === "wizard" &&
            (c.level ?? 0) >= 3 &&
            String(c.subclassId || "").toLowerCase().includes("abjurer")
    );
    const intModVal = Math.floor(((character.int ?? 10) - 10) / 2);
    const arcaneWardMax = abjurerCls ? abjurerCls.level * 2 + Math.max(0, intModVal) : 0;
    const arcaneWardCur = abjurerCls
        ? Math.max(0, Math.min(arcaneWardMax, character.proficiencies?.arcaneWardHp ?? arcaneWardMax))
        : 0;

    const divinerCls = charClasses.find(
        (c: any) =>
            String(c.classId).toLowerCase() === "wizard" &&
            (c.level ?? 0) >= 3 &&
            String(c.subclassId || "").toLowerCase().includes("diviner")
    );
    const portentDice: number[] = Array.isArray(character.proficiencies?.portentDice)
        ? character.proficiencies.portentDice
        : [];
    const portentUsedDice: number[] = Array.isArray(character.proficiencies?.portentUsedDice)
        ? character.proficiencies.portentUsedDice
        : [];

    const resolvedSkills: any[] = state?.resolvedSkills || [];
    const athleticsMod = resolvedSkills.find((s) => s.key === "athletics")?.total ?? 0;
    const acrobaticsMod = resolvedSkills.find((s) => s.key === "acrobatics")?.total ?? 0;
    const bestEscapeSkill = acrobaticsMod > athleticsMod ? "acrobatics" : "athletics";
    const bestEscapeLabel = acrobaticsMod > athleticsMod ? "Acrobatics" : "Athletics";

    const filteredConditions = CONDITIONS_LIST.filter(
        (c) =>
            c.name.toLowerCase().includes(statusSearch.toLowerCase()) ||
            c.desc.toLowerCase().includes(statusSearch.toLowerCase())
    );

    const handleApplyDamage = () => {
        if (parsedAmount <= 0) return;
        viewModel?.takeDamage(parsedAmount, damageType);
        setAmountInput("5");
    };

    const handleApplyHeal = () => {
        if (parsedAmount <= 0) return;
        viewModel?.heal(parsedAmount);
        setAmountInput("5");
    };

    const handleApplyTempHp = () => {
        if (parsedAmount <= 0) return;
        viewModel?.setTempHp(Math.max(tempHp, parsedAmount));
        setAmountInput("5");
    };

    const hasStatusRow =
        !!concSpellName ||
        ongoingActions.length > 0 ||
        isWildShapeOrStarry ||
        activeConditions.length > 0 ||
        groupedModifiers.length > 0 ||
        !!abjurerCls ||
        !!divinerCls ||
        exhaustion > 0;

    const renderHpControlsBody = (includeRestButtons: boolean) => {
        const handleSubmitHpMode = () => {
            if (parsedAmount <= 0) return;
            if (hpPopoverTab === "damage") handleApplyDamage();
            else if (hpPopoverTab === "heal") handleApplyHeal();
            else handleApplyTempHp();
        };

        // Live Resistance / Immunity / Vulnerability, Ward & Temp HP Absorption, and Concentration DC Preview
        const damagePreview = (() => {
            if (hpPopoverTab !== "damage" || parsedAmount <= 0) return null;
            const dmgLower = damageType.toLowerCase();
            const isPhysical = ["physical", "bludgeoning", "piercing", "slashing"].includes(dmgLower);

            const hasHam = (character.feats || []).some(
                (f: any) => String(f?.id || "").toLowerCase() === "heavy-armor-master"
            );
            const wearingHeavy = (character.inventory || []).some(
                (inv: any) =>
                    inv?.equipped &&
                    String(inv?.item?.type || inv?.item?.category || "").toLowerCase().includes("heavy")
            );
            const pb = combatStats?.proficiencyBonus ?? 2;
            const hamReduction = hasHam && wearingHeavy && isPhysical ? pb : 0;
            const afterHam = Math.max(0, parsedAmount - hamReduction);

            const manualImm: string[] = Array.isArray(character.immunities)
                ? character.immunities.map((s: string) => s.toLowerCase())
                : [];
            const autoImm = getAutomaticImmunities(character);
            const isImmune =
                manualImm.some((t) => t === dmgLower || t === "all" || (isPhysical && t === "physical")) ||
                autoImm.some((a) => a.type === dmgLower || a.type === "all");

            const manualRes: string[] = Array.isArray(character.resistances)
                ? character.resistances.map((s: string) => s.toLowerCase())
                : [];
            const autoRes = getAutomaticResistances(character, activeConditions);
            const matchedAutoRes = autoRes.find(
                (r) =>
                    r.type === dmgLower ||
                    r.type === "all" ||
                    (isPhysical && r.type === "physical") ||
                    (dmgLower === "physical" && ["bludgeoning", "piercing", "slashing"].includes(r.type)) ||
                    (r.type === "all (except force)" && dmgLower !== "force") ||
                    (r.type === "all (except psychic & radiant)" &&
                        dmgLower !== "psychic" &&
                        dmgLower !== "radiant")
            );
            const isResistant =
                !isImmune &&
                (manualRes.some(
                    (t) =>
                        t === dmgLower ||
                        t === "all" ||
                        (isPhysical && t === "physical") ||
                        (dmgLower === "physical" && ["bludgeoning", "piercing", "slashing"].includes(t))
                ) ||
                    !!matchedAutoRes);

            const manualVuln: string[] = Array.isArray(character.vulnerabilities)
                ? character.vulnerabilities.map((s: string) => s.toLowerCase())
                : [];
            const isVulnerable =
                !isImmune &&
                manualVuln.some((t) => t === dmgLower || t === "all" || (isPhysical && t === "physical"));

            const isUncannyDodge = groupedModifiers.some(
                (g) => g.sourceId.toLowerCase() === "uncanny-dodge"
            );

            let effectiveDmg = isImmune ? 0 : afterHam;
            if (!isImmune && isResistant && effectiveDmg > 0) effectiveDmg = Math.floor(effectiveDmg / 2);
            if (!isImmune && isVulnerable && effectiveDmg > 0) effectiveDmg *= 2;
            if (!isImmune && isUncannyDodge && effectiveDmg > 0) effectiveDmg = Math.floor(effectiveDmg / 2);

            let rem = effectiveDmg;
            const wardAbsorbed = arcaneWardCur > 0 && rem > 0 ? Math.min(rem, arcaneWardCur) : 0;
            rem -= wardAbsorbed;
            const damageForConc = rem; // Damage remaining after Arcane Ward triggers Concentration
            const tempAbsorbed = tempHp > 0 && rem > 0 ? Math.min(rem, tempHp) : 0;
            rem -= tempAbsorbed;
            const hpLost = rem;
            const nextHp = Math.max(0, hpCurrent - hpLost);
            const concDc = concSpellName && damageForConc > 0 ? Math.max(10, Math.floor(damageForConc / 2)) : null;

            const modifierTags: string[] = [];
            if (hamReduction > 0) modifierTags.push(`-${hamReduction} Heavy Armor Master`);
            if (isImmune) modifierTags.push("Immune → 0");
            else if (isResistant) modifierTags.push(`Resistant${matchedAutoRes ? ` (${matchedAutoRes.source})` : ""}`);
            if (isVulnerable) modifierTags.push("Vulnerable ×2");
            if (isUncannyDodge) modifierTags.push("Uncanny Dodge ÷2");

            return {
                effectiveDmg,
                wardAbsorbed,
                tempAbsorbed,
                hpLost,
                nextHp,
                concDc,
                isImmune,
                isResistant,
                isVulnerable,
                modifierTags
            };
        })();

        return (
            <div className="space-y-3.5">
                {/* HP Readout + Bar */}
                <div className="space-y-1.5">
                    <div className="flex items-baseline justify-between">
                        <span className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
                            Hit Points
                        </span>
                        <div className="flex items-baseline gap-1.5 font-mono tabular-nums">
                            <span
                                className={cn(
                                    "text-xl font-bold",
                                    isDying
                                        ? "text-destructive"
                                        : isBloodied
                                          ? "text-amber-600 dark:text-amber-400"
                                          : "text-foreground"
                                )}
                            >
                                {hpCurrent}
                            </span>
                            <span className="text-xs text-muted-foreground">/ {effectiveMaxHp}</span>
                            {tempHp > 0 && (
                                <Badge variant="secondary" className="text-[11px] font-mono text-sky-600 dark:text-sky-400">
                                    +{tempHp} Temp
                                </Badge>
                            )}
                        </div>
                    </div>
                    <div className="h-2 w-full rounded-full bg-muted overflow-hidden">
                        <div
                            className={cn(
                                "h-full transition-all duration-300",
                                isDying ? "bg-destructive" : isBloodied ? "bg-amber-500" : "bg-emerald-500"
                            )}
                            style={{ width: `${hpPercent}%` }}
                        />
                    </div>
                </div>

                {/* Focused Segmented Mode Switcher: Damage | Heal | Temp HP */}
                <div className="grid grid-cols-3 gap-1 p-1 rounded-lg bg-muted/70 border border-border/70">
                    {(
                        [
                            { id: "damage", label: "Damage" },
                            { id: "heal", label: "Heal" },
                            { id: "temp", label: "Temp HP" }
                        ] as const
                    ).map((tab) => (
                        <button
                            key={tab.id}
                            type="button"
                            onClick={() => setHpPopoverTab(tab.id)}
                            className={cn(
                                "py-1.5 rounded-md text-xs font-semibold transition-all",
                                hpPopoverTab === tab.id
                                    ? tab.id === "damage"
                                        ? "bg-destructive text-white shadow-xs"
                                        : tab.id === "heal"
                                          ? "bg-emerald-600 text-white shadow-xs"
                                          : "bg-sky-600 text-white shadow-xs"
                                    : "text-muted-foreground hover:text-foreground"
                            )}
                        >
                            {tab.label}
                        </button>
                    ))}
                </div>

                {/* Amount + Conditional Damage Type + Primary Apply */}
                <div className="space-y-2">
                    <div className={cn("grid gap-2", hpPopoverTab === "damage" ? "grid-cols-5" : "grid-cols-1")}>
                        <Input
                            type="number"
                            inputMode="numeric"
                            min={1}
                            value={amountInput}
                            onFocus={(e) => e.currentTarget.select()}
                            onChange={(e) => setAmountInput(e.target.value)}
                            onKeyDown={(e) => {
                                if (e.key === "Enter") handleSubmitHpMode();
                            }}
                            placeholder="Amount"
                            className={cn(
                                "h-9 font-mono text-center font-bold tabular-nums",
                                hpPopoverTab === "damage" && "col-span-2"
                            )}
                        />
                        {hpPopoverTab === "damage" && (
                            <select
                                value={damageType}
                                onChange={(e) => setDamageType(e.target.value)}
                                aria-label="Damage type"
                                className="col-span-3 h-9 rounded-md border border-input bg-background px-2.5 text-xs font-medium text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
                            >
                                {DAMAGE_TYPES.map((t) => (
                                    <option key={t.value} value={t.value}>
                                        {t.label}
                                    </option>
                                ))}
                            </select>
                        )}
                    </div>

                    {/* Live Damage / Heal / Temp HP Outcome Preview */}
                    {damagePreview && (
                        <div className="p-2 rounded-lg bg-muted/60 border border-border/80 space-y-1 text-[11px]">
                            <div className="flex items-center justify-between gap-2 flex-wrap">
                                <span className="font-mono text-muted-foreground">
                                    {parsedAmount} {damageType}
                                    {damagePreview.effectiveDmg !== parsedAmount && (
                                        <>
                                            {" → "}
                                            <strong className="text-foreground">{damagePreview.effectiveDmg}</strong>
                                        </>
                                    )}
                                </span>
                                <span
                                    className={cn(
                                        "font-mono font-bold tabular-nums",
                                        damagePreview.nextHp === 0 && hpCurrent > 0
                                            ? "text-destructive"
                                            : "text-foreground"
                                    )}
                                >
                                    HP: {hpCurrent} → {damagePreview.nextHp}
                                    {damagePreview.nextHp === 0 && hpCurrent > 0 ? " (0 HP!)" : ""}
                                </span>
                            </div>

                            {damagePreview.modifierTags.length > 0 && (
                                <div className="flex flex-wrap gap-1">
                                    {damagePreview.modifierTags.map((tag, idx) => (
                                        <span
                                            key={idx}
                                            className={cn(
                                                "text-[9px] font-semibold px-1.5 py-0.5 rounded-full border",
                                                damagePreview.isImmune
                                                    ? "bg-emerald-500/15 border-emerald-500/40 text-emerald-700 dark:text-emerald-300"
                                                    : damagePreview.isVulnerable
                                                      ? "bg-destructive/15 border-destructive/40 text-destructive"
                                                      : "bg-sky-500/15 border-sky-500/40 text-sky-700 dark:text-sky-300"
                                            )}
                                        >
                                            {tag}
                                        </span>
                                    ))}
                                </div>
                            )}

                            {(damagePreview.wardAbsorbed > 0 || damagePreview.tempAbsorbed > 0) && (
                                <div className="text-[10px] text-muted-foreground font-mono">
                                    {damagePreview.wardAbsorbed > 0 && `Arcane Ward absorbs ${damagePreview.wardAbsorbed}`}
                                    {damagePreview.wardAbsorbed > 0 && damagePreview.tempAbsorbed > 0 && " • "}
                                    {damagePreview.tempAbsorbed > 0 && `Temp HP absorbs ${damagePreview.tempAbsorbed}`}
                                    {damagePreview.hpLost > 0 ? ` • -${damagePreview.hpLost} HP` : " • 0 HP lost"}
                                </div>
                            )}

                            {damagePreview.concDc != null && (
                                <div className="text-[10px] px-1.5 py-1 rounded bg-purple-500/15 border border-purple-500/35 text-purple-800 dark:text-purple-200 font-medium">
                                    ⚡ Triggers <strong>DC {damagePreview.concDc} CON Save</strong> ({concSpellName})
                                </div>
                            )}
                        </div>
                    )}

                    {hpPopoverTab === "heal" && parsedAmount > 0 && (
                        <div className="px-2 py-1.5 rounded-lg bg-emerald-500/10 border border-emerald-500/30 flex items-center justify-between text-[11px] font-mono text-emerald-800 dark:text-emerald-300">
                            <span>Healing Preview</span>
                            <strong>
                                {hpCurrent} → {Math.min(effectiveMaxHp, hpCurrent + parsedAmount)} / {effectiveMaxHp} HP
                            </strong>
                        </div>
                    )}

                    {hpPopoverTab === "temp" && parsedAmount > 0 && tempHp > 0 && (
                        <div className="px-2 py-1.5 rounded-lg bg-sky-500/10 border border-sky-500/30 text-[10px] text-sky-800 dark:text-sky-300">
                            {parsedAmount > tempHp
                                ? `Replaces current ${tempHp} Temp HP with ${parsedAmount} Temp HP (Temp HP doesn't stack).`
                                : `Current ${tempHp} Temp HP is higher — will stay at ${tempHp}.`}
                        </div>
                    )}

                    <Button
                        type="button"
                        size="sm"
                        variant={hpPopoverTab === "damage" ? "destructive" : "default"}
                        onClick={handleSubmitHpMode}
                        disabled={parsedAmount <= 0}
                        className={cn(
                            "w-full h-9 text-xs font-semibold",
                            hpPopoverTab === "heal" && "bg-emerald-600 hover:bg-emerald-500 text-white",
                            hpPopoverTab === "temp" && "bg-sky-600 hover:bg-sky-500 text-white"
                        )}
                    >
                        {hpPopoverTab === "damage"
                            ? damagePreview && damagePreview.effectiveDmg !== parsedAmount
                                ? `Take ${damagePreview.effectiveDmg} Effective ${damageType} Damage`
                                : `Take ${parsedAmount || 0} ${damageType} Damage`
                            : hpPopoverTab === "heal"
                              ? `Heal +${parsedAmount || 0} HP`
                              : `Set ${parsedAmount || 0} Temporary HP`}
                    </Button>
                </div>

                {tempHp > 0 && (
                    <div className="flex items-center justify-between text-xs text-muted-foreground">
                        <span>Current Temporary HP: {tempHp}</span>
                        <button
                            type="button"
                            onClick={() => viewModel?.setTempHp(0)}
                            className="text-[11px] font-medium text-muted-foreground hover:text-foreground underline"
                        >
                            Clear Temp HP
                        </button>
                    </div>
                )}

                {/* Death Saves (only shown when dying or tracking saves) */}
                {(isDying || deathSaveSuccess > 0 || deathSaveFailure > 0) && (
                    <>
                        <Separator />
                        <div className="p-2.5 rounded-xl bg-destructive/5 border border-destructive/20 space-y-2">
                            <div className="flex items-center justify-between">
                                <span className="text-xs font-semibold text-destructive flex items-center gap-1.5">
                                    <Skull className="w-3.5 h-3.5" />
                                    Death Saves
                                </span>
                                <Button
                                    type="button"
                                    size="sm"
                                    variant="destructive"
                                    onClick={() =>
                                        openRollComposer({
                                            rollType: "death_save",
                                            targetId: "death_save",
                                            label: "Death Saving Throw"
                                        })
                                    }
                                    className="h-7 text-[11px] px-2.5"
                                >
                                    Roll Death Save
                                </Button>
                            </div>
                            <div className="flex items-center justify-between text-[11px]">
                                <div className="flex items-center gap-1.5">
                                    <span className="text-muted-foreground font-medium">Pass</span>
                                    {[1, 2, 3].map((i) => (
                                        <button
                                            key={`ds-s-${i}`}
                                            type="button"
                                            onClick={() =>
                                                viewModel?.setDeathSaves(
                                                    deathSaveSuccess === i ? i - 1 : i,
                                                    deathSaveFailure
                                                )
                                            }
                                            className={cn(
                                                "w-4 h-4 rounded-full border transition-colors",
                                                i <= deathSaveSuccess
                                                    ? "bg-emerald-500 border-emerald-500"
                                                    : "border-muted-foreground/40 hover:border-emerald-500"
                                            )}
                                        />
                                    ))}
                                </div>
                                <div className="flex items-center gap-1.5">
                                    <span className="text-muted-foreground font-medium">Fail</span>
                                    {[1, 2, 3].map((i) => (
                                        <button
                                            key={`ds-f-${i}`}
                                            type="button"
                                            onClick={() =>
                                                viewModel?.setDeathSaves(
                                                    deathSaveSuccess,
                                                    deathSaveFailure === i ? i - 1 : i
                                                )
                                            }
                                            className={cn(
                                                "w-4 h-4 rounded-full border transition-colors",
                                                i <= deathSaveFailure
                                                    ? "bg-destructive border-destructive"
                                                    : "border-muted-foreground/40 hover:border-destructive"
                                            )}
                                        />
                                    ))}
                                </div>
                            </div>
                        </div>
                    </>
                )}

                {includeRestButtons && (
                    <>
                        <Separator />
                        <div className="grid grid-cols-2 gap-2">
                            <Button
                                type="button"
                                variant="outline"
                                size="sm"
                                onClick={() => {
                                    setMobileVitalsOpen(false);
                                    if (onOpenShortRest) {
                                        onOpenShortRest();
                                    } else {
                                        viewModel?.shortRest();
                                    }
                                }}
                                className="h-9 text-xs gap-1.5"
                            >
                                <Sun className="w-3.5 h-3.5 text-amber-500" />
                                Short Rest
                            </Button>
                            <Button
                                type="button"
                                variant="outline"
                                size="sm"
                                onClick={() => {
                                    viewModel?.longRest();
                                    setMobileVitalsOpen(false);
                                }}
                                className="h-9 text-xs gap-1.5"
                            >
                                <Moon className="w-3.5 h-3.5 text-indigo-400" />
                                Long Rest
                            </Button>
                        </div>
                    </>
                )}
            </div>
        );
    };

    const renderStatusPopover = (open: boolean, setOpen: (v: boolean) => void) => (
        <Popover open={open} onOpenChange={setOpen}>
            <PopoverTrigger asChild>
                <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    className="h-7 px-2.5 text-[11px] font-medium gap-1 rounded-full border-dashed text-muted-foreground hover:text-foreground"
                >
                    <Plus className="w-3 h-3" />
                    Status
                </Button>
            </PopoverTrigger>
            <PopoverContent align="end" className="w-80 p-3 space-y-3">
                <div className="flex items-center justify-between">
                    <span className="text-xs font-semibold text-foreground">Conditions &amp; Exhaustion</span>
                    <div className="flex items-center gap-1 text-[11px]">
                        <span className="text-muted-foreground mr-1">Exh</span>
                        <Button
                            type="button"
                            variant="outline"
                            size="icon"
                            className="h-6 w-6"
                            disabled={exhaustion <= 0}
                            onClick={() => viewModel?.setExhaustion(Math.max(0, exhaustion - 1))}
                        >
                            <Minus className="w-3 h-3" />
                        </Button>
                        <span className="font-mono font-bold w-5 text-center tabular-nums">{exhaustion}</span>
                        <Button
                            type="button"
                            variant="outline"
                            size="icon"
                            className="h-6 w-6"
                            disabled={exhaustion >= 6}
                            onClick={() => viewModel?.setExhaustion(Math.min(6, exhaustion + 1))}
                        >
                            <Plus className="w-3 h-3" />
                        </Button>
                    </div>
                </div>

                <div className="relative">
                    <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-2.5 top-2.5" />
                    <Input
                        value={statusSearch}
                        onChange={(e) => setStatusSearch(e.target.value)}
                        placeholder="Search conditions..."
                        className="h-8 pl-8 text-xs"
                    />
                </div>

                <ScrollArea className="h-60 pr-2">
                    <div className="space-y-1">
                        {filteredConditions.map((cond) => {
                            const isActive = activeConditionIds.has(cond.id.toLowerCase());
                            return (
                                <button
                                    key={cond.id}
                                    type="button"
                                    onClick={() => viewModel?.toggleCondition(cond.name)}
                                    className={cn(
                                        "w-full text-left px-2.5 py-2 rounded-lg border text-xs transition-colors flex items-start justify-between gap-2",
                                        isActive
                                            ? "bg-destructive/10 border-destructive/30 text-foreground"
                                            : "bg-transparent border-transparent hover:bg-muted/70 text-foreground"
                                    )}
                                >
                                    <div className="min-w-0">
                                        <div className="font-semibold leading-tight">{cond.name}</div>
                                        <div className="text-[11px] text-muted-foreground leading-snug mt-0.5">
                                            {cond.desc}
                                        </div>
                                    </div>
                                    {isActive && <Check className="w-3.5 h-3.5 text-destructive shrink-0 mt-0.5" />}
                                </button>
                            );
                        })}
                    </div>
                </ScrollArea>
            </PopoverContent>
        </Popover>
    );

    const renderStatusChips = (portentOpen: boolean, setPortentOpen: (open: boolean) => void) => (
        <div className="flex flex-wrap items-center gap-1.5">
            {/* Concentration Chip */}
            {concSpellName && (
                <div className="inline-flex items-center gap-1.5 pl-2.5 pr-1 py-0.5 rounded-full bg-violet-500/10 border border-violet-500/30 text-violet-700 dark:text-violet-300 text-[11px] font-medium">
                    <Sparkles className="w-3 h-3 text-violet-500 shrink-0" />
                    <span>
                        Conc: <strong>{concSpellName}</strong>
                    </span>
                    {concFollowUpAction && (
                        <button
                            type="button"
                            onClick={() =>
                                executeInstantRoll({
                                    rollType: "concentration",
                                    targetId: concFollowUpAction.id,
                                    label: concFollowUpAction.name
                                })
                            }
                            className="px-1.5 py-0.5 rounded-full bg-violet-600 hover:bg-violet-500 text-white text-[10px] font-semibold transition-colors"
                            title={`Activate ${concFollowUpAction.name} (0 slots)`}
                        >
                            Trigger
                        </button>
                    )}
                    {concentrationSpell?.spell && (
                        <button
                            type="button"
                            onClick={() =>
                                viewModel?.setConcentration(concentrationSpell.spell.id, concentrationSpell.spell.name)
                            }
                            className="p-0.5 rounded-full hover:bg-violet-500/20"
                            title="Drop Concentration"
                        >
                            <X className="w-3 h-3" />
                        </button>
                    )}
                </div>
            )}

            {/* Non-Concentration Ongoing Actions (Searing Smite, Regenerate, Cordon of Arrows, Faithful Hound) */}
            {ongoingActions.map((act: any) => (
                <button
                    key={act.id}
                    type="button"
                    onClick={() =>
                        executeInstantRoll({
                            rollType: "ongoing",
                            targetId: act.id,
                            label: act.name
                        })
                    }
                    className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-amber-500/10 hover:bg-amber-500/20 border border-amber-500/30 text-amber-800 dark:text-amber-300 text-[11px] font-medium transition-colors"
                    title={act.breakdown}
                >
                    <Flame className="w-3 h-3 text-amber-500" />
                    {act.name}
                </button>
            ))}

            {/* Active Wild Shape / Starry Form Chip */}
            {isWildShapeOrStarry && (
                <div className="inline-flex items-center gap-1.5 pl-2.5 pr-1 py-0.5 rounded-full bg-emerald-500/10 border border-emerald-500/30 text-emerald-700 dark:text-emerald-300 text-[11px] font-medium">
                    <span>
                        {activeCompanion.isWildShape ? "Wild Shape:" : "Starry Form:"}{" "}
                        <strong>{activeCompanion.name.replace(/^(Wild Shape|Starry Form):\s*/i, "")}</strong>
                    </span>
                    <button
                        type="button"
                        onClick={() => viewModel?.setCompanionForm(null)}
                        className="px-1.5 py-0.5 rounded-full bg-emerald-600/15 hover:bg-emerald-600/25 text-[10px] font-semibold"
                    >
                        End
                    </button>
                </div>
            )}

            {/* Abjurer Arcane Ward Chip */}
            {abjurerCls && (
                <span
                    className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-sky-500/10 border border-sky-500/30 text-sky-700 dark:text-sky-300 text-[11px] font-mono font-semibold tabular-nums"
                    title="Abjurer Arcane Ward absorbs incoming damage before Temp HP and HP"
                >
                    <Shield className="w-3 h-3 text-sky-500" />
                    Ward {arcaneWardCur}/{arcaneWardMax}
                </span>
            )}

            {/* Diviner Portent Dice Interactive Popover */}
            {divinerCls && (
                <Popover open={portentOpen} onOpenChange={setPortentOpen}>
                    <PopoverTrigger asChild>
                        <button
                            type="button"
                            className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-violet-500/10 hover:bg-violet-500/20 border border-violet-500/35 text-violet-700 dark:text-violet-300 text-[11px] font-medium transition-colors"
                            title="Manage Diviner Portent Dice — set physical rolls or mark dice used"
                        >
                            <Sparkles className="w-3 h-3 text-violet-500 shrink-0" />
                            <span>Portent</span>
                            {portentDice.length === 0 && portentUsedDice.length === 0 ? (
                                <span className="text-[10px] opacity-75 italic">Set dice</span>
                            ) : (
                                <span className="inline-flex items-center gap-1 font-mono tabular-nums">
                                    {portentDice.map((val, idx) => (
                                        <span
                                            key={`chip-av-${idx}`}
                                            className={cn(
                                                "px-1.5 py-0 rounded font-bold text-[11px]",
                                                val === 20
                                                    ? "bg-emerald-500/20 text-emerald-700 dark:text-emerald-300"
                                                    : val === 1
                                                      ? "bg-rose-500/20 text-rose-700 dark:text-rose-300"
                                                      : "bg-violet-500/20 text-violet-800 dark:text-violet-200"
                                            )}
                                        >
                                            {val}
                                        </span>
                                    ))}
                                    {portentUsedDice.map((val, idx) => (
                                        <span
                                            key={`chip-used-${idx}`}
                                            className="px-1 py-0 rounded text-[10px] line-through opacity-55 bg-muted text-muted-foreground"
                                        >
                                            {val}
                                        </span>
                                    ))}
                                </span>
                            )}
                        </button>
                    </PopoverTrigger>
                    <PopoverContent align="start" className="w-80">
                        <KmpPortentEditorPanel onClose={() => setPortentOpen(false)} />
                    </PopoverContent>
                </Popover>
            )}

            {/* Exhaustion Chip (when > 0) */}
            {exhaustion > 0 && (
                <div className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-destructive/10 border border-destructive/30 text-destructive text-[11px] font-semibold">
                    <AlertTriangle className="w-3 h-3" />
                    Exhaustion {exhaustion} (-{exhaustion * 2} d20, -{exhaustion * 5} ft)
                </div>
            )}

            {/* Active Conditions Chips */}
            {activeConditions.map((acItem: any) => {
                const cId = String(acItem.condition?.id || acItem.conditionId || "").toLowerCase();
                const cName = acItem.condition?.name || acItem.conditionName || cId;
                const canEscape = cId === "grappled" || cId === "restrained";
                return (
                    <div
                        key={cId}
                        className="inline-flex items-center gap-1 pl-2.5 pr-1 py-0.5 rounded-full bg-destructive/10 border border-destructive/30 text-destructive text-[11px] font-medium"
                    >
                        <span>{cName}</span>
                        {canEscape && (
                            <button
                                type="button"
                                onClick={() =>
                                    executeInstantRoll({
                                        rollType: "skill",
                                        targetId: bestEscapeSkill,
                                        label: `Escape ${cName} (${bestEscapeLabel})`
                                    })
                                }
                                className="px-1.5 py-0.5 rounded-full bg-destructive/15 hover:bg-destructive/25 text-[10px] font-semibold"
                            >
                                Escape
                            </button>
                        )}
                        <button
                            type="button"
                            onClick={() => viewModel?.toggleCondition(cName)}
                            className="p-0.5 rounded-full hover:bg-destructive/20"
                            title={`Remove ${cName}`}
                        >
                            <X className="w-3 h-3" />
                        </button>
                    </div>
                );
            })}

            {/* Active Buffs / States Chips */}
            {groupedModifiers.map((src) => {
                const sid = src.sourceId.toLowerCase();
                const variantAction =
                    sid === "enlargereduce"
                        ? {
                              label: src.sourceName.toLowerCase().includes("reduce") ? "Switch Enlarge" : "Switch Reduce",
                              next: src.sourceName.toLowerCase().includes("reduce") ? "enlarge" : "reduce"
                          }
                        : sid === "fire-shield"
                          ? {
                                label: src.sourceName.toLowerCase().includes("chill") ? "Warm" : "Chill",
                                next: src.sourceName.toLowerCase().includes("chill") ? "warm" : "chill"
                            }
                          : sid === "dragons-breath"
                            ? {
                                  label: "Element ↻",
                                  next: getNextInCycle(
                                      DRAGON_BREATH_ELEMENTS.find((e) => src.sourceName.toLowerCase().includes(e)) || "fire",
                                      DRAGON_BREATH_ELEMENTS
                                  )
                              }
                            : sid === "protection-from-energy"
                              ? {
                                    label: "Element ↻",
                                    next: getNextInCycle(
                                        PROTECTION_ELEMENTS.find((e) => src.sourceName.toLowerCase().includes(e)) || "fire",
                                        PROTECTION_ELEMENTS
                                    )
                                }
                              : null;

                return (
                    <div
                        key={src.sourceId}
                        className="inline-flex items-center gap-1 pl-2.5 pr-1 py-0.5 rounded-full bg-muted border border-border text-foreground text-[11px] font-medium"
                    >
                        <span>{src.sourceName}</span>
                        {variantAction && (
                            <button
                                type="button"
                                onClick={() => viewModel?.switchEffectVariant(src.sourceId, variantAction.next)}
                                className="px-1.5 py-0.5 rounded-full bg-background border border-border hover:bg-accent text-[10px] font-semibold"
                            >
                                {variantAction.label}
                            </button>
                        )}
                        <button
                            type="button"
                            onClick={() => viewModel?.deactivateResourceEffect(src.sourceId)}
                            className="p-0.5 rounded-full hover:bg-background/80 text-muted-foreground hover:text-foreground"
                            title={`End ${src.sourceName}`}
                        >
                            <X className="w-3 h-3" />
                        </button>
                    </div>
                );
            })}
        </div>
    );

    return (
        <TooltipProvider delayDuration={200}>
            {/* DESKTOP: Hero Tabletop Vitals & Status Strip */}
            <div className="hidden lg:block rounded-2xl border border-border bg-card shadow-sm px-4 py-3 space-y-2.5">
                <div className="flex items-center justify-between gap-3 flex-wrap">
                    {/* Left: Single Unified HP Pill + Hero Combat Stats */}
                    <div className="flex items-center gap-2.5 min-w-0 flex-wrap">
                        <Popover open={hpPopoverOpen} onOpenChange={setHpPopoverOpen}>
                            <PopoverTrigger asChild>
                                <button
                                    type="button"
                                    className="group flex items-center gap-2.5 px-3.5 py-2 rounded-xl bg-muted/60 hover:bg-muted border border-border hover:border-amber-600/40 transition-colors text-left"
                                    title="Click to apply Damage, Heal, or Temporary HP"
                                >
                                    <Heart
                                        className={cn(
                                            "w-4 h-4 shrink-0",
                                            isDying
                                                ? "text-destructive"
                                                : isBloodied
                                                  ? "text-amber-500 fill-amber-500/20"
                                                  : "text-rose-500 fill-rose-500/20"
                                        )}
                                    />
                                    <div className="space-y-1">
                                        <div className="flex items-baseline gap-1.5 leading-none">
                                            <span className="font-display text-lg font-bold tabular-nums text-foreground">
                                                {hpCurrent}
                                            </span>
                                            <span className="text-xs font-mono text-muted-foreground">
                                                / {effectiveMaxHp} HP
                                            </span>
                                            {tempHp > 0 && (
                                                <span className="text-[11px] font-mono font-semibold text-sky-600 dark:text-sky-400">
                                                    (+{tempHp})
                                                </span>
                                            )}
                                        </div>
                                        <div className="w-32 h-1.5 rounded-full bg-background overflow-hidden">
                                            <div
                                                className={cn(
                                                    "h-full transition-all duration-300",
                                                    isDying ? "bg-destructive" : isBloodied ? "bg-amber-500" : "bg-emerald-500"
                                                )}
                                                style={{ width: `${hpPercent}%` }}
                                            />
                                        </div>
                                    </div>
                                    <span className="text-xs font-mono font-semibold text-muted-foreground group-hover:text-foreground pl-1.5 border-l border-border/70">
                                        ±
                                    </span>
                                </button>
                            </PopoverTrigger>
                            <PopoverContent align="start" className="w-72">
                                {renderHpControlsBody(false)}
                            </PopoverContent>
                        </Popover>

                        <Separator orientation="vertical" className="h-8" />

                        {/* Core Tabletop Stat Blocks: AC, Init, Speed, Spell DC/Atk (for casters), Inspiration */}
                        <div className="flex items-center gap-2 flex-wrap">
                            <Tooltip>
                                <TooltipTrigger asChild>
                                    <div className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-muted/50 border border-border cursor-help">
                                        <Shield className="w-4 h-4 text-primary" />
                                        <div className="flex items-baseline gap-1.5">
                                            <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground">
                                                AC
                                            </span>
                                            <span className="font-display text-base font-bold tabular-nums text-foreground leading-none">
                                                {ac}
                                            </span>
                                        </div>
                                    </div>
                                </TooltipTrigger>
                                <TooltipContent>
                                    <p className="text-xs font-medium">{acBreakdown}</p>
                                </TooltipContent>
                            </Tooltip>

                            <button
                                type="button"
                                onClick={() =>
                                    openRollComposer({
                                        rollType: "initiative",
                                        targetId: "initiative",
                                        label: "Initiative Roll"
                                    })
                                }
                                onContextMenu={(e) => {
                                    e.preventDefault();
                                    executeInstantRoll({
                                        rollType: "initiative",
                                        targetId: "initiative",
                                        label: "Initiative Roll"
                                    });
                                }}
                                title="Click to open Initiative Roll Composer (right-click for quick auto-roll)"
                                className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-muted/50 hover:bg-amber-500/10 hover:border-amber-500/45 border border-border transition-colors"
                            >
                                <Zap className="w-3.5 h-3.5 text-amber-500" />
                                <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground">
                                    Init
                                </span>
                                <span className="font-display text-base font-bold tabular-nums text-foreground leading-none">
                                    {initiative >= 0 ? `+${initiative}` : initiative}
                                </span>
                            </button>

                            <div
                                className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-muted/50 border border-border"
                                title={[
                                    `Walk ${speed} ft`,
                                    climbSpeed > 0 ? `Climb ${climbSpeed} ft` : null,
                                    swimSpeed > 0 ? `Swim ${swimSpeed} ft` : null,
                                    flySpeed > 0 ? `Fly ${flySpeed} ft` : null
                                ]
                                    .filter(Boolean)
                                    .join(" · ")}
                            >
                                <Footprints className="w-3.5 h-3.5 text-muted-foreground" />
                                <span className="font-display text-base font-bold tabular-nums text-foreground leading-none">
                                    {speed}
                                </span>
                                <span className="text-[10px] text-muted-foreground">ft</span>
                                {(flySpeed > 0 || isDraconicFlightActive) && (
                                    <span className="inline-flex items-center gap-0.5 text-[10px] text-emerald-600 dark:text-emerald-400 font-semibold">
                                        <Wind className="w-3 h-3" />
                                        Fly {flySpeed > 0 ? flySpeed : speed}
                                    </span>
                                )}
                            </div>

                            {primarySpellStat && (
                                <div
                                    className="flex items-center gap-2 px-3 py-1.5 rounded-xl bg-violet-500/10 border border-violet-500/30"
                                    title={`${primarySpellStat.className} Spellcasting (${primarySpellStat.ability})`}
                                >
                                    <div className="flex items-baseline gap-1">
                                        <span className="text-[10px] font-semibold uppercase tracking-wider text-violet-700 dark:text-violet-300">
                                            DC
                                        </span>
                                        <span className="font-display text-base font-bold tabular-nums text-violet-900 dark:text-violet-200 leading-none">
                                            {primarySpellStat.saveDC}
                                        </span>
                                    </div>
                                    <span className="text-violet-400/60">·</span>
                                    <div className="flex items-baseline gap-1">
                                        <span className="text-[10px] font-semibold uppercase tracking-wider text-violet-700 dark:text-violet-300">
                                            Atk
                                        </span>
                                        <span className="font-display text-base font-bold tabular-nums text-violet-900 dark:text-violet-200 leading-none">
                                            +{primarySpellStat.attackBonus}
                                        </span>
                                    </div>
                                </div>
                            )}

                            <button
                                type="button"
                                onClick={() => viewModel?.toggleInspiration()}
                                title="Toggle Heroic Inspiration (2024 PHB: Reroll any die)"
                                className={cn(
                                    "flex items-center gap-1 px-2.5 py-1.5 rounded-xl border text-xs font-semibold transition-colors",
                                    inspiration
                                        ? "bg-amber-500/15 border-amber-500/45 text-amber-800 dark:text-amber-300"
                                        : "bg-muted/40 border-border text-muted-foreground hover:text-foreground"
                                )}
                            >
                                <Star className={cn("w-3.5 h-3.5", inspiration && "fill-amber-500 text-amber-500")} />
                                <span className="text-[11px]">Insp</span>
                            </button>
                        </div>
                    </div>

                    {/* Right: + Status Popover */}
                    <div className="flex items-center gap-2 shrink-0">
                        {renderStatusPopover(desktopStatusOpen, setDesktopStatusOpen)}
                    </div>
                </div>

                {/* Second Row: Active Status Chips (only when active) */}
                {hasStatusRow && (
                    <div className="pt-2 border-t border-border/60 flex items-center gap-2 flex-wrap">
                        <span className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mr-1">
                            Active
                        </span>
                        {renderStatusChips(desktopPortentOpen, setDesktopPortentOpen)}
                    </div>
                )}
            </div>

            {/* MOBILE: Ultra-Compact 1-Row Tappable Vitals Bar + Bottom Sheet */}
            <div className="lg:hidden space-y-2">
                <div className="flex items-center justify-between gap-2 px-3 py-2 rounded-2xl bg-card border border-border shadow-xs">
                    <div className="flex items-center gap-2 min-w-0">
                        <button
                            type="button"
                            onClick={() => setMobileVitalsOpen(true)}
                            className="flex items-center gap-1.5 px-2.5 py-1 rounded-xl bg-muted/70 active:scale-[0.98] transition-transform font-mono text-xs font-bold tabular-nums"
                        >
                            <Heart
                                className={cn(
                                    "w-3.5 h-3.5 shrink-0",
                                    isDying ? "text-destructive" : "text-rose-500 fill-rose-500/20"
                                )}
                            />
                            <span className={isDying ? "text-destructive" : "text-foreground"}>
                                {hpCurrent}/{effectiveMaxHp}
                            </span>
                            {tempHp > 0 && <span className="text-sky-600 dark:text-sky-400">+{tempHp}</span>}
                        </button>

                        <span className="flex items-center gap-1 text-xs font-mono font-semibold text-foreground tabular-nums">
                            <Shield className="w-3.5 h-3.5 text-indigo-500" />
                            {ac}
                        </span>

                        <button
                            type="button"
                            onClick={() =>
                                openRollComposer({
                                    rollType: "initiative",
                                    targetId: "initiative",
                                    label: "Initiative Roll"
                                })
                            }
                            className="flex items-center gap-0.5 text-xs font-mono font-semibold text-indigo-600 dark:text-indigo-400 tabular-nums"
                            title="Open Initiative Roll Composer"
                        >
                            <Zap className="w-3.5 h-3.5 text-amber-500" />
                            {initiative >= 0 ? `+${initiative}` : initiative}
                        </button>
                    </div>

                    <div className="flex items-center gap-1 shrink-0">
                        <button
                            type="button"
                            onClick={() => viewModel?.toggleInspiration()}
                            className={cn(
                                "p-1.5 rounded-full border transition-colors",
                                inspiration
                                    ? "bg-amber-500/15 border-amber-500/40 text-amber-500"
                                    : "border-transparent text-muted-foreground"
                            )}
                            title="Heroic Inspiration"
                        >
                            <Star className={cn("w-3.5 h-3.5", inspiration && "fill-amber-500")} />
                        </button>
                        {renderStatusPopover(mobileStatusOpen, setMobileStatusOpen)}
                    </div>
                </div>

                {hasStatusRow && <div className="px-0.5">{renderStatusChips(mobilePortentOpen, setMobilePortentOpen)}</div>}

                {/* Mobile Vitals & Rests Bottom Sheet */}
                <Sheet open={mobileVitalsOpen} onOpenChange={setMobileVitalsOpen}>
                    <SheetContent side="bottom" className="rounded-t-2xl px-5 pb-8 pt-5 max-h-[85dvh] overflow-y-auto">
                        <SheetHeader className="mb-4 text-left">
                            <SheetTitle className="text-base font-bold flex items-center justify-between">
                                <span>{character.name} — Vitals &amp; Rests</span>
                                <span className="text-xs font-mono font-normal text-muted-foreground">
                                    AC {ac} · {speed} ft
                                </span>
                            </SheetTitle>
                        </SheetHeader>
                        {renderHpControlsBody(true)}
                    </SheetContent>
                </Sheet>
            </div>
        </TooltipProvider>
    );
}
