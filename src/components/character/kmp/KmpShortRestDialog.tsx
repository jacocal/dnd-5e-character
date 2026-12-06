"use client";

import React, { useState } from "react";
import { useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogHeader,
    DialogTitle
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Separator } from "@/components/ui/separator";
import { Dices, Heart, Sun, Zap } from "lucide-react";
import { cn } from "@/lib/utils";

interface KmpShortRestDialogProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
}

export function KmpShortRestDialog({ open, onOpenChange }: KmpShortRestDialogProps) {
    const { state, viewModel } = useKmpCharacter();
    const character = state?.character;
    const [selectedClassId, setSelectedClassId] = useState<string>("");
    const [physicalRoll, setPhysicalRoll] = useState<string>("");

    if (!character) return null;

    const charClasses: any[] = character.classes || [];
    const hpCurrent: number = character.hpCurrent ?? 0;
    const hpMax: number = viewModel?.getEffectiveMaxHp?.() ?? character.hpMax ?? 10;
    const hpPercent = hpMax > 0 ? Math.min(100, Math.max(0, (hpCurrent / hpMax) * 100)) : 0;
    const conMod = Math.floor(((character.con ?? 10) - 10) / 2);

    const hitDiceRemainingTotal = charClasses.reduce(
        (acc: number, c: any) => acc + Math.max(0, (c.level || 1) - (c.hitDiceUsed || 0)),
        0
    );

    const activeClass =
        charClasses.find((c: any) => c.classId === selectedClassId && (c.level || 1) - (c.hitDiceUsed || 0) > 0) ||
        charClasses.find((c: any) => (c.level || 1) - (c.hitDiceUsed || 0) > 0) ||
        charClasses[0];

    const dieSides = activeClass?.hitDie || 8;
    const parsedPhysical = parseInt(physicalRoll.trim(), 10);
    const isValidPhysical = !isNaN(parsedPhysical) && parsedPhysical >= 1 && parsedPhysical <= dieSides;
    const previewHeal = isValidPhysical ? Math.max(1, parsedPhysical + conMod) : null;

    const handleSpendPhysical = () => {
        if (!isValidPhysical || hitDiceRemainingTotal <= 0) return;
        viewModel?.spendHitDie(parsedPhysical, activeClass?.classId || null);
        setPhysicalRoll("");
    };

    const handleSpendDigital = () => {
        if (hitDiceRemainingTotal <= 0) return;
        viewModel?.spendHitDie(null, activeClass?.classId || null);
    };

    const handleFinishShortRest = () => {
        viewModel?.shortRest();
        onOpenChange(false);
    };

    return (
        <Dialog open={open} onOpenChange={onOpenChange}>
            <DialogContent className="sm:max-w-[420px] w-[95vw]">
                <DialogHeader>
                    <DialogTitle className="flex items-center gap-2 text-base">
                        <Sun className="w-4 h-4 text-amber-500" />
                        Short Rest
                    </DialogTitle>
                    <DialogDescription className="text-xs">
                        Spend Hit Dice to recover HP, then finish your Short Rest to recharge features &amp; Pact Slots.
                    </DialogDescription>
                </DialogHeader>

                <div className="space-y-4 pt-1">
                    {/* Live HP Status */}
                    <div className="space-y-1.5 rounded-xl bg-muted/50 border border-border p-3">
                        <div className="flex items-center justify-between text-xs">
                            <span className="font-semibold text-muted-foreground flex items-center gap-1.5">
                                <Heart className="w-3.5 h-3.5 text-rose-500" />
                                Current Hit Points
                            </span>
                            <span className="font-mono tabular-nums font-bold text-foreground">
                                {hpCurrent} / {hpMax} HP
                            </span>
                        </div>
                        <div className="h-2 w-full rounded-full bg-background overflow-hidden">
                            <div
                                className="h-full bg-emerald-500 transition-all duration-300"
                                style={{ width: `${hpPercent}%` }}
                            />
                        </div>
                    </div>

                    {/* Hit Dice Spending (Physical-First + Digital Fallback) */}
                    <div className="space-y-2.5">
                        <div className="flex items-center justify-between">
                            <span className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                                <Dices className="w-3.5 h-3.5 text-emerald-500" />
                                Hit Dice Pool
                            </span>
                            <Badge variant="secondary" className="font-mono tabular-nums text-[11px]">
                                CON {conMod >= 0 ? `+${conMod}` : conMod}
                            </Badge>
                        </div>

                        {charClasses.length > 0 && (
                            <div className="flex flex-wrap gap-1.5">
                                {charClasses.map((c: any, idx: number) => {
                                    const rem = Math.max(0, (c.level || 1) - (c.hitDiceUsed || 0));
                                    const isSel = (activeClass?.classId || "") === c.classId;
                                    return (
                                        <button
                                            key={c.classId || idx}
                                            type="button"
                                            disabled={rem <= 0}
                                            onClick={() => setSelectedClassId(c.classId)}
                                            className={cn(
                                                "px-2.5 py-1 rounded-lg text-xs font-mono tabular-nums border transition-colors",
                                                isSel && rem > 0
                                                    ? "border-emerald-500/50 bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 font-bold"
                                                    : "border-border text-muted-foreground",
                                                rem <= 0 && "opacity-40 line-through"
                                            )}
                                        >
                                            {c.className || c.classId}: {rem}/{c.level || 1} d{c.hitDie || 8}
                                        </button>
                                    );
                                })}
                            </div>
                        )}

                        {hitDiceRemainingTotal > 0 ? (
                            <div className="space-y-2 pt-1">
                                <div className="flex items-center gap-2">
                                    <Input
                                        type="number"
                                        inputMode="numeric"
                                        min={1}
                                        max={dieSides}
                                        value={physicalRoll}
                                        onFocus={(e) => e.currentTarget.select()}
                                        onChange={(e) => setPhysicalRoll(e.target.value)}
                                        onKeyDown={(e) => {
                                            if (e.key === "Enter") handleSpendPhysical();
                                        }}
                                        placeholder={`Physical d${dieSides} roll (1–${dieSides})`}
                                        className="h-9 flex-1 font-mono tabular-nums text-xs"
                                    />
                                    <Button
                                        type="button"
                                        size="sm"
                                        disabled={!isValidPhysical}
                                        onClick={handleSpendPhysical}
                                        className="h-9 px-3 text-xs font-semibold bg-emerald-600 hover:bg-emerald-500 text-white shrink-0"
                                    >
                                        {previewHeal !== null ? `Heal +${previewHeal}` : "Apply"}
                                    </Button>
                                    <Button
                                        type="button"
                                        size="sm"
                                        variant="outline"
                                        onClick={handleSpendDigital}
                                        title={`Auto-roll 1d${dieSides} ${conMod >= 0 ? `+ ${conMod}` : `- ${Math.abs(conMod)}`}`}
                                        className="h-9 px-2.5 text-xs gap-1 shrink-0"
                                    >
                                        <Zap className="w-3.5 h-3.5 text-amber-500" />
                                        d{dieSides}
                                    </Button>
                                </div>
                            </div>
                        ) : (
                            <p className="text-xs text-muted-foreground italic">
                                No Hit Dice remaining until your next Long Rest.
                            </p>
                        )}
                    </div>

                    <Separator />

                    {/* Complete Short Rest */}
                    <div className="flex items-center justify-end gap-2">
                        <Button
                            type="button"
                            variant="ghost"
                            size="sm"
                            onClick={() => onOpenChange(false)}
                            className="text-xs"
                        >
                            Close
                        </Button>
                        <Button
                            type="button"
                            size="sm"
                            onClick={handleFinishShortRest}
                            className="bg-amber-600 hover:bg-amber-500 text-white text-xs font-semibold gap-1.5"
                        >
                            <Sun className="w-3.5 h-3.5" />
                            Finish Short Rest
                        </Button>
                    </div>
                </div>
            </DialogContent>
        </Dialog>
    );
}
