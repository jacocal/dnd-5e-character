"use client";

import React, { useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { ChevronDown, Eye, Plus, Shield, Sparkles, Swords, X, Zap } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@/components/ui/tooltip";
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogTrigger } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { cn } from "@/lib/utils";

interface KmpFeaturesTabProps {
    section?: "all" | "features" | "triggers";
}

export function KmpFeaturesTab({ section = "all" }: KmpFeaturesTabProps) {
    const { state, viewModel } = useKmpCharacter();
    const character = state?.character;

    if (!character) return null;

    const { feats, traits } = character;
    const raceTraits = traits || [];
    const charFeats = feats || [];
    const classFeatures = state.resolvedFeatures || [];
    const proficiencies = state.resolvedProficiencies;
    const triggerMatrix: any[] = state.activeTriggerMatrix || [];
    const featureChoiceSlots: any[] = state.featureChoiceSlots || [];

    const showFeatures = section === "all" || section === "features";
    const showTriggers = section === "all" || section === "triggers";

    return (
        <div className="space-y-6">
            {/* Class Feature Sub-Choices */}
            {showFeatures && featureChoiceSlots.length > 0 && (
                <section className="space-y-2.5">
                    <div className="flex items-center justify-between gap-2">
                        <h3 className="text-[11px] font-semibold uppercase text-amber-600 dark:text-amber-400 tracking-wider flex items-center gap-1.5">
                            <Zap className="h-3.5 w-3.5" />
                            Class Choices &amp; Loadout ({featureChoiceSlots.length})
                        </h3>
                        <span className="text-[10px] text-muted-foreground hidden sm:inline">
                            Fighting Styles, Invocations, Metamagic &amp; Maneuvers
                        </span>
                    </div>

                    <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5">
                        {featureChoiceSlots.map((slot: any) => (
                            <div
                                key={slot.slotId}
                                className="min-w-0 overflow-hidden p-3 rounded-xl border border-amber-500/30 bg-amber-500/[0.04] space-y-2"
                            >
                                <div className="flex flex-col gap-1.5 min-w-0">
                                    <span className="text-[10px] font-semibold uppercase text-amber-700 dark:text-amber-400 leading-tight break-words">
                                        {slot.sourceClass} (L{slot.unlockLevel}) · {slot.category}
                                    </span>
                                    {slot.selectedOptionSummary && (
                                        <Badge
                                            variant="outline"
                                            className="w-fit max-w-full h-auto py-0.5 px-2 text-[10px] leading-snug whitespace-normal break-words border-amber-500/40 text-amber-800 dark:text-amber-300"
                                        >
                                            {slot.selectedOptionSummary}
                                        </Badge>
                                    )}
                                </div>

                                <Select
                                    value={slot.selectedOptionId || ""}
                                    onValueChange={(optId) => viewModel?.selectFeatureChoice(slot.slotId, optId)}
                                >
                                    <SelectTrigger className="w-full min-w-0 h-8 text-xs font-medium bg-background border-border [&>span]:truncate">
                                        <SelectValue placeholder={`Choose ${slot.category}...`} />
                                    </SelectTrigger>
                                    <SelectContent className="max-h-72 max-w-[calc(100vw-2rem)] sm:max-w-[420px]">
                                        {(slot.options || []).map((opt: any) => (
                                            <SelectItem key={opt.id} value={opt.id} className="whitespace-normal">
                                                <span className="font-semibold">{opt.name}</span>
                                                {opt.effectSummary && (
                                                    <>
                                                        {" — "}
                                                        <span className="text-muted-foreground text-[11px]">
                                                            {opt.effectSummary}
                                                        </span>
                                                    </>
                                                )}
                                            </SelectItem>
                                        ))}
                                    </SelectContent>
                                </Select>

                                {slot.selectedOptionId && (
                                    <p className="text-[11px] text-muted-foreground leading-snug break-words">
                                        {(slot.options || []).find((o: any) => o.id === slot.selectedOptionId)?.description}
                                    </p>
                                )}
                            </div>
                        ))}
                    </div>
                </section>
            )}

            {/* Active Causal Trigger Matrix */}
            {showTriggers && (
                <section className="space-y-2.5">
                    <div className="flex items-center justify-between gap-2">
                        <h3 className="text-[11px] font-semibold uppercase text-indigo-600 dark:text-indigo-400 tracking-wider flex items-center gap-1.5">
                            <Sparkles className="h-3.5 w-3.5" />
                            Active Causal Triggers ({triggerMatrix.length})
                        </h3>
                        <span className="text-[10px] text-muted-foreground hidden sm:inline">
                            Auto-evaluated on attacks, saves &amp; damage
                        </span>
                    </div>

                    {triggerMatrix.length === 0 ? (
                        <p className="text-xs text-muted-foreground italic py-4 text-center border border-dashed border-border rounded-xl">
                            Equip weapons with Masteries or acquire Feats/Features to populate active triggers.
                        </p>
                    ) : (
                        <div className="divide-y divide-border/60 rounded-xl border border-border overflow-hidden bg-background/60">
                            {triggerMatrix.map((trig: any) => (
                                <div
                                    key={trig.id}
                                    className={cn(
                                        "px-3 py-2.5 space-y-1",
                                        trig.isActive === false && "opacity-55"
                                    )}
                                >
                                    <div className="flex items-center justify-between gap-2">
                                        <span className="font-semibold text-xs text-foreground flex items-center gap-1.5">
                                            <Swords className="w-3.5 h-3.5 text-indigo-500 shrink-0" />
                                            {trig.sourceName}
                                        </span>
                                        <Badge
                                            variant="secondary"
                                            className="text-[9px] h-4 px-1.5 text-indigo-700 dark:text-indigo-300 bg-indigo-500/10"
                                        >
                                            {trig.sourceType}
                                        </Badge>
                                    </div>
                                    <div className="text-[11px] font-mono text-amber-700 dark:text-amber-400">
                                        When: {trig.triggerCondition}
                                    </div>
                                    <div className="text-xs text-muted-foreground leading-snug">
                                        {trig.effectSummary}
                                    </div>
                                </div>
                            ))}
                        </div>
                    )}
                </section>
            )}

            {/* Proficiencies */}
            {showFeatures && (
                <section className="space-y-2.5">
                    <div className="flex items-center justify-between">
                        <h3 className="text-[11px] font-semibold uppercase text-muted-foreground tracking-wider flex items-center gap-1.5">
                            <Shield className="h-3.5 w-3.5 text-indigo-500" />
                            Proficiencies
                        </h3>
                        <AddProficiencyDialog viewModel={viewModel} />
                    </div>

                    <div className="bg-background/60 p-3.5 rounded-xl border border-border space-y-3">
                        <ProficiencyGroup
                            title="Armor"
                            items={proficiencies?.armor || []}
                            onRemove={(p) => viewModel.removeManualProficiency("armor", p.name)}
                        />
                        <ProficiencyGroup
                            title="Weapons"
                            items={proficiencies?.weapons || []}
                            onRemove={(p) => viewModel.removeManualProficiency("weapon", p.name)}
                        />
                        <ProficiencyGroup
                            title="Tools"
                            items={proficiencies?.tools || []}
                            onRemove={(p) => viewModel.removeManualProficiency("tool", p.name)}
                        />
                    </div>
                </section>
            )}

            {/* Class Features, Feats & Species Traits */}
            {showFeatures && (
                <>
                    <FeatureSection
                        title="Class Features"
                        icon={Shield}
                        iconColor="text-indigo-500"
                        items={classFeatures}
                        emptyText="No class features resolved."
                    />

                    <FeatureSection
                        title="Feats"
                        icon={Zap}
                        iconColor="text-amber-500"
                        items={charFeats}
                        emptyText="No feats acquired yet."
                    />

                    <FeatureSection
                        title="Species Traits"
                        icon={Eye}
                        iconColor="text-emerald-500"
                        items={raceTraits}
                        emptyText="No species traits."
                    />
                </>
            )}
        </div>
    );
}

