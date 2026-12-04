"use client";

import React, { useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { Upload, FileJson, AlertTriangle, CheckCircle2, Loader2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogHeader,
    DialogTitle,
    DialogTrigger
} from "@/components/ui/dialog";

interface ParsedPreview {
    name: string;
    level: number;
    race: string;
    classSummary: string;
    spellsCount: number;
    itemsCount: number;
    questsCount: number;
    rawJson: string;
}

function parseCharacterPreview(rawText: string): ParsedPreview | null {
    try {
        const parsed = JSON.parse(rawText);
        const char = parsed?.character || parsed?.bundle?.character || parsed;
        if (!char || typeof char !== "object" || typeof char.name !== "string") {
            return null;
        }
        const classes = Array.isArray(char.classes) ? char.classes : [];
        const classSummary =
            parsed?.resolvedSummary?.classSummary ||
            classes
                .map((c: any) => `Lvl ${c.level ?? 1} ${c.className || c.classId || "Class"}`)
                .join(" / ") ||
            `Lvl ${char.level ?? 1} Adventurer`;
        return {
            name: char.name,
            level: Number(char.level ?? classes.reduce((acc: number, c: any) => acc + (c.level || 0), 0)) || 1,
            race: char.raceEntry?.name || char.raceId || "Unknown",
            classSummary,
            spellsCount: Array.isArray(char.spells) ? char.spells.length : 0,
            itemsCount: Array.isArray(char.inventory) ? char.inventory.length : 0,
            questsCount: Array.isArray(char.quests) ? char.quests.length : 0,
            rawJson: rawText
        };
    } catch {
        return null;
    }
}

export function ImportCharacterButton() {
    const router = useRouter();
    const fileInputRef = useRef<HTMLInputElement | null>(null);
    const [open, setOpen] = useState(false);
    const [preview, setPreview] = useState<ParsedPreview | null>(null);
    const [nameOverride, setNameOverride] = useState("");
    const [pasteText, setPasteText] = useState("");
    const [parseError, setParseError] = useState<string | null>(null);
    const [submitting, setSubmitting] = useState(false);
    const [warnings, setWarnings] = useState<string[]>([]);
    const [importedId, setImportedId] = useState<number | null>(null);

    const resetState = () => {
        setPreview(null);
        setNameOverride("");
        setPasteText("");
        setParseError(null);
        setSubmitting(false);
        setWarnings([]);
        setImportedId(null);
    };

    const loadRawJson = (text: string) => {
        setPasteText(text);
        setParseError(null);
        setWarnings([]);
        setImportedId(null);
        if (!text.trim()) {
            setPreview(null);
            return;
        }
        const parsed = parseCharacterPreview(text);
        if (!parsed) {
            setPreview(null);
            setParseError("Invalid character JSON. Upload a .dnd5e.json export bundle or raw Character JSON.");
            return;
        }
        setPreview(parsed);
        setNameOverride(parsed.name);
    };

    const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
        const file = e.target.files?.[0];
        if (!file) return;
        const text = await file.text();
        loadRawJson(text);
        e.target.value = "";
    };

    const handleImport = async () => {
        if (!preview) return;
        setSubmitting(true);
        setParseError(null);
        setWarnings([]);
        try {
            const qs = nameOverride.trim() ? `?name=${encodeURIComponent(nameOverride.trim())}` : "";
            const res = await fetch(`/api/engine/characters/import${qs}`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: preview.rawJson
            });
            const data = await res.json();
            if (!res.ok) {
                throw new Error(data?.error || `Import failed (HTTP ${res.status})`);
            }
            const newId: number = data.importedId ?? data.sheet?.character?.id;
            const importWarnings: string[] = Array.isArray(data.warnings) ? data.warnings : [];
            if (importWarnings.length > 0 && newId) {
                setWarnings(importWarnings);
                setImportedId(newId);
                router.refresh();
            } else if (newId) {
                setOpen(false);
                resetState();
                router.push(`/character/${newId}`);
                router.refresh();
            }
        } catch (err: any) {
            setParseError(err?.message || "Failed to import character");
        } finally {
            setSubmitting(false);
        }
    };

    return (
        <Dialog
            open={open}
            onOpenChange={(next) => {
                setOpen(next);
                if (!next) resetState();
            }}
        >
            <DialogTrigger asChild>
                <Button variant="outline" className="gap-2 font-semibold border-indigo-500/40 text-indigo-700 dark:text-indigo-300">
                    <Upload size={15} className="text-indigo-500" />
                    Import JSON
                </Button>
            </DialogTrigger>
            <DialogContent className="sm:max-w-[500px] w-[95vw]">
                <DialogHeader>
                    <DialogTitle className="flex items-center gap-2">
                        <FileJson className="w-5 h-5 text-indigo-500" />
                        Import Character Backup (JSON)
                    </DialogTitle>
                    <DialogDescription className="text-xs">
                        Restore a portable <code>.dnd5e.json</code> character export as a new hero without overwriting existing characters.
                    </DialogDescription>
                </DialogHeader>

                <div className="space-y-4 py-2">
                    {/* File Picker */}
                    <div className="flex items-center gap-2">
                        <input
                            ref={fileInputRef}
                            type="file"
                            accept=".json,.dnd5e.json,application/json"
                            onChange={handleFileChange}
                            className="hidden"
                        />
                        <Button
                            type="button"
                            variant="outline"
                            className="w-full gap-2 border-dashed border-2 h-11 text-xs font-semibold"
                            onClick={() => fileInputRef.current?.click()}
                        >
                            <Upload className="w-4 h-4 text-indigo-500" />
                            Choose .dnd5e.json File
                        </Button>
                    </div>

                    {/* Or Paste JSON */}
                    <div className="space-y-1">
                        <Label className="text-xs text-slate-500">Or paste JSON directly</Label>
                        <textarea
                            rows={4}
                            value={pasteText}
                            onChange={(e) => loadRawJson(e.target.value)}
                            placeholder='{"schemaVersion":"dnd5e-character-export-v1","character":{...}}'
                            className="w-full rounded-md border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 py-2 text-xs font-mono focus:outline-none focus:ring-2 focus:ring-indigo-500"
                        />
                    </div>

                    {parseError && (
                        <div className="p-2.5 rounded-lg bg-red-50 dark:bg-red-950/40 border border-red-200 dark:border-red-800 text-xs text-red-700 dark:text-red-300 flex items-start gap-2">
                            <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
                            <span>{parseError}</span>
                        </div>
                    )}

                    {/* Parsed Preview Card */}
                    {preview && !importedId && (
                        <div className="p-3 rounded-xl bg-indigo-50/70 dark:bg-indigo-950/30 border border-indigo-200 dark:border-indigo-800 space-y-2.5">
                            <div className="flex items-center justify-between gap-2">
                                <div>
                                    <div className="text-sm font-bold text-slate-900 dark:text-white">{preview.name}</div>
                                    <div className="text-xs text-slate-600 dark:text-slate-300">
                                        {preview.classSummary} • {preview.race}
                                    </div>
                                </div>
                                <div className="text-[11px] font-mono text-right text-slate-600 dark:text-slate-300">
                                    <div>{preview.spellsCount} spells</div>
                                    <div>{preview.itemsCount} items • {preview.questsCount} quests</div>
                                </div>
                            </div>

                            <div className="space-y-1">
                                <Label htmlFor="import-name-override" className="text-xs">
                                    Character Name on Import
                                </Label>
                                <Input
                                    id="import-name-override"
                                    value={nameOverride}
                                    onChange={(e) => setNameOverride(e.target.value)}
                                    placeholder={preview.name}
                                    className="h-8 text-xs"
                                />
                            </div>
                        </div>
                    )}

                    {/* Success with Non-Fatal Warnings */}
                    {importedId && (
                        <div className="p-3 rounded-xl bg-emerald-50 dark:bg-emerald-950/30 border border-emerald-200 dark:border-emerald-800 space-y-2 text-xs">
                            <div className="font-bold text-emerald-700 dark:text-emerald-300 flex items-center gap-1.5">
                                <CheckCircle2 className="w-4 h-4" />
                                Character Imported Successfully (ID #{importedId})
                            </div>
                            {warnings.length > 0 && (
                                <div className="text-amber-800 dark:text-amber-300 space-y-0.5">
                                    <div className="font-semibold">Notes:</div>
                                    <ul className="list-disc pl-4 space-y-0.5">
                                        {warnings.map((w, i) => (
                                            <li key={i}>{w}</li>
                                        ))}
                                    </ul>
                                </div>
                            )}
                            <Button
                                size="sm"
                                className="w-full bg-indigo-600 hover:bg-indigo-500 text-white font-bold"
                                onClick={() => {
                                    const target = importedId;
                                    setOpen(false);
                                    resetState();
                                    router.push(`/character/${target}`);
                                }}
                            >
                                Open Imported Character Sheet →
                            </Button>
                        </div>
                    )}

                    {!importedId && (
                        <Button
                            type="button"
                            disabled={!preview || submitting}
                            onClick={handleImport}
                            className="w-full gap-2 bg-indigo-600 hover:bg-indigo-500 text-white font-bold"
                        >
                            {submitting ? (
                                <>
                                    <Loader2 className="w-4 h-4 animate-spin" />
                                    Importing...
                                </>
                            ) : (
                                <>
                                    <Upload className="w-4 h-4" />
                                    Import Character
                                </>
                            )}
                        </Button>
                    )}
                </div>
            </DialogContent>
        </Dialog>
    );
}
