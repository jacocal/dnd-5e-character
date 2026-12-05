"use client";

import React from "react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import {
    Select,
    SelectContent,
    SelectItem,
    SelectTrigger,
    SelectValue
} from "@/components/ui/select";
import {
    CheckCircle2,
    Copy,
    Dices,
    DoorOpen,
    Eye,
    EyeOff,
    HeartPulse,
    Plus,
    Skull,
    Sparkles,
    Trash2
} from "lucide-react";
import { cn } from "@/lib/utils";
import {
    DRAW_COLOR_SWATCHES,
    SCENE_PRESETS,
    TOKEN_CONDITIONS,
    parseStampLabel
} from "./battleMapGeometry";
import {
    MONSTER_PRESETS,
    calculateTacticalDistanceFt,
    type SelectedElement
} from "./battleMapTypes";

export interface BattleMapInitiativeRibbonProps {
    tokens: any[];
    scene: any;
    role: "player" | "dm";
    setSelectedTokenId: React.Dispatch<React.SetStateAction<string | null>>;
    sendMapCommand: (cmd: any) => Promise<void>;
}

export function BattleMapInitiativeRibbon({
    tokens,
    scene,
    role,
    setSelectedTokenId,
    sendMapCommand
}: BattleMapInitiativeRibbonProps) {
    return (
        <>
            {/* Live Initiative Turn Queue Ribbon (Shows Sorted Turn Order, Initiative Scores & 1-Click Turn Selection) */}
            <div className="px-3 py-1.5 bg-slate-950/90 border-b border-slate-800 flex items-center gap-1.5 overflow-x-auto">
                <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 shrink-0 mr-1">
                    Turn Order:
                </span>
                {tokens
                    .filter((t) => t.state !== "dead" && (!t.isHidden || role === "dm"))
                    .map((t, idx) => {
                        const isCurrentTurn = scene.activeTurnTokenId === t.id;
                        return (
                            <button
                                key={t.id}
                                type="button"
                                onClick={() => {
                                    setSelectedTokenId(t.id);
                                    if (role === "dm") {
                                        sendMapCommand({
                                            type: "SET_ACTIVE_TURN",
                                            tokenId: t.id
                                        });
                                    }
                                }}
                                title={
                                    role === "dm"
                                        ? `Click to select ${t.name} & set as Active Turn`
                                        : `Click to inspect ${t.name}`
                                }
                                className={cn(
                                    "inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-[11px] font-semibold shrink-0 border transition-all",
                                    isCurrentTurn
                                        ? "bg-amber-500/20 border-amber-400 text-amber-200 shadow-sm ring-1 ring-amber-400/50"
                                        : "bg-slate-900 border-slate-800 text-slate-300 hover:border-slate-700",
                                    t.isHidden && "opacity-60 border-dashed"
                                )}
                            >
                                <span className="text-[9px] font-mono text-slate-400">
                                    #{idx + 1}
                                </span>
                                <span
                                    className="w-2 h-2 rounded-full shrink-0"
                                    style={{ backgroundColor: t.color }}
                                />
                                <span className="truncate max-w-[110px]">{t.name}</span>
                                {t.initiativeRoll != null ? (
                                    <span className="px-1.5 py-0.2 rounded bg-slate-950 text-amber-400 font-mono font-bold text-[10px]">
                                        {t.initiativeRoll}
                                    </span>
                                ) : (
                                    <span className="text-[9px] font-mono text-slate-500">
                                        ({t.initiativeMod >= 0 ? `+${t.initiativeMod}` : t.initiativeMod})
                                    </span>
                                )}
                                {isCurrentTurn && (
                                    <span className="text-[9px] font-black uppercase text-amber-400">
                                        ★ TURN
                                    </span>
                                )}
                            </button>
                        );
                    })}
            </div>
        </>
    );
}