function ProficiencyGroup({ title, items, onRemove }: { title: string; items: any[]; onRemove: (item: any) => void }) {
    if (!items || items.length === 0) return null;
    return (
        <div>
            <h4 className="text-[10px] font-semibold text-muted-foreground uppercase tracking-wider mb-1.5">{title}</h4>
            <div className="flex flex-wrap gap-1.5">
                {items.map((p: any, idx) => (
                    <TooltipProvider key={idx}>
                        <Tooltip>
                            <TooltipTrigger asChild>
                                <span
                                    className={cn(
                                        "text-xs font-medium px-2 py-0.5 rounded-md capitalize border inline-flex items-center gap-1",
                                        p.source === "Manual"
                                            ? "bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 border-indigo-500/25"
                                            : "bg-muted/60 text-foreground/85 border-border"
                                    )}
                                >
                                    {p.name}
                                    {p.source === "Manual" && (
                                        <button
                                            type="button"
                                            onClick={(e) => {
                                                e.stopPropagation();
                                                onRemove(p);
                                            }}
                                            className="hover:text-destructive transition-colors"
                                        >
                                            <X className="h-3 w-3" />
                                        </button>
                                    )}
                                </span>
                            </TooltipTrigger>
                            <TooltipContent>
                                <p>Source: {p.source}</p>
                            </TooltipContent>
                        </Tooltip>
                    </TooltipProvider>
                ))}
            </div>
        </div>
    );
}

const PROFICIENCY_OPTIONS: Record<string, { label: string; value: string }[]> = {
    armor: [
        { label: "Light Armor", value: "Light" },
        { label: "Medium Armor", value: "Medium" },
        { label: "Heavy Armor", value: "Heavy" },
        { label: "Shields", value: "Shields" }
    ],
    weapon: [
        { label: "Simple Weapons", value: "Simple" },
        { label: "Martial Weapons", value: "Martial" },
        ...[
            "Dagger",
            "Shortsword",
            "Scimitar",
            "Rapier",
            "Longsword",
            "Greatsword",
            "Handaxe",
            "Battleaxe",
            "Greataxe",
            "Mace",
            "Warhammer",
            "Maul",
            "Quarterstaff",
            "Spear",
            "Javelin",
            "Trident",
            "Halberd",
            "Glaive",
            "Pike",
            "Shortbow",
            "Longbow",
            "Light Crossbow",
            "Hand Crossbow",
            "Heavy Crossbow",
            "Dart",
            "Sling",
            "Whip",
            "Flail",
            "Morningstar",
            "Sickle",
            "Light Hammer",
            "Club",
            "Greatclub"
        ].map((w) => ({ label: w, value: w }))
    ],
    tool: [
        "Alchemist's Supplies",
        "Brewer's Supplies",
        "Calligrapher's Supplies",
        "Carpenter's Tools",
        "Cartographer's Tools",
        "Cobbler's Tools",
        "Cook's Utensils",
        "Glassblower's Tools",
        "Jeweler's Tools",
        "Leatherworker's Tools",
        "Mason's Tools",
        "Painter's Supplies",
        "Potter's Tools",
        "Smith's Tools",
        "Tinker's Tools",
        "Weaver's Tools",
        "Woodcarver's Tools",
        "Disguise Kit",
        "Forgery Kit",
        "Herbalism Kit",
        "Navigator's Tools",
        "Poisoner's Kit",
        "Thieves' Tools"
    ].map((t) => ({ label: t, value: t }))
};

function AddProficiencyDialog({ viewModel }: { viewModel: any }) {
    const [open, setOpen] = useState(false);
    const [type, setType] = useState("tool");
    const [mode, setMode] = useState<"preset" | "custom">("preset");
    const [presetValue, setPresetValue] = useState("");
    const [customValue, setCustomValue] = useState("");

    const handleSave = () => {
        const value = mode === "preset" ? presetValue : customValue;
        if (value.trim()) {
            viewModel.addManualProficiency(type, value.trim());
            setOpen(false);
            setPresetValue("");
            setCustomValue("");
        }
    };

    const currentOptions = PROFICIENCY_OPTIONS[type] || [];

    return (
        <Dialog open={open} onOpenChange={setOpen}>
            <DialogTrigger asChild>
                <Button variant="ghost" size="sm" className="h-6 gap-1 text-[11px] font-semibold text-indigo-600 dark:text-indigo-400">
                    <Plus className="h-3 w-3" /> Add
                </Button>
            </DialogTrigger>
            <DialogContent className="sm:max-w-[425px] w-[95vw]">
                <DialogHeader>
                    <DialogTitle>Add Proficiency</DialogTitle>
                </DialogHeader>
                <div className="grid gap-4 py-4">
                    <div className="grid gap-2">
                        <Label>Type</Label>
                        <Select
                            value={type}
                            onValueChange={(val) => {
                                setType(val);
                                setPresetValue("");
                            }}
                        >
                            <SelectTrigger>
                                <SelectValue />
                            </SelectTrigger>
                            <SelectContent>
                                <SelectItem value="tool">Tool</SelectItem>
                                <SelectItem value="weapon">Weapon</SelectItem>
                                <SelectItem value="armor">Armor</SelectItem>
                            </SelectContent>
                        </Select>
                    </div>

                    <div className="grid gap-2">
                        <Label>Selection Mode</Label>
                        <div className="flex bg-muted p-1 rounded-lg">
                            <button
                                type="button"
                                onClick={() => setMode("preset")}
                                className={cn(
                                    "flex-1 text-xs font-medium py-1.5 rounded-md transition-all",
                                    mode === "preset"
                                        ? "bg-background shadow-xs text-foreground"
                                        : "text-muted-foreground hover:text-foreground"
                                )}
                            >
                                Preset
                            </button>
                            <button
                                type="button"
                                onClick={() => setMode("custom")}
                                className={cn(
                                    "flex-1 text-xs font-medium py-1.5 rounded-md transition-all",
                                    mode === "custom"
                                        ? "bg-background shadow-xs text-foreground"
                                        : "text-muted-foreground hover:text-foreground"
                                )}
                            >
                                Custom
                            </button>
                        </div>
                    </div>

                    {mode === "preset" ? (
                        <div className="grid gap-2">
                            <Label>Choose Proficiency</Label>
                            <Select value={presetValue} onValueChange={setPresetValue}>
                                <SelectTrigger>
                                    <SelectValue placeholder="Select..." />
                                </SelectTrigger>
                                <SelectContent className="max-h-[200px]">
                                    {currentOptions.map((opt) => (
                                        <SelectItem key={opt.value} value={opt.value}>
                                            {opt.label}
                                        </SelectItem>
                                    ))}
                                </SelectContent>
                            </Select>
                        </div>
                    ) : (
                        <div className="grid gap-2">
                            <Label>Name</Label>
                            <Input
                                value={customValue}
                                onChange={(e) => setCustomValue(e.target.value)}
                                placeholder="e.g. Cook's Utensils"
                                onKeyDown={(e) => e.key === "Enter" && handleSave()}
                            />
                        </div>
                    )}

                    <Button onClick={handleSave} disabled={mode === "preset" ? !presetValue : !customValue}>
                        Add Proficiency
                    </Button>
                </div>
            </DialogContent>
        </Dialog>
    );
}