export interface BattleMapInspectorPanelsProps {
    role: "player" | "dm";
    tvDisplayMode: boolean;
    scene: any;
    shapes: any[];
    tokens: any[];
    partyCharacters: Array<{ id: number; name: string }>;
    referenceToken: any;
    diagonalRule: string;
    showMonsterSpawner: boolean;
    selectedPresetIdx: number;
    setSelectedPresetIdx: React.Dispatch<React.SetStateAction<number>>;
    customMonsterName: string;
    setCustomMonsterName: React.Dispatch<React.SetStateAction<string>>;
    customMonsterCount: number;
    setCustomMonsterCount: React.Dispatch<React.SetStateAction<number>>;
    customMonsterSize: string;
    setCustomMonsterSize: React.Dispatch<React.SetStateAction<string>>;
    handleSpawnMonsters: () => void;
    showSceneSettings: boolean;
    setShowSceneSettings: React.Dispatch<React.SetStateAction<boolean>>;
    newSceneTitle: string;
    setNewSceneTitle: React.Dispatch<React.SetStateAction<string>>;
    newSceneWidth: string;
    setNewSceneWidth: React.Dispatch<React.SetStateAction<string>>;
    newSceneHeight: string;
    setNewSceneHeight: React.Dispatch<React.SetStateAction<string>>;
    newSceneCell: string;
    setNewSceneCell: React.Dispatch<React.SetStateAction<string>>;
    bgUrlInput: string;
    setBgUrlInput: React.Dispatch<React.SetStateAction<string>>;
    selectedElement: SelectedElement;
    selectedElementObj: any;
    setSelectedElement: React.Dispatch<React.SetStateAction<SelectedElement>>;
    handleDuplicateSelectedElement: () => void;
    handleDeleteSelectedElement: () => void;
    selectedToken: any;
    setSelectedTokenId: React.Dispatch<React.SetStateAction<string | null>>;
    canMoveToken: (token: any) => boolean;
    getControllerLabel: (token: any) => string;
    commitWithUndo: (doCmd: any, undoCmd: any) => void;
    sendMapCommand: (cmd: any) => Promise<void>;
}