function FeatureSection({ title, icon: Icon, iconColor, items, emptyText }: any) {
    if (!items || items.length === 0) {
        return (
            <section className="space-y-2">
                <h3 className="text-[11px] font-semibold uppercase text-muted-foreground tracking-wider flex items-center gap-1.5">
                    <Icon className={`h-3.5 w-3.5 ${iconColor}`} />
                    {title}
                </h3>
                <p className="text-muted-foreground text-xs italic">{emptyText}</p>
            </section>
        );
    }

    return (
        <section className="space-y-2">
            <h3 className="text-[11px] font-semibold uppercase text-muted-foreground tracking-wider flex items-center gap-1.5">
                <Icon className={`h-3.5 w-3.5 ${iconColor}`} />
                {title} ({items.length})
            </h3>

            <div className="divide-y divide-border/60 border border-border rounded-xl overflow-hidden bg-background/60">
                {items.map((item: any, idx: number) => (
                    <FeatureRow key={idx} item={item} />
                ))}
            </div>
        </section>
    );
}

function FeatureRow({ item }: { item: any }) {
    const [expanded, setExpanded] = useState(false);
    const hasModifiers = item.modifiers && item.modifiers.length > 0;

    return (
        <div>
            <div
                className={cn(
                    "flex items-center justify-between gap-2 px-3 py-2.5 cursor-pointer transition-colors hover:bg-muted/40",
                    expanded && "bg-muted/30"
                )}
                onClick={() => setExpanded(!expanded)}
            >
                <div className="flex items-center gap-2 min-w-0 flex-1">
                    <span className="font-semibold text-sm text-foreground truncate">{item.name}</span>
                    {hasModifiers && (
                        <div className="hidden sm:flex gap-1">
                            {item.modifiers.slice(0, 2).map((mod: any, i: number) => (
                                <span
                                    key={i}
                                    className="text-[10px] font-mono bg-muted px-1.5 py-0.5 rounded text-muted-foreground"
                                >
                                    {mod.target}
                                </span>
                            ))}
                            {item.modifiers.length > 2 && (
                                <span className="text-[10px] text-muted-foreground">+{item.modifiers.length - 2}</span>
                            )}
                        </div>
                    )}
                </div>
                <div className="flex items-center gap-2 shrink-0">
                    {item.level && (
                        <span className="text-[11px] font-mono tabular-nums text-muted-foreground">L{item.level}</span>
                    )}
                    <ChevronDown
                        className={cn(
                            "w-3.5 h-3.5 text-muted-foreground transition-transform duration-150",
                            expanded && "rotate-180"
                        )}
                    />
                </div>
            </div>

            {expanded && (
                <div className="px-3.5 py-3 bg-muted/25 border-t border-border/50 text-sm text-foreground/85 leading-relaxed space-y-2.5">
                    <p className="whitespace-pre-line">{item.description || "No description available."}</p>
                    {hasModifiers && (
                        <div className="pt-2 border-t border-border/50 flex flex-wrap gap-1.5">
                            {item.modifiers.map((mod: any, i: number) => (
                                <Badge key={i} variant="outline" className="text-[11px] font-mono">
                                    {mod.target}: {(mod.value ?? 0) > 0 ? "+" : ""}
                                    {mod.value ?? mod.valueString}
                                </Badge>
                            ))}
                        </div>
                    )}
                </div>
            )}
        </div>
    );
}