export function BattleMapInspectorPanels({
    role,
    tvDisplayMode,
    scene,
    shapes,
    tokens,
    partyCharacters,
    referenceToken,
    diagonalRule,
    showMonsterSpawner,
    selectedPresetIdx,
    setSelectedPresetIdx,
    customMonsterName,
    setCustomMonsterName,
    customMonsterCount,
    setCustomMonsterCount,
    customMonsterSize,
    setCustomMonsterSize,
    handleSpawnMonsters,
    showSceneSettings,
    setShowSceneSettings,
    newSceneTitle,
    setNewSceneTitle,
    newSceneWidth,
    setNewSceneWidth,
    newSceneHeight,
    setNewSceneHeight,
    newSceneCell,
    setNewSceneCell,
    bgUrlInput,
    setBgUrlInput,
    selectedElement,
    selectedElementObj,
    setSelectedElement,
    handleDuplicateSelectedElement,
    handleDeleteSelectedElement,
    selectedToken,
    setSelectedTokenId,
    canMoveToken,
    getControllerLabel,
    commitWithUndo,
    sendMapCommand
}: BattleMapInspectorPanelsProps) {
    return (
        <>
            {/* DM Expandable Monster & Token Spawner */}
            {!tvDisplayMode && role === "dm" && showMonsterSpawner && (
                <div className="p-3 bg-slate-900 border-b border-rose-500/30 flex items-center justify-between gap-2 flex-wrap text-xs">
                    <div className="flex items-center gap-2 flex-wrap">
                        <span className="text-[10px] font-bold uppercase text-rose-400">
                            Monster / NPC Preset:
                        </span>
                        <Select
                            value={String(selectedPresetIdx)}
                            onValueChange={(v) => setSelectedPresetIdx(parseInt(v, 10) || 0)}
                        >
                            <SelectTrigger className="h-7 w-48 text-xs bg-slate-950 border-slate-700">
                                <SelectValue />
                            </SelectTrigger>
                            <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                                {MONSTER_PRESETS.map((p, idx) => (
                                    <SelectItem key={idx} value={String(idx)}>
                                        {p.name} ({p.sizeCategory} • {p.sizeFt}ft • AC {p.ac})
                                    </SelectItem>
                                ))}
                            </SelectContent>
                        </Select>

                        <Input
                            value={customMonsterName}
                            onChange={(e) => setCustomMonsterName(e.target.value)}
                            placeholder="Or custom name (e.g. Mind Flayer)..."
                            className="h-7 w-44 text-xs bg-slate-950 border-slate-700"
                        />

                        <Select value={customMonsterSize} onValueChange={setCustomMonsterSize}>
                            <SelectTrigger className="h-7 w-32 text-xs bg-slate-950 border-slate-700">
                                <SelectValue />
                            </SelectTrigger>
                            <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                                <SelectItem value="Tiny">Tiny (2.5ft)</SelectItem>
                                <SelectItem value="Small">Small (5ft)</SelectItem>
                                <SelectItem value="Medium">Medium (5ft)</SelectItem>
                                <SelectItem value="Large">Large (10ft)</SelectItem>
                                <SelectItem value="Huge">Huge (15ft)</SelectItem>
                                <SelectItem value="Gargantuan">Gargantuan (20ft)</SelectItem>
                            </SelectContent>
                        </Select>

                        <div className="flex items-center gap-1">
                            <span className="text-[10px] text-slate-400">Qty:</span>
                            <Input
                                type="number"
                                min={1}
                                max={8}
                                value={customMonsterCount}
                                onChange={(e) =>
                                    setCustomMonsterCount(Math.max(1, Math.min(8, parseInt(e.target.value, 10) || 1)))
                                }
                                className="h-7 w-14 text-xs text-center font-mono bg-slate-950 border-slate-700"
                            />
                        </div>
                    </div>

                    <div className="flex items-center gap-1.5">
                        <Button
                            size="sm"
                            className="h-7 text-xs bg-rose-600 hover:bg-rose-500 text-white"
                            onClick={handleSpawnMonsters}
                        >
                            Spawn on Map
                        </Button>
                    </div>
                </div>
            )}

            {/* DM Expandable Map Scale, Diagonal Rule, Background & Scene Creator */}
            {role === "dm" && showSceneSettings && (
                <div className="p-3 bg-slate-900 border-b border-amber-500/30 space-y-2.5 text-xs">
                    <div className="grid grid-cols-2 sm:grid-cols-6 gap-2 items-end">
                        <div className="col-span-2 space-y-1">
                            <label className="text-[10px] uppercase font-bold text-slate-400">
                                Scene Title
                            </label>
                            <Input
                                value={newSceneTitle}
                                onChange={(e) => setNewSceneTitle(e.target.value)}
                                className="h-7 text-xs bg-slate-950 border-slate-700"
                            />
                        </div>
                        <div className="space-y-1">
                            <label className="text-[10px] uppercase font-bold text-slate-400">
                                Width (ft)
                            </label>
                            <Input
                                type="number"
                                min={60}
                                max={600}
                                step={10}
                                value={newSceneWidth}
                                onChange={(e) => setNewSceneWidth(e.target.value)}
                                className="h-7 text-xs font-mono bg-slate-950 border-slate-700"
                            />
                        </div>
                        <div className="space-y-1">
                            <label className="text-[10px] uppercase font-bold text-slate-400">
                                Height (ft)
                            </label>
                            <Input
                                type="number"
                                min={60}
                                max={600}
                                step={10}
                                value={newSceneHeight}
                                onChange={(e) => setNewSceneHeight(e.target.value)}
                                className="h-7 text-xs font-mono bg-slate-950 border-slate-700"
                            />
                        </div>
                        <div className="space-y-1">
                            <label className="text-[10px] uppercase font-bold text-slate-400">
                                Grid Cell Scale
                            </label>
                            <Select value={newSceneCell} onValueChange={setNewSceneCell}>
                                <SelectTrigger className="h-7 text-xs bg-slate-950 border-slate-700">
                                    <SelectValue />
                                </SelectTrigger>
                                <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                                    <SelectItem value="5">5 ft / square</SelectItem>
                                    <SelectItem value="10">10 ft / square</SelectItem>
                                    <SelectItem value="15">15 ft / square</SelectItem>
                                    <SelectItem value="20">20 ft / square</SelectItem>
                                </SelectContent>
                            </Select>
                        </div>
                        <div className="space-y-1">
                            <label className="text-[10px] uppercase font-bold text-slate-400">
                                Diagonal Rule
                            </label>
                            <Select
                                value={scene.diagonalRule || "standard"}
                                onValueChange={(rule) =>
                                    sendMapCommand({
                                        type: "UPDATE_MAP_SETTINGS",
                                        textValue2: rule
                                    })
                                }
                            >
                                <SelectTrigger className="h-7 text-xs bg-slate-950 border-slate-700">
                                    <SelectValue />
                                </SelectTrigger>
                                <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                                    <SelectItem value="standard">Standard 5e (5ft)</SelectItem>
                                    <SelectItem value="5-10-5">Variant (5-10-5ft)</SelectItem>
                                </SelectContent>
                            </Select>
                        </div>
                    </div>

                    <div className="flex items-center justify-between gap-2 flex-wrap pt-1">
                        <Input
                            value={bgUrlInput}
                            onChange={(e) => setBgUrlInput(e.target.value)}
                            placeholder="Optional Background Map Image URL (https://...)..."
                            className="h-7 text-xs flex-1 min-w-[220px] bg-slate-950 border-slate-700"
                        />

                        <div className="flex items-center gap-1.5">
                            <Button
                                size="sm"
                                variant="outline"
                                className="h-7 text-xs border-amber-500/40 text-amber-300"
                                onClick={() => {
                                    sendMapCommand({
                                        type: "UPDATE_MAP_SETTINGS",
                                        textValue: newSceneTitle,
                                        intValue: parseInt(newSceneWidth, 10) || 160,
                                        intValue2: parseInt(newSceneHeight, 10) || 120,
                                        intValue3: parseInt(newSceneCell, 10) || 5,
                                        textValue3: bgUrlInput
                                    });
                                    setShowSceneSettings(false);
                                }}
                            >
                                Update Current Scene
                            </Button>
                            <Button
                                size="sm"
                                className="h-7 text-xs bg-indigo-600 hover:bg-indigo-500 text-white"
                                onClick={() => {
                                    sendMapCommand({
                                        type: "CREATE_SCENE",
                                        textValue: newSceneTitle || "New Encounter Map",
                                        intValue: parseInt(newSceneWidth, 10) || 180,
                                        intValue2: parseInt(newSceneHeight, 10) || 140,
                                        intValue3: parseInt(newSceneCell, 10) || 5,
                                        textValue3: bgUrlInput
                                    });
                                    setShowSceneSettings(false);
                                }}
                            >
                                + Create as New Scene
                            </Button>
                            <Button
                                size="sm"
                                variant="outline"
                                className="h-7 text-xs border-red-500/40 text-red-300"
                                onClick={() => sendMapCommand({ type: "CLEAR_SHAPES" })}
                            >
                                Clear Drawings
                            </Button>
                            <Button
                                size="sm"
                                variant="outline"
                                className="h-7 text-xs border-slate-700 text-slate-300"
                                onClick={() => sendMapCommand({ type: "CLEAR_FOG" })}
                            >
                                Reveal All Fog
                            </Button>
                        </div>
                    </div>

                    {/* 1-Click Starter Encounter Scene Presets for Fast Social-Tabletop Setup */}
                    <div className="pt-2 border-t border-slate-800/80 flex items-center justify-between gap-2 flex-wrap">
                        <span className="text-[10px] font-bold uppercase tracking-wider text-emerald-400">
                            Quick Starter Encounters (1-Click):
                        </span>
                        <div className="flex items-center gap-1.5 flex-wrap">
                            {SCENE_PRESETS.map((pr) => (
                                <Button
                                    key={pr.id}
                                    size="sm"
                                    variant="outline"
                                    title={pr.desc}
                                    className="h-7 text-[11px] border-emerald-500/40 bg-emerald-950/30 text-emerald-200 hover:bg-emerald-900/50"
                                    onClick={() => {
                                        sendMapCommand({ type: "CREATE_PRESET_SCENE", textValue: pr.id });
                                        setShowSceneSettings(false);
                                    }}
                                >
                                    {pr.label}
                                </Button>
                            ))}
                        </div>
                    </div>
                </div>
            )}

            {/* Selected Map Element Inspector Bar (Move, Resize, Rename, Recolor, Duplicate, Delete — No Erase & Redraw!) */}
            {!tvDisplayMode && selectedElement && selectedElementObj && (role === "dm" || selectedElement.kind === "aoe") && (
                <div className="px-3 py-2 bg-indigo-950/40 border-b border-indigo-500/40 flex items-center justify-between gap-2 flex-wrap text-xs">
                    <div className="flex items-center gap-2 flex-wrap">
                        <Badge className="bg-indigo-600 text-white text-[10px] uppercase">
                            {selectedElement.kind === "fog"
                                ? "Fog Zone"
                                : selectedElement.kind === "aoe"
                                ? `AoE (${selectedElementObj.shape})`
                                : selectedElementObj.type}
                        </Badge>
                        <span className="text-[11px] text-slate-300">
                            Drag on grid to move • Drag cyan handles to resize/aim
                        </span>

                        {selectedElement.kind === "shape" && selectedElementObj.type !== "freehand" && (
                            <Input
                                value={
                                    selectedElementObj.type === "stamp"
                                        ? parseStampLabel(selectedElementObj.label).displayLabel
                                        : selectedElementObj.label || ""
                                }
                                onChange={(e) => {
                                    const nextLabel =
                                        selectedElementObj.type === "stamp"
                                            ? `${parseStampLabel(selectedElementObj.label).stampId}:${e.target.value}`
                                            : e.target.value;
                                    sendMapCommand({
                                        type: "UPDATE_SHAPE",
                                        shape: { ...selectedElementObj, label: nextLabel }
                                    });
                                }}
                                placeholder="Edit label..."
                                className="h-6 w-40 text-[11px] bg-slate-950 border-slate-700 text-white"
                            />
                        )}

                        {selectedElement.kind === "shape" && (
                            <div className="flex items-center gap-1">
                                {DRAW_COLOR_SWATCHES.map((sw) => (
                                    <button
                                        key={sw.hex}
                                        type="button"
                                        title={`Set color: ${sw.label}`}
                                        onClick={() => {
                                            const nextShape = {
                                                ...selectedElementObj,
                                                color: sw.hex,
                                                fillColor: selectedElementObj.fillColor ? `${sw.hex}2a` : selectedElementObj.fillColor
                                            };
                                            commitWithUndo(
                                                { type: "UPDATE_SHAPE", shape: nextShape },
                                                { type: "UPDATE_SHAPE", shape: selectedElementObj }
                                            );
                                        }}
                                        className={cn(
                                            "w-4 h-4 rounded-full border",
                                            selectedElementObj.color === sw.hex ? "border-white ring-1 ring-white" : "border-slate-700"
                                        )}
                                        style={{ backgroundColor: sw.hex }}
                                    />
                                ))}
                            </div>
                        )}
                    </div>

                    <div className="flex items-center gap-1.5">
                        {selectedElement.kind === "shape" && selectedElementObj.type === "door" && (
                            <Button
                                size="sm"
                                variant="outline"
                                className="h-6 text-[10px] px-2 border-amber-500/40 text-amber-300"
                                onClick={() =>
                                    sendMapCommand({ type: "TOGGLE_DOOR", textValue: selectedElementObj.id })
                                }
                            >
                                <DoorOpen className="w-3 h-3 mr-1" />
                                {selectedElementObj.isOpen ? "Close Door" : "Open Door"}
                            </Button>
                        )}
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-6 text-[10px] px-2 border-slate-700 bg-slate-950 text-slate-200"
                            onClick={handleDuplicateSelectedElement}
                        >
                            <Copy className="w-3 h-3 mr-1" />
                            Duplicate
                        </Button>
                        <Button
                            size="sm"
                            variant="outline"
                            className="h-6 text-[10px] px-2 border-red-500/40 text-red-300 hover:bg-red-950/60"
                            onClick={handleDeleteSelectedElement}
                        >
                            <Trash2 className="w-3 h-3 mr-1" />
                            Delete
                        </Button>
                        <Button
                            size="sm"
                            variant="ghost"
                            className="h-6 text-[10px] px-2 text-slate-400"
                            onClick={() => setSelectedElement(null)}
                        >
                            Done
                        </Button>
                    </div>
                </div>
            )}

            {/* Selected Token Inspector & DM Monster State Bar (Alive / Bloodied / Dead ☠️ / Hidden 👁️ / Conditions) */}
            {!tvDisplayMode && !selectedElement && selectedToken && (
                <div className="px-3 py-2 bg-slate-900/90 border-b border-slate-800 flex items-center justify-between gap-2 flex-wrap text-xs">
                    <div className="flex items-center gap-2 flex-wrap">
                        <span
                            className="w-3 h-3 rounded-full shrink-0"
                            style={{ backgroundColor: selectedToken.color }}
                        />
                        <span className="font-bold text-white">{selectedToken.name}</span>
                        <Badge variant="outline" className="text-[10px] border-slate-700 text-slate-300">
                            {selectedToken.sizeCategory} ({selectedToken.sizeFt} ft)
                            {(role === "dm" || selectedToken.tokenType !== "enemy") && ` • AC ${selectedToken.ac}`}
                            {` • Speed ${selectedToken.speedFt} ft`}
                        </Badge>
                        <Badge
                            variant="outline"
                            className={cn(
                                "text-[10px]",
                                canMoveToken(selectedToken)
                                    ? "border-indigo-500/40 text-indigo-300 bg-indigo-950/40"
                                    : "border-slate-700 text-slate-400"
                            )}
                        >
                            Controller: {getControllerLabel(selectedToken)}
                            {canMoveToken(selectedToken) ? " (You can move)" : " (Locked)"}
                        </Badge>
                        <Badge
                            className={cn(
                                "text-[10px] uppercase",
                                selectedToken.state === "dead"
                                    ? "bg-red-950 text-red-300 border border-red-500/40"
                                    : selectedToken.state === "bloodied"
                                    ? "bg-amber-950 text-amber-300 border border-amber-500/40"
                                    : "bg-emerald-950 text-emerald-300 border border-emerald-500/40"
                            )}
                        >
                            {selectedToken.state === "dead"
                                ? "☠️ Killed / Dead"
                                : selectedToken.state === "bloodied"
                                ? "🩸 Bloodied"
                                : "Alive"}
                        </Badge>
                        {selectedToken.isHidden && (
                            <Badge className="bg-purple-950 text-purple-300 border border-purple-500/40 text-[10px]">
                                👁️ Hidden from Players
                            </Badge>
                        )}
                        {referenceToken && referenceToken.id !== selectedToken.id && (
                            <span className="font-mono font-bold text-amber-400">
                                Distance from {referenceToken.name}:{" "}
                                {
                                    calculateTacticalDistanceFt(
                                        referenceToken.xFt,
                                        referenceToken.yFt,
                                        selectedToken.xFt,
                                        selectedToken.yFt,
                                        diagonalRule,
                                        shapes
                                    ).baseFt
                                }{" "}
                                ft.
                            </span>
                        )}
                    </div>

                    {/* DM & Player Token Initiative Input + DM Token State Actions (Kill ☠️, Bloodied 🩸, Alive, Hide 👁️, Delete) */}
                    <div className="flex items-center gap-1.5 flex-wrap">
                        {(role === "dm" || canMoveToken(selectedToken)) && (
                            <div className="flex items-center gap-1 mr-1">
                                <span className="text-[10px] font-bold uppercase text-slate-400">
                                    Init:
                                </span>
                                <input
                                    type="number"
                                    value={selectedToken.initiativeRoll ?? ""}
                                    placeholder={
                                        selectedToken.initiativeMod >= 0
                                            ? `+${selectedToken.initiativeMod}`
                                            : String(selectedToken.initiativeMod)
                                    }
                                    onChange={(e) => {
                                        const val = parseInt(e.target.value, 10);
                                        sendMapCommand({
                                            type: "SET_TOKEN_INITIATIVE",
                                            tokenId: selectedToken.id,
                                            intValue: isNaN(val) ? null : val
                                        });
                                    }}
                                    title="Type or edit this token's Initiative total (automatically re-sorts Turn Order!)"
                                    className="w-12 h-6 px-1 text-center font-mono text-xs font-bold rounded bg-slate-950 border border-slate-700 text-amber-300"
                                />
                            </div>
                        )}

                        {role === "dm" && (
                            <>
                                {/* DM Controller Assignment Dropdown (Locked on canonical player hero tokens; assignable on companions/NPCs/enemies) */}
                                {selectedToken.tokenType === "player" && selectedToken.id.startsWith("char-") ? (
                                    <div
                                        className="flex items-center gap-1 mr-1 px-2 py-0.5 rounded bg-slate-950 border border-slate-800 text-[10px] text-slate-300"
                                        title="Player hero tokens stay bound to their character sheet (DM can always move any token)"
                                    >
                                        <span className="font-bold uppercase text-slate-500">Hero:</span>
                                        <span className="font-semibold text-indigo-300 truncate max-w-[120px]">
                                            {selectedToken.name}
                                        </span>
                                    </div>
                                ) : (
                                    <div className="flex items-center gap-1 mr-1">
                                        <span className="text-[10px] font-bold uppercase text-slate-400">
                                            Control:
                                        </span>
                                        <Select
                                            value={String(selectedToken.characterId ?? 0)}
                                            onValueChange={(val) => {
                                                const num = parseInt(val, 10) || 0;
                                                sendMapCommand({
                                                    type: "ASSIGN_TOKEN_CONTROLLER",
                                                    tokenId: selectedToken.id,
                                                    intValue: num
                                                });
                                            }}
                                        >
                                            <SelectTrigger className="h-6 text-[10px] w-36 bg-slate-950 border-slate-700 text-slate-200">
                                                <SelectValue />
                                            </SelectTrigger>
                                            <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                                                <SelectItem value="0">DM Only</SelectItem>
                                                <SelectItem value="-1">All Players (Shared)</SelectItem>
                                                {partyCharacters.map((pc) => (
                                                    <SelectItem key={pc.id} value={String(pc.id)}>
                                                        {pc.name} (#{pc.id})
                                                    </SelectItem>
                                                ))}
                                            </SelectContent>
                                        </Select>
                                    </div>
                                )}

                                <Button
                                    size="sm"
                                    variant={scene.activeTurnTokenId === selectedToken.id ? "default" : "outline"}
                                    className="h-6 text-[10px] px-2 border-amber-500/40 text-amber-300 bg-slate-950 hover:bg-amber-950/50"
                                    onClick={() =>
                                        sendMapCommand({
                                            type: "SET_ACTIVE_TURN",
                                            tokenId: selectedToken.id
                                        })
                                    }
                                >
                                    ★ Make Active Turn
                                </Button>
                                <Button
                                    size="sm"
                                    variant={selectedToken.state === "alive" ? "default" : "outline"}
                                    className="h-6 text-[10px] px-2 bg-emerald-700 hover:bg-emerald-600 text-white"
                                    onClick={() =>
                                        sendMapCommand({
                                            type: "SET_TOKEN_STATE",
                                            tokenId: selectedToken.id,
                                            state: "alive"
                                        })
                                    }
                                >
                                    <CheckCircle2 className="w-3 h-3 mr-1" />
                                    Alive
                                </Button>
                                <Button
                                    size="sm"
                                    variant={selectedToken.state === "bloodied" ? "default" : "outline"}
                                    className="h-6 text-[10px] px-2 bg-amber-700 hover:bg-amber-600 text-white"
                                    onClick={() =>
                                        sendMapCommand({
                                            type: "SET_TOKEN_STATE",
                                            tokenId: selectedToken.id,
                                            state: "bloodied"
                                        })
                                    }
                                >
                                    <HeartPulse className="w-3 h-3 mr-1" />
                                    Bloodied
                                </Button>
                                <Button
                                    size="sm"
                                    variant={selectedToken.state === "dead" ? "default" : "outline"}
                                    className="h-6 text-[10px] px-2 bg-red-700 hover:bg-red-600 text-white font-bold"
                                    onClick={() =>
                                        sendMapCommand({
                                            type: "SET_TOKEN_STATE",
                                            tokenId: selectedToken.id,
                                            state: selectedToken.state === "dead" ? "alive" : "dead"
                                        })
                                    }
                                >
                                    <Skull className="w-3 h-3 mr-1" />
                                    {selectedToken.state === "dead" ? "Revive" : "Kill ☠️"}
                                </Button>
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-6 text-[10px] px-2 border-purple-500/40 text-purple-300"
                                    onClick={() =>
                                        sendMapCommand({
                                            type: "TOGGLE_TOKEN_HIDDEN",
                                            tokenId: selectedToken.id
                                        })
                                    }
                                >
                                    {selectedToken.isHidden ? (
                                        <>
                                            <Eye className="w-3 h-3 mr-1" /> Reveal
                                        </>
                                    ) : (
                                        <>
                                            <EyeOff className="w-3 h-3 mr-1" /> Hide
                                        </>
                                    )}
                                </Button>
                                <Button
                                    size="sm"
                                    variant="ghost"
                                    className="h-6 text-[10px] px-1.5 text-red-400 hover:text-red-300"
                                    onClick={() => {
                                        sendMapCommand({
                                            type: "DELETE_TOKEN",
                                            tokenId: selectedToken.id
                                        });
                                        setSelectedTokenId(null);
                                    }}
                                    title="Remove Token from Map"
                                >
                                    <Trash2 className="w-3.5 h-3.5" />
                                </Button>
                            </>
                        )}
                    </div>

                    {/* Token Conditions Strip (Viewable with Plain-English Tooltips; Toggleable by DM or Token Owner) */}
                    {(role === "dm" || (selectedToken.conditions && selectedToken.conditions.length > 0)) && (
                        <div className="w-full pt-1.5 mt-1 border-t border-slate-800/80 flex items-center gap-1 flex-wrap">
                            <span className="text-[9px] font-bold uppercase tracking-wider text-slate-400 mr-1">
                                Conditions:
                            </span>
                            {TOKEN_CONDITIONS.filter(
                                (c) =>
                                    role === "dm" ||
                                    (selectedToken.conditions || []).some(
                                        (active: string) => active.toLowerCase() === c.name.toLowerCase()
                                    )
                            ).map((cond) => {
                                const isActive = (selectedToken.conditions || []).some(
                                    (active: string) => active.toLowerCase() === cond.name.toLowerCase()
                                );
                                return (
                                    <button
                                        key={cond.name}
                                        type="button"
                                        title={cond.tip}
                                        disabled={role !== "dm"}
                                        onClick={() =>
                                            role === "dm" &&
                                            sendMapCommand({
                                                type: "TOGGLE_TOKEN_CONDITION",
                                                tokenId: selectedToken.id,
                                                textValue: cond.name
                                            })
                                        }
                                        className={cn(
                                            "px-1.5 py-0.5 rounded-full text-[10px] font-semibold border transition-colors",
                                            isActive
                                                ? "bg-amber-500/20 border-amber-400/60 text-amber-200"
                                                : "bg-slate-950 border-slate-800 text-slate-400 hover:border-slate-600"
                                        )}
                                    >
                                        {cond.icon} {cond.name}
                                    </button>
                                );
                            })}
                        </div>
                    )}
                </div>
            )}
        </>
    );
}
