"use client";

import React, { useState, useEffect, useRef, useMemo, useCallback } from "react";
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
    Compass,
    Move,
    Hand,
    Ruler,
    Flame,
    Radio,
    Pencil,
    Square,
    Circle as CircleIcon,
    BrickWall,
    DoorOpen,
    AlertTriangle,
    Waves,
    Type,
    Eye,
    EyeOff,
    Eraser,
    Skull,
    HeartPulse,
    CheckCircle2,
    Plus,
    Trash2,
    ZoomIn,
    ZoomOut,
    Maximize2,
    Minimize2,
    Crosshair,
    Users,
    SkipForward,
    SkipBack,
    RotateCcw,
    Dices,
    Layers,
    Sparkles,
    Shield,
    Swords,
    Undo2,
    Redo2,
    Copy,
    Magnet,
    Tv,
    Stamp,
    Check
} from "lucide-react";
import { cn } from "@/lib/utils";
import {
    DRAW_COLOR_SWATCHES,
    MAP_STAMP_PRESETS,
    TOKEN_CONDITIONS,
    SCENE_PRESETS,
    parseStampLabel,
    isTokenInsideAoe
} from "./battleMapGeometry";

import {
    AOE_PRESETS,
    MONSTER_PRESETS,
    calculateTacticalDistanceFt,
    parseRangeFtFromString,
    type BattleMapCanvasProps,
    type DraggingElementState,
    type ElementDragMode,
    type MapTool,
    type SelectedElement,
    type UndoEntry
} from "./battleMapTypes";
import { BattleMapInitiativeRibbon, BattleMapInspectorPanels } from "./BattleMapInspectors";
import { BattleMapTokenLayer } from "./BattleMapTokenLayer";
import {
    BattleMapPreTokenOverlays,
    BattleMapPostTokenOverlays
} from "./BattleMapOverlayLayers";

export { calculateTacticalDistanceFt };
export type { MapTool };

export function BattleMapCanvas({
    role: initialRole = "player",
    allowRoleSwitch = false,
    characterId,
    characterName,
    characterActions = [],
    className
}: BattleMapCanvasProps) {
    const [roleState, setRole] = useState<"player" | "dm">(initialRole);
    const role = allowRoleSwitch ? roleState : initialRole;
    const [storedPlayerCharId, setActivePlayerCharId] = useState<number | undefined>(() => {
        if (characterId) return characterId;
        if (typeof window !== "undefined") {
            const savedId = window.localStorage.getItem("dnd_battlemap_char_id");
            if (savedId) {
                const parsed = parseInt(savedId, 10);
                if (!isNaN(parsed)) return parsed;
            }
        }
        return undefined;
    });
    const [mapState, setMapState] = useState<any | null>(null);
    const [isConnected, setIsConnected] = useState(false);
    const [isFullscreen, setIsFullscreen] = useState(false);

    // Viewport & Tool State (Atomic viewport prevents StrictMode double-drift during cursor-anchored zoom)
    const [activeTool, setActiveTool] = useState<MapTool>("select");
    const [viewport, setViewport] = useState<{ pxPerFoot: number; x: number; y: number }>({
        pxPerFoot: 6, // 6px per foot => 30px per 5ft square, 160ft = 960px
        x: 20,
        y: 20
    });
    const pxPerFoot = viewport.pxPerFoot;
    const panOffset = useMemo(() => ({ x: viewport.x, y: viewport.y }), [viewport.x, viewport.y]);
    const setPanOffset = useCallback(
        (next: { x: number; y: number } | ((prev: { x: number; y: number }) => { x: number; y: number })) => {
            setViewport((v) => {
                const resolved = typeof next === "function" ? next({ x: v.x, y: v.y }) : next;
                return { ...v, x: resolved.x, y: resolved.y };
            });
        },
        []
    );
    const [snapToGrid, setSnapToGrid] = useState<boolean>(true);
    const [drawColor, setDrawColor] = useState<string>("#cbd5e1");
    const [textLabelInput, setTextLabelInput] = useState<string>("Objective / Room");
    const [selectedStampId, setSelectedStampId] = useState<string>("table");
    const [selectedAoePresetId, setSelectedAoePresetId] = useState<string>("sphere-20");
    const [rangeRingFt, setRangeRingFt] = useState<number>(0);
    const [tvDisplayMode, setTvDisplayMode] = useState<boolean>(false);

    // Undo / Redo History & Turn Tabletop Reminder Checklist
    const [undoStack, setUndoStack] = useState<UndoEntry[]>([]);
    const [redoStack, setRedoStack] = useState<UndoEntry[]>([]);
    const [turnChecklist, setTurnChecklist] = useState<{
        move: boolean;
        action: boolean;
        bonus: boolean;
        reaction: boolean;
    }>({ move: false, action: false, bonus: false, reaction: false });

    // Selection & Interactive Drag State
    const [selectedTokenId, setSelectedTokenId] = useState<string | null>(null);
    const [selectedElement, setSelectedElement] = useState<SelectedElement>(null);
    const [draggingElement, setDraggingElement] = useState<DraggingElementState | null>(null);
    const [draggingToken, setDraggingToken] = useState<{
        tokenId: string;
        startXFt: number;
        startYFt: number;
        currentXFt: number;
        currentYFt: number;
    } | null>(null);
    const [activeDragTool, setActiveDragTool] = useState<{
        tool: MapTool;
        startXFt: number;
        startYFt: number;
        currentXFt: number;
        currentYFt: number;
        points: Array<{ xFt: number; yFt: number }>;
    } | null>(null);
    const [isPanning, setIsPanning] = useState<{
        startClientX: number;
        startClientY: number;
        origPanX: number;
        origPanY: number;
    } | null>(null);

    // DM Drawers / Modals
    const [showMonsterSpawner, setShowMonsterSpawner] = useState(false);
    const [showSceneSettings, setShowSceneSettings] = useState(false);
    const [selectedPresetIdx, setSelectedPresetIdx] = useState<number>(0);
    const [customMonsterName, setCustomMonsterName] = useState<string>("");
    const [customMonsterSize, setCustomMonsterSize] = useState<string>("Medium");
    const [customMonsterCount, setCustomMonsterCount] = useState<number>(1);

    // Scene Creator / Settings Inputs
    const [newSceneTitle, setNewSceneTitle] = useState("");
    const [newSceneWidth, setNewSceneWidth] = useState("180");
    const [newSceneHeight, setNewSceneHeight] = useState("140");
    const [newSceneCell, setNewSceneCell] = useState("5");
    const [bgUrlInput, setBgUrlInput] = useState("");

    const svgRef = useRef<SVGSVGElement | null>(null);
    const containerRef = useRef<HTMLDivElement | null>(null);
    const activeTouchPointersRef = useRef<Map<number, { x: number; y: number }>>(new Map());
    const pinchStartRef = useRef<{
        dist: number;
        midX: number;
        midY: number;
        startPxPerFoot: number;
        startX: number;
        startY: number;
    } | null>(null);

    // 1. Connect to Real-Time Battle Map SSE Stream (/api/engine/battlemap/stream)
    useEffect(() => {
        let es: EventSource | null = null;
        let retryTimeout: ReturnType<typeof setTimeout> | null = null;

        const connect = () => {
            es = new EventSource("/api/engine/battlemap/stream");
            es.onopen = () => {
                setIsConnected(true);
            };
            es.onmessage = (evt) => {
                try {
                    const data = JSON.parse(evt.data);
                    if (data && data.activeScene) {
                        setMapState(data);
                        setIsConnected(true);
                    }
                } catch {
                    // ignore malformed frame
                }
            };
            es.onerror = () => {
                setIsConnected(false);
                es?.close();
                retryTimeout = setTimeout(connect, 2500);
            };
        };

        connect();
        return () => {
            if (retryTimeout) clearTimeout(retryTimeout);
            es?.close();
        };
    }, []);

    const sendMapCommand = useCallback(async (cmd: any) => {
        try {
            const resp = await fetch("/api/engine/battlemap/commands", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(cmd)
            });
            if (resp.ok) {
                const updated = await resp.json();
                setMapState(updated);
            }
        } catch (e) {
            console.error("[BattleMapCanvas] Command error:", e);
        }
    }, []);

    const commitWithUndo = useCallback(
        (redoCmd: any, undoCmd: any) => {
            setUndoStack((prev) => [...prev.slice(-39), { undoCmd, redoCmd }]);
            setRedoStack([]);
            sendMapCommand(redoCmd);
        },
        [sendMapCommand]
    );

    const handleUndo = useCallback(() => {
        setUndoStack((prev) => {
            if (prev.length === 0) return prev;
            const entry = prev[prev.length - 1];
            setRedoStack((r) => [...r.slice(-39), entry]);
            sendMapCommand(entry.undoCmd);
            return prev.slice(0, -1);
        });
    }, [sendMapCommand]);

    const handleRedo = useCallback(() => {
        setRedoStack((prev) => {
            if (prev.length === 0) return prev;
            const entry = prev[prev.length - 1];
            setUndoStack((u) => [...u.slice(-39), entry]);
            sendMapCommand(entry.redoCmd);
            return prev.slice(0, -1);
        });
    }, [sendMapCommand]);

    const scene = mapState?.activeScene;
    const allScenes: any[] = mapState?.scenes || [];
    const tokens: any[] = scene?.tokens || [];
    const shapes: any[] = scene?.shapes || [];
    const fogZones: any[] = scene?.fogZones || [];
    const aoeTemplates: any[] = scene?.aoeTemplates || [];
    const diagonalRule: string = scene?.diagonalRule || "standard";
    const cellSizeFt: number = scene?.cellSizeFt || 5;
    const widthFt: number = scene?.widthFt || 160;
    const heightFt: number = scene?.heightFt || 120;

    // Reset local tabletop turn reminder checklist whenever active turn or round changes
    useEffect(() => {
        setTurnChecklist({ move: false, action: false, bonus: false, reaction: false });
    }, [scene?.activeTurnTokenId, scene?.roundNumber]);

    const computeTransformedElement = useCallback(
        (drag: DraggingElementState): any => {
            const dx = drag.currentPointerXFt - drag.startPointerXFt;
            const dy = drag.currentPointerYFt - drag.startPointerYFt;
            const orig = drag.original;
            const clampX = (v: number) => Math.max(0, Math.min(widthFt, v));
            const clampY = (v: number) => Math.max(0, Math.min(heightFt, v));

            if (drag.kind === "aoe") {
                if (drag.mode === "move" || drag.mode === "aoe_origin") {
                    return {
                        ...orig,
                        originXFt: clampX(orig.originXFt + dx),
                        originYFt: clampY(orig.originYFt + dy),
                        targetXFt: clampX(orig.targetXFt + dx),
                        targetYFt: clampY(orig.targetYFt + dy)
                    };
                }
                if (drag.mode === "aoe_target") {
                    return {
                        ...orig,
                        targetXFt: clampX(drag.currentPointerXFt),
                        targetYFt: clampY(drag.currentPointerYFt)
                    };
                }
                return orig;
            }

            // Fog zones & rectangular shapes
            const isBox =
                drag.kind === "fog" ||
                ["rect", "terrain_difficult", "terrain_water", "terrain_hazard"].includes(orig.type);

            if (isBox) {
                const origW = orig.widthFt || 10;
                const origH = orig.heightFt || 10;
                if (drag.mode === "move") {
                    return {
                        ...orig,
                        xFt: Math.max(0, Math.min(widthFt - origW, orig.xFt + dx)),
                        yFt: Math.max(0, Math.min(heightFt - origH, orig.yFt + dy))
                    };
                }
                let x1 = orig.xFt;
                let y1 = orig.yFt;
                let x2 = orig.xFt + origW;
                let y2 = orig.yFt + origH;
                if (drag.mode === "nw" || drag.mode === "sw") x1 = clampX(drag.currentPointerXFt);
                if (drag.mode === "ne" || drag.mode === "se") x2 = clampX(drag.currentPointerXFt);
                if (drag.mode === "nw" || drag.mode === "ne") y1 = clampY(drag.currentPointerYFt);
                if (drag.mode === "sw" || drag.mode === "se") y2 = clampY(drag.currentPointerYFt);
                const minX = Math.min(x1, x2);
                const minY = Math.min(y1, y2);
                return {
                    ...orig,
                    xFt: minX,
                    yFt: minY,
                    widthFt: Math.max(5, Math.abs(x2 - x1)),
                    heightFt: Math.max(5, Math.abs(y2 - y1))
                };
            }

            if (orig.type === "circle") {
                if (drag.mode === "move") {
                    return { ...orig, xFt: clampX(orig.xFt + dx), yFt: clampY(orig.yFt + dy) };
                }
                if (drag.mode === "radius") {
                    const nextR = Math.max(
                        2.5,
                        Math.round(Math.hypot(drag.currentPointerXFt - orig.xFt, drag.currentPointerYFt - orig.yFt) * 2) / 2
                    );
                    return { ...orig, radiusFt: nextR };
                }
                return orig;
            }

            if (orig.type === "wall" || orig.type === "door") {
                if (drag.mode === "move") {
                    return {
                        ...orig,
                        xFt: clampX(orig.xFt + dx),
                        yFt: clampY(orig.yFt + dy),
                        endXFt: clampX((orig.endXFt ?? orig.xFt) + dx),
                        endYFt: clampY((orig.endYFt ?? orig.yFt) + dy)
                    };
                }
                if (drag.mode === "p1") {
                    return { ...orig, xFt: clampX(drag.currentPointerXFt), yFt: clampY(drag.currentPointerYFt) };
                }
                if (drag.mode === "p2") {
                    return { ...orig, endXFt: clampX(drag.currentPointerXFt), endYFt: clampY(drag.currentPointerYFt) };
                }
                return orig;
            }

            if (orig.type === "freehand") {
                return {
                    ...orig,
                    xFt: clampX(orig.xFt + dx),
                    yFt: clampY(orig.yFt + dy),
                    points: (orig.points || []).map((p: any) => ({
                        xFt: clampX(p.xFt + dx),
                        yFt: clampY(p.yFt + dy)
                    }))
                };
            }

            // Text labels & Prop Stamps
            return {
                ...orig,
                xFt: clampX(orig.xFt + dx),
                yFt: clampY(orig.yFt + dy)
            };
        },
        [widthFt, heightFt]
    );

    const selectedElementObj = useMemo(() => {
        if (!selectedElement) return null;
        if (selectedElement.kind === "shape") {
            return shapes.find((s) => s.id === selectedElement.id) || null;
        }
        if (selectedElement.kind === "fog") {
            return fogZones.find((f) => f.id === selectedElement.id) || null;
        }
        if (selectedElement.kind === "aoe") {
            return aoeTemplates.find((a) => a.id === selectedElement.id) || null;
        }
        return null;
    }, [selectedElement, shapes, fogZones, aoeTemplates]);

    const handleDeleteSelectedElement = useCallback(() => {
        if (!selectedElement || !selectedElementObj) return;
        if (selectedElement.kind === "shape" && role === "dm") {
            commitWithUndo(
                { type: "DELETE_SHAPE", textValue: selectedElement.id },
                { type: "ADD_SHAPE", shape: selectedElementObj }
            );
            setSelectedElement(null);
        } else if (selectedElement.kind === "fog" && role === "dm") {
            commitWithUndo(
                { type: "DELETE_FOG", textValue: selectedElement.id },
                { type: "ADD_FOG", fogZone: selectedElementObj }
            );
            setSelectedElement(null);
        } else if (selectedElement.kind === "aoe") {
            commitWithUndo(
                { type: "DELETE_AOE", textValue: selectedElement.id },
                { type: "UPSERT_AOE", aoeTemplate: selectedElementObj }
            );
            setSelectedElement(null);
        }
    }, [selectedElement, selectedElementObj, role, commitWithUndo]);

    const handleDuplicateSelectedElement = useCallback(() => {
        if (!selectedElement || !selectedElementObj) return;
        const offset = 5;
        if (selectedElement.kind === "shape" && role === "dm") {
            const cloneId = `${selectedElementObj.type}-${Date.now()}`;
            const clone = {
                ...selectedElementObj,
                id: cloneId,
                xFt: Math.min(widthFt - 5, selectedElementObj.xFt + offset),
                yFt: Math.min(heightFt - 5, selectedElementObj.yFt + offset),
                endXFt:
                    selectedElementObj.endXFt != null
                        ? Math.min(widthFt, selectedElementObj.endXFt + offset)
                        : undefined,
                endYFt:
                    selectedElementObj.endYFt != null
                        ? Math.min(heightFt, selectedElementObj.endYFt + offset)
                        : undefined,
                points: selectedElementObj.points
                    ? selectedElementObj.points.map((p: any) => ({ xFt: p.xFt + offset, yFt: p.yFt + offset }))
                    : undefined
            };
            commitWithUndo({ type: "ADD_SHAPE", shape: clone }, { type: "DELETE_SHAPE", textValue: cloneId });
            setSelectedElement({ kind: "shape", id: cloneId });
        } else if (selectedElement.kind === "fog" && role === "dm") {
            const cloneId = `fog-${Date.now()}`;
            const clone = {
                ...selectedElementObj,
                id: cloneId,
                xFt: Math.min(widthFt - 5, selectedElementObj.xFt + offset),
                yFt: Math.min(heightFt - 5, selectedElementObj.yFt + offset)
            };
            commitWithUndo({ type: "ADD_FOG", fogZone: clone }, { type: "DELETE_FOG", textValue: cloneId });
            setSelectedElement({ kind: "fog", id: cloneId });
        } else if (selectedElement.kind === "aoe") {
            const cloneId = `aoe-${Date.now() % 100000}`;
            const clone = {
                ...selectedElementObj,
                id: cloneId,
                originXFt: Math.min(widthFt, selectedElementObj.originXFt + offset),
                originYFt: Math.min(heightFt, selectedElementObj.originYFt + offset),
                targetXFt: Math.min(widthFt, selectedElementObj.targetXFt + offset),
                targetYFt: Math.min(heightFt, selectedElementObj.targetYFt + offset)
            };
            commitWithUndo({ type: "UPSERT_AOE", aoeTemplate: clone }, { type: "DELETE_AOE", textValue: cloneId });
            setSelectedElement({ kind: "aoe", id: cloneId });
        }
    }, [selectedElement, selectedElementObj, role, widthFt, heightFt, commitWithUndo]);

    // Keyboard shortcuts: Ctrl/Cmd+Z Undo, Ctrl/Cmd+Shift+Z Redo, Delete/Backspace selected element, Escape cancel
    useEffect(() => {
        const onKeyDown = (e: KeyboardEvent) => {
            const tag = (e.target as HTMLElement)?.tagName?.toLowerCase();
            if (tag === "input" || tag === "textarea" || tag === "select") return;
            if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "z") {
                e.preventDefault();
                if (e.shiftKey) handleRedo();
                else handleUndo();
                return;
            }
            if (e.key === "Escape") {
                setSelectedElement(null);
                setActiveDragTool(null);
                setDraggingElement(null);
                setDraggingToken(null);
                return;
            }
            if ((e.key === "Delete" || e.key === "Backspace") && selectedElement) {
                e.preventDefault();
                handleDeleteSelectedElement();
            }
        };
        window.addEventListener("keydown", onKeyDown);
        return () => window.removeEventListener("keydown", onKeyDown);
    }, [handleUndo, handleRedo, selectedElement, handleDeleteSelectedElement]);

    const zoomAtPoint = useCallback((factor: number, pivotX: number, pivotY: number) => {
        setViewport((v) => {
            const rawNext = v.pxPerFoot * factor;
            const nextPx = Math.max(2, Math.min(18, Math.round(rawNext * 100) / 100));
            if (nextPx === v.pxPerFoot) return v;
            const ratio = nextPx / v.pxPerFoot;
            return {
                pxPerFoot: nextPx,
                x: pivotX - (pivotX - v.x) * ratio,
                y: pivotY - (pivotY - v.y) * ratio
            };
        });
    }, []);

    const zoomAtViewportCenter = useCallback(
        (factor: number) => {
            const cont = containerRef.current;
            if (!cont) return;
            const rect = cont.getBoundingClientRect();
            zoomAtPoint(factor, rect.width / 2, rect.height / 2);
        },
        [zoomAtPoint]
    );

    // Non-passive wheel listener so zooming never simultaneously scrolls the page and scales smoothly on mouse & trackpad
    const hasSceneLoaded = Boolean(scene);
    useEffect(() => {
        const cont = containerRef.current;
        if (!cont || !hasSceneLoaded) return;

        const onWheel = (e: WheelEvent) => {
            e.preventDefault();
            const rect = cont.getBoundingClientRect();
            const pivotX = e.clientX - rect.left;
            const pivotY = e.clientY - rect.top;

            // Normalize deltaY across line-mode mouse wheels, pixel-mode trackpads, and ctrl+wheel pinch gestures
            let dy = e.deltaY;
            if (e.deltaMode === 1) dy *= 24;
            else if (e.deltaMode === 2) dy *= 200;
            const clamped = Math.max(-120, Math.min(120, dy));
            const sensitivity = e.ctrlKey ? 0.008 : 0.0022;
            const factor = Math.exp(-clamped * sensitivity);
            zoomAtPoint(factor, pivotX, pivotY);
        };

        cont.addEventListener("wheel", onWheel, { passive: false });
        return () => cont.removeEventListener("wheel", onWheel);
    }, [hasSceneLoaded, zoomAtPoint]);

    // List of player characters on the map for controller assignment
    const partyCharacters = useMemo(() => {
        const seen = new Map<number, string>();
        tokens.forEach((t) => {
            if (t.tokenType === "player" && t.characterId && t.characterId > 0) {
                seen.set(t.characterId, t.name);
            }
        });
        return Array.from(seen.entries()).map(([id, name]) => ({ id, name }));
    }, [tokens]);

    // Derive active player character (explicit prop -> selected/stored -> first party character)
    const activePlayerCharId = characterId ?? storedPlayerCharId ?? partyCharacters[0]?.id;

    // Auto-select player's own token on load
    const myPlayerToken = useMemo(
        () =>
            tokens.find(
                (t) =>
                    (activePlayerCharId && t.characterId === activePlayerCharId && t.tokenType === "player") ||
                    (characterName && t.name.toLowerCase() === characterName.toLowerCase())
            ) || tokens.find((t) => t.tokenType === "player"),
        [tokens, activePlayerCharId, characterName]
    );

    const effectiveSelectedTokenId = selectedTokenId ?? myPlayerToken?.id ?? null;

    const selectedToken = useMemo(
        () => tokens.find((t) => t.id === effectiveSelectedTokenId) || null,
        [tokens, effectiveSelectedTokenId]
    );

    // Calculate live distances from player's token (or selected token) to all visible enemy tokens
    const referenceToken = myPlayerToken || selectedToken;
    const enemyDistances = useMemo(() => {
        if (!referenceToken) return [];
        return tokens
            .filter((t) => t.tokenType === "enemy" && (!t.isHidden || role === "dm") && t.state !== "dead")
            .map((enemy) => {
                const dist = calculateTacticalDistanceFt(
                    referenceToken.xFt,
                    referenceToken.yFt,
                    enemy.xFt,
                    enemy.yFt,
                    diagonalRule,
                    shapes
                );
                return {
                    ...enemy,
                    distanceFt: dist.baseFt
                };
            })
            .sort((a, b) => a.distanceFt - b.distanceFt);
    }, [tokens, referenceToken, diagonalRule, shapes, role]);

    // Extract range options from character's equipped weapons & prepared spells
    const actionRangeOptions = useMemo(() => {
        const opts: Array<{ label: string; rangeFt: number }> = [
            { label: "No Range Ring", rangeFt: 0 },
            { label: "5 ft. (Melee Reach)", rangeFt: 5 },
            { label: "15 ft. (Close / Burning Hands)", rangeFt: 15 },
            { label: "30 ft. (Short / Misty Step)", rangeFt: 30 },
            { label: "60 ft. (Medium / Sacred Flame)", rangeFt: 60 },
            { label: "120 ft. (Long / Fire Bolt / Eldritch Blast)", rangeFt: 120 },
            { label: "150 ft. (Longbow / Fireball)", rangeFt: 150 }
        ];
        const seen = new Set(opts.map((o) => o.rangeFt));
        (characterActions || []).forEach((act: any) => {
            const rFt = parseRangeFtFromString(act.range);
            if (rFt && rFt > 0 && !seen.has(rFt)) {
                seen.add(rFt);
                opts.push({ label: `${rFt} ft. (${act.name})`, rangeFt: rFt });
            }
        });
        return opts.sort((a, b) => a.rangeFt - b.rangeFt);
    }, [characterActions]);

    // Convert client mouse/touch coordinates to map Feet coordinates
    const clientToMapFt = useCallback(
        (clientX: number, clientY: number, shouldSnap: boolean = snapToGrid): { xFt: number; yFt: number } => {
            const svg = svgRef.current;
            if (!svg) return { xFt: 0, yFt: 0 };
            const rect = svg.getBoundingClientRect();
            const rawXFt = (clientX - rect.left - panOffset.x) / pxPerFoot;
            const rawYFt = (clientY - rect.top - panOffset.y) / pxPerFoot;
            const clampedX = Math.max(0, Math.min(widthFt, rawXFt));
            const clampedY = Math.max(0, Math.min(heightFt, rawYFt));
            if (!shouldSnap) {
                return {
                    xFt: Math.round(clampedX * 2) / 2,
                    yFt: Math.round(clampedY * 2) / 2
                };
            }
            // Snap to 2.5ft half-cell center so 5ft tokens sit cleanly in grid squares
            const snapStep = 2.5;
            return {
                xFt: Math.round(clampedX / snapStep) * snapStep,
                yFt: Math.round(clampedY / snapStep) * snapStep
            };
        },
        [panOffset, pxPerFoot, widthFt, heightFt, snapToGrid]
    );

    const canMoveToken = useCallback(
        (token: any): boolean => {
            if (role === "dm") return true;
            // characterId === -1 means Shared Party Control (any player can move this token)
            if (token.characterId === -1) return true;
            if (activePlayerCharId && activePlayerCharId > 0) {
                return token.characterId === activePlayerCharId;
            }
            return false;
        },
        [role, activePlayerCharId]
    );

    const getControllerLabel = useCallback(
        (token: any): string => {
            if (token.characterId === -1) return "All Players (Shared)";
            if (token.characterId && token.characterId > 0) {
                const owner = partyCharacters.find((p) => p.id === token.characterId);
                return owner ? owner.name : `Character #${token.characterId}`;
            }
            return "DM Only";
        },
        [partyCharacters]
    );

    // Fit & center map cleanly inside the container viewport
    const handleFitToScreen = useCallback(() => {
        const cont = containerRef.current;
        if (!cont) return;
        const rect = cont.getBoundingClientRect();
        const rawFit = Math.min((rect.width - 40) / widthFt, (rect.height - 40) / heightFt);
        const fitPx = Math.max(2, Math.min(14, Math.round(rawFit * 100) / 100));
        setViewport({
            pxPerFoot: fitPx,
            x: Math.round((rect.width - widthFt * fitPx) / 2),
            y: Math.round((rect.height - heightFt * fitPx) / 2)
        });
    }, [widthFt, heightFt]);

    const handleCenterOnMyToken = useCallback(() => {
        const target = myPlayerToken || selectedToken;
        const cont = containerRef.current;
        if (!target || !cont) return;
        const rect = cont.getBoundingClientRect();
        setPanOffset({
            x: rect.width / 2 - target.xFt * pxPerFoot,
            y: rect.height / 2 - target.yFt * pxPerFoot
        });
    }, [myPlayerToken, selectedToken, pxPerFoot]);

    // Pointer Handlers for Canvas (including two-finger touch pinch-to-zoom & pan on mobile)
    const handleCanvasPointerDown = (e: React.PointerEvent<SVGSVGElement>) => {
        if (e.pointerType === "touch") {
            activeTouchPointersRef.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
            if (activeTouchPointersRef.current.size === 2) {
                const pts = Array.from(activeTouchPointersRef.current.values());
                const rect = containerRef.current?.getBoundingClientRect();
                if (rect) {
                    const dist = Math.hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y);
                    const midX = (pts[0].x + pts[1].x) / 2 - rect.left;
                    const midY = (pts[0].y + pts[1].y) / 2 - rect.top;
                    pinchStartRef.current = {
                        dist: Math.max(10, dist),
                        midX,
                        midY,
                        startPxPerFoot: viewport.pxPerFoot,
                        startX: viewport.x,
                        startY: viewport.y
                    };
                }
                setIsPanning(null);
                setActiveDragTool(null);
                setDraggingToken(null);
                setDraggingElement(null);
                return;
            }
        }

        if (activeTool === "pan" || e.button === 1) {
            setIsPanning({
                startClientX: e.clientX,
                startClientY: e.clientY,
                origPanX: panOffset.x,
                origPanY: panOffset.y
            });
            return;
        }

        const pt = clientToMapFt(e.clientX, e.clientY, activeTool !== "freehand");

        if (activeTool === "ping") {
            sendMapCommand({
                type: "PING_MAP",
                ping: {
                    id: `ping-${Date.now()}`,
                    xFt: pt.xFt,
                    yFt: pt.yFt,
                    color: role === "dm" ? "#f59e0b" : "#38bdf8",
                    senderName: role === "dm" ? "DM" : characterName || "Player",
                    timestampMs: Date.now()
                }
            });
            return;
        }

        if (activeTool === "text" && role === "dm") {
            if (!textLabelInput.trim()) return;
            const newShape = {
                id: `text-${Date.now()}`,
                type: "text",
                xFt: pt.xFt,
                yFt: pt.yFt,
                color: drawColor,
                strokeWidth: 2,
                label: textLabelInput.trim()
            };
            commitWithUndo({ type: "ADD_SHAPE", shape: newShape }, { type: "DELETE_SHAPE", textValue: newShape.id });
            setSelectedElement({ kind: "shape", id: newShape.id });
            return;
        }

        if (activeTool === "stamp" && role === "dm") {
            const preset = MAP_STAMP_PRESETS.find((s) => s.id === selectedStampId) || MAP_STAMP_PRESETS[0];
            const newStamp = {
                id: `stamp-${Date.now()}`,
                type: "stamp",
                xFt: pt.xFt,
                yFt: pt.yFt,
                color: preset.defaultColor,
                strokeWidth: 2,
                label: `${preset.id}:${preset.label}`
            };
            commitWithUndo({ type: "ADD_SHAPE", shape: newStamp }, { type: "DELETE_SHAPE", textValue: newStamp.id });
            setSelectedElement({ kind: "shape", id: newStamp.id });
            return;
        }

        if (
            activeTool === "ruler" ||
            activeTool === "aoe" ||
            (role === "dm" &&
                [
                    "freehand",
                    "wall",
                    "door",
                    "rect",
                    "circle",
                    "terrain_difficult",
                    "terrain_water",
                    "terrain_hazard",
                    "fog"
                ].includes(activeTool))
        ) {
            setSelectedElement(null);
            setActiveDragTool({
                tool: activeTool,
                startXFt: pt.xFt,
                startYFt: pt.yFt,
                currentXFt: pt.xFt,
                currentYFt: pt.yFt,
                points: [pt]
            });
            return;
        }

        // Default in "select" mode when clicking empty canvas: deselect element & pan the map!
        if (activeTool === "select") {
            setSelectedElement(null);
            setIsPanning({
                startClientX: e.clientX,
                startClientY: e.clientY,
                origPanX: panOffset.x,
                origPanY: panOffset.y
            });
        }
    };

    const handleCanvasPointerMove = (e: React.PointerEvent<SVGSVGElement>) => {
        if (e.pointerType === "touch" && activeTouchPointersRef.current.has(e.pointerId)) {
            activeTouchPointersRef.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
            if (activeTouchPointersRef.current.size === 2 && pinchStartRef.current) {
                const pts = Array.from(activeTouchPointersRef.current.values());
                const rect = containerRef.current?.getBoundingClientRect();
                if (rect) {
                    const newDist = Math.max(10, Math.hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y));
                    const newMidX = (pts[0].x + pts[1].x) / 2 - rect.left;
                    const newMidY = (pts[0].y + pts[1].y) / 2 - rect.top;
                    const ps = pinchStartRef.current;
                    const scaleFactor = newDist / ps.dist;
                    const nextPx = Math.max(2, Math.min(22, Math.round(ps.startPxPerFoot * scaleFactor * 100) / 100));
                    const mapXFt = (ps.midX - ps.startX) / ps.startPxPerFoot;
                    const mapYFt = (ps.midY - ps.startY) / ps.startPxPerFoot;
                    setViewport({
                        pxPerFoot: nextPx,
                        x: newMidX - mapXFt * nextPx,
                        y: newMidY - mapYFt * nextPx
                    });
                }
                return;
            }
        }

        if (isPanning) {
            setPanOffset({
                x: isPanning.origPanX + (e.clientX - isPanning.startClientX),
                y: isPanning.origPanY + (e.clientY - isPanning.startClientY)
            });
            return;
        }

        if (draggingToken) {
            const pt = clientToMapFt(e.clientX, e.clientY, snapToGrid);
            setDraggingToken((prev) =>
                prev ? { ...prev, currentXFt: pt.xFt, currentYFt: pt.yFt } : null
            );
            return;
        }

        if (draggingElement) {
            const pt = clientToMapFt(e.clientX, e.clientY, snapToGrid);
            setDraggingElement((prev) =>
                prev ? { ...prev, currentPointerXFt: pt.xFt, currentPointerYFt: pt.yFt } : null
            );
            return;
        }

        if (activeDragTool) {
            const pt = clientToMapFt(
                e.clientX,
                e.clientY,
                activeDragTool.tool !== "freehand" && snapToGrid
            );
            setActiveDragTool((prev) => {
                if (!prev) return null;
                const nextPoints =
                    prev.tool === "freehand" ? [...prev.points, pt] : prev.points;
                return {
                    ...prev,
                    currentXFt: pt.xFt,
                    currentYFt: pt.yFt,
                    points: nextPoints
                };
            });
        }
    };

    const handleCanvasPointerUp = (e?: React.PointerEvent<SVGSVGElement>) => {
        if (e && e.pointerType === "touch") {
            activeTouchPointersRef.current.delete(e.pointerId);
            if (activeTouchPointersRef.current.size < 2 && pinchStartRef.current) {
                pinchStartRef.current = null;
                return;
            }
        }

        if (isPanning) {
            setIsPanning(null);
            return;
        }

        if (draggingElement) {
            const drag = draggingElement;
            setDraggingElement(null);
            if (
                drag.startPointerXFt !== drag.currentPointerXFt ||
                drag.startPointerYFt !== drag.currentPointerYFt
            ) {
                const updatedObj = computeTransformedElement(drag);
                if (drag.kind === "shape") {
                    commitWithUndo(
                        { type: "UPDATE_SHAPE", shape: updatedObj },
                        { type: "UPDATE_SHAPE", shape: drag.original }
                    );
                } else if (drag.kind === "fog") {
                    commitWithUndo(
                        { type: "ADD_FOG", fogZone: updatedObj },
                        { type: "ADD_FOG", fogZone: drag.original }
                    );
                } else if (drag.kind === "aoe") {
                    commitWithUndo(
                        { type: "UPSERT_AOE", aoeTemplate: updatedObj },
                        { type: "UPSERT_AOE", aoeTemplate: drag.original }
                    );
                }
            }
            return;
        }

        if (draggingToken) {
            const { tokenId, startXFt, startYFt, currentXFt, currentYFt } = draggingToken;
            setDraggingToken(null);
            if (startXFt !== currentXFt || startYFt !== currentYFt) {
                // Optimistically update local token position immediately
                setMapState((prev: any) => {
                    if (!prev?.activeScene) return prev;
                    return {
                        ...prev,
                        activeScene: {
                            ...prev.activeScene,
                            tokens: prev.activeScene.tokens.map((t: any) =>
                                t.id === tokenId ? { ...t, xFt: currentXFt, yFt: currentYFt } : t
                            )
                        }
                    };
                });
                commitWithUndo(
                    { type: "MOVE_TOKEN", tokenId, xFt: currentXFt, yFt: currentYFt },
                    { type: "MOVE_TOKEN", tokenId, xFt: startXFt, yFt: startYFt }
                );
            }
            return;
        }

        if (activeDragTool) {
            const dt = activeDragTool;
            setActiveDragTool(null);

            if (dt.tool === "ruler") {
                return;
            }

            if (dt.tool === "aoe") {
                const preset = AOE_PRESETS.find((p) => p.id === selectedAoePresetId) || AOE_PRESETS[0];
                const newAoe = {
                    id: `aoe-${characterId || role}-${Date.now() % 10000}`,
                    shape: preset.shape,
                    originXFt: dt.startXFt,
                    originYFt: dt.startYFt,
                    targetXFt: dt.currentXFt === dt.startXFt ? dt.startXFt + preset.sizeFt : dt.currentXFt,
                    targetYFt: dt.currentYFt,
                    sizeFt: preset.sizeFt,
                    widthFt: preset.widthFt,
                    color: preset.color,
                    label: preset.label,
                    ownerName: characterName || (role === "dm" ? "DM" : "Player")
                };
                commitWithUndo(
                    { type: "UPSERT_AOE", aoeTemplate: newAoe },
                    { type: "DELETE_AOE", textValue: newAoe.id }
                );
                setSelectedElement({ kind: "aoe", id: newAoe.id });
                return;
            }

            if (role !== "dm") return;

            const minX = Math.min(dt.startXFt, dt.currentXFt);
            const minY = Math.min(dt.startYFt, dt.currentYFt);
            const wFt = Math.max(5, Math.abs(dt.currentXFt - dt.startXFt));
            const hFt = Math.max(5, Math.abs(dt.currentYFt - dt.startYFt));

            if (dt.tool === "fog") {
                const newFog = {
                    id: `fog-${Date.now()}`,
                    xFt: minX,
                    yFt: minY,
                    widthFt: wFt,
                    heightFt: hFt,
                    label: "Fog of War"
                };
                commitWithUndo({ type: "ADD_FOG", fogZone: newFog }, { type: "DELETE_FOG", textValue: newFog.id });
                setSelectedElement({ kind: "fog", id: newFog.id });
                return;
            }

            if (dt.tool === "freehand" && dt.points.length > 1) {
                const newFree = {
                    id: `free-${Date.now()}`,
                    type: "freehand",
                    xFt: dt.startXFt,
                    yFt: dt.startYFt,
                    points: dt.points,
                    color: drawColor,
                    strokeWidth: 3.5
                };
                commitWithUndo({ type: "ADD_SHAPE", shape: newFree }, { type: "DELETE_SHAPE", textValue: newFree.id });
                return;
            }

            if (dt.tool === "wall" || dt.tool === "door") {
                const newLine = {
                    id: `${dt.tool}-${Date.now()}`,
                    type: dt.tool,
                    xFt: dt.startXFt,
                    yFt: dt.startYFt,
                    endXFt: dt.currentXFt === dt.startXFt && dt.currentYFt === dt.startYFt ? dt.startXFt + 10 : dt.currentXFt,
                    endYFt: dt.currentYFt,
                    color: dt.tool === "door" ? "#f59e0b" : drawColor,
                    strokeWidth: dt.tool === "door" ? 6 : 5,
                    isOpen: false
                };
                commitWithUndo({ type: "ADD_SHAPE", shape: newLine }, { type: "DELETE_SHAPE", textValue: newLine.id });
                setSelectedElement({ kind: "shape", id: newLine.id });
                return;
            }

            if (dt.tool === "circle") {
                const rFt = Math.max(
                    5,
                    Math.round(Math.hypot(dt.currentXFt - dt.startXFt, dt.currentYFt - dt.startYFt) * 2) / 2
                );
                const newCircle = {
                    id: `circle-${Date.now()}`,
                    type: "circle",
                    xFt: dt.startXFt,
                    yFt: dt.startYFt,
                    radiusFt: rFt,
                    color: drawColor,
                    fillColor: `${drawColor}22`,
                    strokeWidth: 3,
                    label: "Circle"
                };
                commitWithUndo({ type: "ADD_SHAPE", shape: newCircle }, { type: "DELETE_SHAPE", textValue: newCircle.id });
                setSelectedElement({ kind: "shape", id: newCircle.id });
                return;
            }

            if (
                ["rect", "terrain_difficult", "terrain_water", "terrain_hazard"].includes(dt.tool)
            ) {
                const toolMeta: Record<string, { color: string; fill: string; label: string }> = {
                    rect: { color: drawColor, fill: `${drawColor}22`, label: "Room" },
                    terrain_difficult: {
                        color: "#d97706",
                        fill: "#f59e0b33",
                        label: "Difficult Terrain (2× Move)"
                    },
                    terrain_water: {
                        color: "#0ea5e9",
                        fill: "#0284c744",
                        label: "Water (Difficult 2×)"
                    },
                    terrain_hazard: {
                        color: "#ef4444",
                        fill: "#ef444433",
                        label: "Hazard Zone"
                    }
                };
                const meta = toolMeta[dt.tool] || toolMeta.rect;
                const newRect = {
                    id: `${dt.tool}-${Date.now()}`,
                    type: dt.tool,
                    xFt: minX,
                    yFt: minY,
                    widthFt: wFt,
                    heightFt: hFt,
                    color: meta.color,
                    fillColor: meta.fill,
                    strokeWidth: 3,
                    label: meta.label
                };
                commitWithUndo({ type: "ADD_SHAPE", shape: newRect }, { type: "DELETE_SHAPE", textValue: newRect.id });
                setSelectedElement({ kind: "shape", id: newRect.id });
            }
        }
    };

    const handleSpawnMonsters = () => {
        const preset = MONSTER_PRESETS[selectedPresetIdx] || MONSTER_PRESETS[0];
        const baseName = customMonsterName.trim() || preset.name;
        const sizeCat = customMonsterName.trim() ? customMonsterSize : preset.sizeCategory;
        const sizeFtMap: Record<string, number> = {
            Tiny: 2.5,
            Small: 5,
            Medium: 5,
            Large: 10,
            Huge: 15,
            Gargantuan: 20
        };
        const sFt = sizeFtMap[sizeCat] || 5;
        const count = Math.max(1, Math.min(8, customMonsterCount));

        for (let i = 0; i < count; i++) {
            const suffix = count > 1 ? ` ${String.fromCharCode(65 + i)}` : "";
            const fullName = `${baseName}${suffix}`;
            const label =
                count > 1
                    ? `${preset.label[0]}${i + 1}`
                    : customMonsterName.trim()
                    ? customMonsterName.trim().slice(0, 2).toUpperCase()
                    : preset.label;
            sendMapCommand({
                type: "UPSERT_TOKEN",
                token: {
                    id: `enemy-${Date.now()}-${i}`,
                    characterId: null,
                    name: fullName,
                    label,
                    tokenType: preset.name.includes("Allied") ? "npc" : "enemy",
                    sizeCategory: sizeCat,
                    sizeFt: sFt,
                    xFt: Math.min(widthFt - 15, 75 + i * (sFt + 5)),
                    yFt: Math.min(heightFt - 15, 50 + (i % 2) * 10),
                    color: preset.color,
                    state: "alive",
                    isHidden: false,
                    conditions: [],
                    speedFt: preset.speedFt,
                    ac: preset.ac
                }
            });
        }
        setShowMonsterSpawner(false);
        setCustomMonsterName("");
    };

    if (!scene) {
        return (
            <div className="p-8 rounded-xl bg-slate-950 border border-slate-800 text-slate-300 text-center text-xs animate-pulse">
                Connecting to Real-Time LAN Battle Map Canvas...
            </div>
        );
    }

    // Separate dead/corpse tokens so they render on the floor layer beneath living tokens
    const sortedTokens = [...tokens].sort((a, b) => {
        if (a.state === "dead" && b.state !== "dead") return -1;
        if (a.state !== "dead" && b.state === "dead") return 1;
        return 0;
    });

    const activeTurnToken = tokens.find((t) => t.id === scene.activeTurnTokenId);

    return (
        <div
            className={cn(
                "flex flex-col bg-slate-950 border border-slate-800 rounded-2xl overflow-hidden shadow-2xl text-slate-100",
                isFullscreen ? "fixed inset-2 z-50" : "relative",
                className
            )}
        >
            {/* Top Bar: Scene Info, Live LAN Indicator, Turn Tracker & Role/Scene Controls */}
            <div className="p-2.5 sm:p-3 bg-slate-900/95 border-b border-slate-800 flex items-center justify-between gap-2 flex-wrap">
                <div className="flex items-center gap-2 min-w-0 flex-wrap">
                    <div className="flex items-center gap-1.5 px-2 py-0.5 rounded-full bg-emerald-500/15 border border-emerald-500/40 text-emerald-300 text-[10px] font-bold">
                        <span
                            className={cn(
                                "w-2 h-2 rounded-full",
                                isConnected ? "bg-emerald-400 animate-pulse" : "bg-amber-400"
                            )}
                        />
                        <span>
                            {isConnected
                                ? `LAN Live (${mapState?.connectedClients || 1} online)`
                                : "Reconnecting..."}
                        </span>
                    </div>

                    {role === "dm" && allScenes.length > 0 ? (
                        <Select
                            value={scene.id}
                            onValueChange={(nextId) =>
                                sendMapCommand({ type: "SWITCH_SCENE", sceneId: nextId })
                            }
                        >
                            <SelectTrigger className="h-7 text-xs font-bold bg-slate-950 border-slate-700 text-white w-56 sm:w-64">
                                <SelectValue />
                            </SelectTrigger>
                            <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                                {allScenes.map((sc: any) => (
                                    <SelectItem key={sc.id} value={sc.id}>
                                        {sc.title}
                                    </SelectItem>
                                ))}
                            </SelectContent>
                        </Select>
                    ) : (
                        <span className="font-bold text-xs sm:text-sm text-white truncate">
                            {scene.title}
                        </span>
                    )}

                    <Badge
                        variant="outline"
                        className="text-[10px] font-mono border-slate-700 text-slate-300"
                    >
                        {widthFt}×{heightFt} ft • {cellSizeFt}ft/sq •{" "}
                        {diagonalRule === "5-10-5" ? "5-10-5 Diag" : "5ft Diag"}
                    </Badge>
                </div>

                    {/* Turn Controls & Role / Fullscreen Controls */}
                <div className="flex items-center gap-1.5 flex-wrap">
                    <div className="flex items-center gap-1 px-2 py-1 rounded-lg bg-slate-950 border border-indigo-500/30 text-[11px]">
                        <span className="font-mono font-bold text-indigo-400 mr-1">
                            Round {scene.roundNumber}
                        </span>
                        {role === "dm" && (
                            <>
                                <button
                                    type="button"
                                    onClick={() =>
                                        sendMapCommand({
                                            type: "ROLL_ENCOUNTER_INITIATIVE",
                                            boolValue: false
                                        })
                                    }
                                    className="px-2 py-0.5 rounded bg-amber-600 hover:bg-amber-500 text-white text-[10px] font-bold flex items-center gap-1"
                                    title="Roll 1d20 + Initiative for ALL tokens (Players & Monsters), sort turn order, and start Round 1"
                                >
                                    <Dices className="w-3 h-3" />
                                    Roll All Init
                                </button>
                                <button
                                    type="button"
                                    onClick={() =>
                                        sendMapCommand({
                                            type: "ROLL_ENCOUNTER_INITIATIVE",
                                            boolValue: true
                                        })
                                    }
                                    className="px-2 py-0.5 rounded bg-slate-800 hover:bg-slate-700 text-amber-300 border border-amber-500/30 text-[10px] font-bold flex items-center gap-1"
                                    title="Roll Initiative for Monsters/NPCs only (Players can roll ⚡ Init on their Character Sheets to join automatically!)"
                                >
                                    <Dices className="w-3 h-3" />
                                    Monsters Init
                                </button>
                                <button
                                    type="button"
                                    onClick={() => sendMapCommand({ type: "PREV_TURN" })}
                                    className="p-1 rounded bg-slate-800 hover:bg-slate-700 text-slate-300"
                                    title="Previous Turn"
                                >
                                    <SkipBack className="w-3 h-3" />
                                </button>
                                <button
                                    type="button"
                                    onClick={() => sendMapCommand({ type: "NEXT_TURN" })}
                                    className="px-2 py-0.5 rounded bg-indigo-600 hover:bg-indigo-500 text-white text-[10px] font-bold flex items-center gap-0.5"
                                    title="Advance to Next Living Token's Turn"
                                >
                                    Next Turn <SkipForward className="w-2.5 h-2.5" />
                                </button>
                                <button
                                    type="button"
                                    onClick={() => sendMapCommand({ type: "RESET_COMBAT_TURNS" })}
                                    className="p-1 rounded bg-slate-800 hover:bg-slate-700 text-slate-400 hover:text-white"
                                    title="Reset Initiative & Return to Round 1"
                                >
                                    <RotateCcw className="w-3 h-3" />
                                </button>
                            </>
                        )}
                    </div>

                    {/* Role Toggle (Player vs DM Map Architect) + Standalone Player Identity Selector */}
                    {role === "player" && !characterId && partyCharacters.length > 0 && (
                        <Select
                            value={String(activePlayerCharId || partyCharacters[0]?.id || "")}
                            onValueChange={(val) => {
                                const parsed = parseInt(val, 10);
                                if (!isNaN(parsed)) {
                                    setActivePlayerCharId(parsed);
                                    if (typeof window !== "undefined") {
                                        window.localStorage.setItem("dnd_battlemap_char_id", String(parsed));
                                    }
                                    const matchedTok = tokens.find(
                                        (t) => t.characterId === parsed && t.tokenType === "player"
                                    );
                                    if (matchedTok) setSelectedTokenId(matchedTok.id);
                                }
                            }}
                        >
                            <SelectTrigger className="h-7 text-[11px] w-40 bg-slate-950 border-indigo-500/40 text-indigo-200 font-bold">
                                <SelectValue placeholder="Playing As..." />
                            </SelectTrigger>
                            <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                                {partyCharacters.map((pc) => (
                                    <SelectItem key={pc.id} value={String(pc.id)}>
                                        Playing: {pc.name}
                                    </SelectItem>
                                ))}
                            </SelectContent>
                        </Select>
                    )}

                    {allowRoleSwitch && (
                        <div className="flex bg-slate-950 p-0.5 rounded-lg border border-slate-800">
                            <button
                                type="button"
                                onClick={() => {
                                    setRole("player");
                                    setActiveTool("select");
                                }}
                                className={cn(
                                    "px-2 py-1 rounded-md text-[10px] font-bold transition-colors",
                                    role === "player"
                                        ? "bg-indigo-600 text-white"
                                        : "text-slate-400 hover:text-white"
                                )}
                            >
                                Player View
                            </button>
                            <button
                                type="button"
                                onClick={() => setRole("dm")}
                                className={cn(
                                    "px-2 py-1 rounded-md text-[10px] font-bold transition-colors",
                                    role === "dm"
                                        ? "bg-amber-600 text-white"
                                        : "text-slate-400 hover:text-white"
                                )}
                            >
                                DM Architect
                            </button>
                        </div>
                    )}

                    <Button
                        size="sm"
                        variant={tvDisplayMode ? "default" : "outline"}
                        className={cn(
                            "h-7 px-2 text-[10px] font-bold gap-1",
                            tvDisplayMode
                                ? "bg-emerald-600 hover:bg-emerald-500 text-white"
                                : "border-slate-700 bg-slate-950 text-slate-300"
                        )}
                        onClick={() => setTvDisplayMode(!tvDisplayMode)}
                        title="Toggle Tabletop TV / Shared Screen Display Mode (hides editing chrome)"
                    >
                        <Tv className="w-3.5 h-3.5" />
                        <span className="hidden sm:inline">{tvDisplayMode ? "Exit TV Mode" : "TV Mode"}</span>
                    </Button>

                    <Button
                        size="sm"
                        variant="outline"
                        className="h-7 w-7 p-0 border-slate-700 bg-slate-950 text-slate-300"
                        onClick={() => setIsFullscreen(!isFullscreen)}
                        title={isFullscreen ? "Exit Fullscreen" : "Fullscreen Battle Map"}
                    >
                        {isFullscreen ? <Minimize2 className="w-3.5 h-3.5" /> : <Maximize2 className="w-3.5 h-3.5" />}
                    </Button>
                </div>
            </div>

            {/* Player "It's Your Turn!" Tabletop Reminder Banner (Keeps Physical Dice & Human DM First) */}
            {!tvDisplayMode && role === "player" && myPlayerToken && scene.activeTurnTokenId === myPlayerToken.id && (
                <div className="px-3 py-2 bg-gradient-to-r from-amber-950/90 via-indigo-950/90 to-slate-900 border-b border-amber-400/50 flex items-center justify-between gap-2 flex-wrap">
                    <div className="flex items-center gap-2 flex-wrap">
                        <Badge className="bg-amber-400 text-slate-950 font-black text-[10px] uppercase animate-pulse">
                            ★ It&apos;s Your Turn, {myPlayerToken.name}!
                        </Badge>
                        <span className="text-[11px] text-slate-300 hidden md:inline">
                            Tabletop Checklist (tap to track):
                        </span>
                        {(
                            [
                                { k: "move" as const, label: `Move (${myPlayerToken.speedFt || 30}ft)` },
                                { k: "action" as const, label: "Action" },
                                { k: "bonus" as const, label: "Bonus Action" },
                                { k: "reaction" as const, label: "Reaction" }
                            ]
                        ).map((item) => {
                            const done = turnChecklist[item.k];
                            return (
                                <button
                                    key={item.k}
                                    type="button"
                                    onClick={() =>
                                        setTurnChecklist((prev) => ({ ...prev, [item.k]: !prev[item.k] }))
                                    }
                                    className={cn(
                                        "inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold border transition-colors",
                                        done
                                            ? "bg-emerald-500/20 border-emerald-400/60 text-emerald-300 line-through"
                                            : "bg-slate-950/70 border-slate-700 text-slate-200 hover:border-amber-400/60"
                                    )}
                                >
                                    {done && <Check className="w-2.5 h-2.5" />}
                                    {item.label}
                                </button>
                            );
                        })}
                    </div>
                    <Button
                        size="sm"
                        className="h-7 px-3 text-[11px] font-bold bg-amber-500 hover:bg-amber-400 text-slate-950 gap-1"
                        onClick={() => sendMapCommand({ type: "NEXT_TURN" })}
                    >
                        End My Turn <SkipForward className="w-3 h-3" />
                    </Button>
                </div>
            )}

            <BattleMapInitiativeRibbon
                tokens={tokens}
                scene={scene}
                role={role}
                setSelectedTokenId={setSelectedTokenId}
                sendMapCommand={sendMapCommand}
            />

            {/* Second Bar: Interactive Tools, Dry-Erase Swatches, Snap, Undo/Redo, Range Ring, AoE & DM Spawner */}
            {!tvDisplayMode && (
            <div className="p-2 bg-slate-900/75 border-b border-slate-800 flex items-center justify-between gap-2 flex-wrap">
                <div className="flex items-center gap-1 flex-wrap">
                    {(
                        [
                            { id: "select", label: "Select / Move", icon: Move, dmOnly: false },
                            { id: "pan", label: "Pan", icon: Hand, dmOnly: false },
                            { id: "ruler", label: "Ruler (ft)", icon: Ruler, dmOnly: false },
                            { id: "aoe", label: "Spell AoE", icon: Flame, dmOnly: false },
                            { id: "ping", label: "Ping", icon: Radio, dmOnly: false },
                            { id: "freehand", label: "Draw", icon: Pencil, dmOnly: true },
                            { id: "wall", label: "Wall", icon: BrickWall, dmOnly: true },
                            { id: "door", label: "Door", icon: DoorOpen, dmOnly: true },
                            { id: "rect", label: "Room", icon: Square, dmOnly: true },
                            { id: "circle", label: "Circle", icon: CircleIcon, dmOnly: true },
                            { id: "terrain_difficult", label: "Difficult 2×", icon: AlertTriangle, dmOnly: true },
                            { id: "terrain_water", label: "Water", icon: Waves, dmOnly: true },
                            { id: "terrain_hazard", label: "Hazard", icon: Flame, dmOnly: true },
                            { id: "stamp", label: "Props", icon: Stamp, dmOnly: true },
                            { id: "text", label: "Label", icon: Type, dmOnly: true },
                            { id: "fog", label: "Fog of War", icon: EyeOff, dmOnly: true },
                            { id: "eraser", label: "Eraser", icon: Eraser, dmOnly: true }
                        ] as Array<{ id: MapTool; label: string; icon: any; dmOnly: boolean }>
                    )
                        .filter((t) => !t.dmOnly || role === "dm")
                        .map((tool) => {
                            const Icon = tool.icon;
                            const isActive = activeTool === tool.id;
                            return (
                                <button
                                    key={tool.id}
                                    type="button"
                                    onClick={() => setActiveTool(tool.id)}
                                    className={cn(
                                        "px-2 py-1 rounded-lg text-[11px] font-bold flex items-center gap-1 transition-all",
                                        isActive
                                            ? "bg-indigo-600 text-white shadow-sm"
                                            : "bg-slate-950 border border-slate-800 text-slate-300 hover:border-slate-700"
                                    )}
                                >
                                    <Icon className="w-3.5 h-3.5 shrink-0" />
                                    <span>{tool.label}</span>
                                </button>
                            );
                        })}
                </div>

                {/* Contextual Sub-Controls (AoE Preset, Stamps, Swatches, Grid Snap, Undo/Redo, Range Ring & DM Actions) */}
                <div className="flex items-center gap-1.5 flex-wrap">
                    {activeTool === "stamp" && role === "dm" && (
                        <Select value={selectedStampId} onValueChange={setSelectedStampId}>
                            <SelectTrigger className="h-7 text-[11px] w-44 bg-slate-950 border-amber-500/40 text-amber-200">
                                <SelectValue />
                            </SelectTrigger>
                            <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                                {MAP_STAMP_PRESETS.map((st) => (
                                    <SelectItem key={st.id} value={st.id}>
                                        {st.emoji} {st.label}
                                    </SelectItem>
                                ))}
                            </SelectContent>
                        </Select>
                    )}

                    {role === "dm" &&
                        ["freehand", "wall", "rect", "circle", "text"].includes(activeTool) && (
                            <div className="flex items-center gap-1 px-1.5 py-1 rounded-lg bg-slate-950 border border-slate-800">
                                {DRAW_COLOR_SWATCHES.map((sw) => (
                                    <button
                                        key={sw.hex}
                                        type="button"
                                        title={`Marker Color: ${sw.label}`}
                                        onClick={() => setDrawColor(sw.hex)}
                                        className={cn(
                                            "w-4 h-4 rounded-full border transition-transform",
                                            drawColor === sw.hex
                                                ? "border-white scale-115 ring-1 ring-white"
                                                : "border-slate-700 hover:scale-110"
                                        )}
                                        style={{ backgroundColor: sw.hex }}
                                    />
                                ))}
                            </div>
                        )}

                    <button
                        type="button"
                        onClick={() => setSnapToGrid((s) => !s)}
                        title="Toggle Snap-to-Grid when moving tokens or drawing shapes"
                        className={cn(
                            "h-7 px-2 rounded-lg text-[10px] font-bold flex items-center gap-1 border transition-colors",
                            snapToGrid
                                ? "bg-indigo-950/60 border-indigo-500/50 text-indigo-200"
                                : "bg-slate-950 border-slate-800 text-slate-400"
                        )}
                    >
                        <Magnet className="w-3 h-3" />
                        <span>Snap {snapToGrid ? "ON" : "OFF"}</span>
                    </button>

                    <div className="flex items-center gap-0.5 bg-slate-950 border border-slate-800 rounded-lg p-0.5">
                        <button
                            type="button"
                            onClick={handleUndo}
                            disabled={undoStack.length === 0}
                            title="Undo last map action (Ctrl/Cmd+Z)"
                            className="h-6 w-6 flex items-center justify-center rounded text-slate-300 hover:bg-slate-800 disabled:opacity-35"
                        >
                            <Undo2 className="w-3.5 h-3.5" />
                        </button>
                        <button
                            type="button"
                            onClick={handleRedo}
                            disabled={redoStack.length === 0}
                            title="Redo (Ctrl/Cmd+Shift+Z)"
                            className="h-6 w-6 flex items-center justify-center rounded text-slate-300 hover:bg-slate-800 disabled:opacity-35"
                        >
                            <Redo2 className="w-3.5 h-3.5" />
                        </button>
                    </div>

                    {activeTool === "aoe" && (
                        <div className="flex items-center gap-1">
                            <Select value={selectedAoePresetId} onValueChange={setSelectedAoePresetId}>
                                <SelectTrigger className="h-7 text-[11px] w-48 bg-slate-950 border-amber-500/40 text-amber-200">
                                    <SelectValue />
                                </SelectTrigger>
                                <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                                    {AOE_PRESETS.map((p) => (
                                        <SelectItem key={p.id} value={p.id}>
                                            {p.label}
                                        </SelectItem>
                                    ))}
                                </SelectContent>
                            </Select>
                            {aoeTemplates.length > 0 && (
                                <Button
                                    size="sm"
                                    variant="outline"
                                    className="h-7 text-[10px] px-2 border-slate-700 bg-slate-950 text-slate-300"
                                    onClick={() => sendMapCommand({ type: "CLEAR_AOE" })}
                                >
                                    Clear AoEs
                                </Button>
                            )}
                        </div>
                    )}

                    {activeTool === "text" && role === "dm" && (
                        <Input
                            value={textLabelInput}
                            onChange={(e) => setTextLabelInput(e.target.value)}
                            placeholder="Click map to place label..."
                            className="h-7 w-40 text-xs bg-slate-950 border-amber-500/40 text-white"
                        />
                    )}

                    {/* Weapon / Spell Range Ring Selector */}
                    <Select
                        value={String(rangeRingFt)}
                        onValueChange={(v) => setRangeRingFt(parseInt(v, 10) || 0)}
                    >
                        <SelectTrigger className="h-7 text-[11px] w-40 sm:w-48 bg-slate-950 border-slate-700 text-indigo-200">
                            <SelectValue placeholder="Range Ring..." />
                        </SelectTrigger>
                        <SelectContent className="bg-slate-900 border-slate-700 text-slate-100">
                            {actionRangeOptions.map((opt) => (
                                <SelectItem key={opt.rangeFt} value={String(opt.rangeFt)}>
                                    {opt.label}
                                </SelectItem>
                            ))}
                        </SelectContent>
                    </Select>

                    {role === "dm" && (
                        <>
                            <Button
                                size="sm"
                                className="h-7 text-[11px] px-2.5 bg-rose-600 hover:bg-rose-500 text-white gap-1"
                                onClick={() => setShowMonsterSpawner(!showMonsterSpawner)}
                            >
                                <Plus className="w-3.5 h-3.5" />
                                Spawn Token
                            </Button>
                            <Button
                                size="sm"
                                variant="outline"
                                className="h-7 text-[11px] px-2 border-slate-700 bg-slate-950 text-slate-200 gap-1"
                                onClick={() => sendMapCommand({ type: "SYNC_PARTY_TOKENS" })}
                                title="Pull all active player characters and companions from DB onto the map"
                            >
                                <Users className="w-3.5 h-3.5 text-indigo-400" />
                                Sync Party
                            </Button>
                            <Button
                                size="sm"
                                variant="outline"
                                className="h-7 text-[11px] px-2 border-slate-700 bg-slate-950 text-slate-200 gap-1"
                                onClick={() => {
                                    setNewSceneTitle(scene.title);
                                    setNewSceneWidth(String(scene.widthFt));
                                    setNewSceneHeight(String(scene.heightFt));
                                    setNewSceneCell(String(scene.cellSizeFt));
                                    setBgUrlInput(scene.backgroundUrl || "");
                                    setShowSceneSettings(!showSceneSettings);
                                }}
                            >
                                <Layers className="w-3.5 h-3.5 text-amber-400" />
                                Map Scale &amp; Scenes
                            </Button>
                        </>
                    )}
                </div>
            </div>
            )}

            <BattleMapInspectorPanels
                role={role}
                tvDisplayMode={tvDisplayMode}
                scene={scene}
                shapes={shapes}
                tokens={tokens}
                partyCharacters={partyCharacters}
                referenceToken={referenceToken}
                diagonalRule={diagonalRule}
                showMonsterSpawner={showMonsterSpawner}
                selectedPresetIdx={selectedPresetIdx}
                setSelectedPresetIdx={setSelectedPresetIdx}
                customMonsterName={customMonsterName}
                setCustomMonsterName={setCustomMonsterName}
                customMonsterCount={customMonsterCount}
                setCustomMonsterCount={setCustomMonsterCount}
                customMonsterSize={customMonsterSize}
                setCustomMonsterSize={setCustomMonsterSize}
                handleSpawnMonsters={handleSpawnMonsters}
                showSceneSettings={showSceneSettings}
                setShowSceneSettings={setShowSceneSettings}
                newSceneTitle={newSceneTitle}
                setNewSceneTitle={setNewSceneTitle}
                newSceneWidth={newSceneWidth}
                setNewSceneWidth={setNewSceneWidth}
                newSceneHeight={newSceneHeight}
                setNewSceneHeight={setNewSceneHeight}
                newSceneCell={newSceneCell}
                setNewSceneCell={setNewSceneCell}
                bgUrlInput={bgUrlInput}
                setBgUrlInput={setBgUrlInput}
                selectedElement={selectedElement}
                selectedElementObj={selectedElementObj}
                setSelectedElement={setSelectedElement}
                handleDuplicateSelectedElement={handleDuplicateSelectedElement}
                handleDeleteSelectedElement={handleDeleteSelectedElement}
                selectedToken={selectedToken}
                setSelectedTokenId={setSelectedTokenId}
                canMoveToken={canMoveToken}
                getControllerLabel={getControllerLabel}
                commitWithUndo={commitWithUndo}
                sendMapCommand={sendMapCommand}
            />

            {/* Main Interactive SVG Canvas Viewport */}
            <div
                ref={containerRef}
                className={cn(
                    "relative w-full overflow-hidden bg-slate-950 select-none overscroll-contain",
                    isFullscreen ? "flex-1" : tvDisplayMode ? "h-[72vh]" : "h-[460px] sm:h-[560px]"
                )}
            >
                <svg
                    ref={svgRef}
                    onPointerDown={handleCanvasPointerDown}
                    onPointerMove={handleCanvasPointerMove}
                    onPointerUp={handleCanvasPointerUp}
                    onPointerCancel={handleCanvasPointerUp}
                    className={cn(
                        "w-full h-full touch-none",
                        activeTool === "pan" || isPanning
                            ? "cursor-grab active:cursor-grabbing"
                            : activeTool === "ruler" || activeTool === "aoe" || activeTool === "ping"
                            ? "cursor-crosshair"
                            : "cursor-default"
                    )}
                >
                    <defs>
                        {/* Dynamic Scaled Grid Pattern */}
                        <pattern
                            id={`battlemap-grid-${scene.id}`}
                            width={cellSizeFt * pxPerFoot}
                            height={cellSizeFt * pxPerFoot}
                            patternUnits="userSpaceOnUse"
                        >
                            <path
                                d={`M ${cellSizeFt * pxPerFoot} 0 L 0 0 0 ${cellSizeFt * pxPerFoot}`}
                                fill="none"
                                stroke={scene.gridColor || "#334155"}
                                strokeWidth="1"
                                strokeOpacity="0.55"
                            />
                        </pattern>
                        {/* Difficult Terrain Diagonal Hatch Pattern */}
                        <pattern
                            id="difficult-terrain-hatch"
                            width="12"
                            height="12"
                            patternTransform="rotate(45 0 0)"
                            patternUnits="userSpaceOnUse"
                        >
                            <line
                                x1="0"
                                y1="0"
                                x2="0"
                                y2="12"
                                stroke="#f59e0b"
                                strokeWidth="2"
                                strokeOpacity="0.35"
                            />
                        </pattern>
                    </defs>

                    <g transform={`translate(${panOffset.x}, ${panOffset.y})`}>
                        {/* Map Board Background */}
                        <rect
                            x={0}
                            y={0}
                            width={widthFt * pxPerFoot}
                            height={heightFt * pxPerFoot}
                            fill="#0f172a"
                            stroke="#475569"
                            strokeWidth={2}
                        />

                        {/* Optional DM Background Map Image */}
                        {scene.backgroundUrl && (
                            <image
                                href={scene.backgroundUrl}
                                x={0}
                                y={0}
                                width={widthFt * pxPerFoot}
                                height={heightFt * pxPerFoot}
                                preserveAspectRatio="none"
                                opacity={0.85}
                            />
                        )}

                        {/* Scaled Tactical Grid Overlay */}
                        <rect
                            x={0}
                            y={0}
                            width={widthFt * pxPerFoot}
                            height={heightFt * pxPerFoot}
                            fill={`url(#battlemap-grid-${scene.id})`}
                        />

                        {/* Coordinate Ruler Ticks Along Top & Left Edges (in Feet) */}
                        {Array.from({ length: Math.floor(widthFt / (cellSizeFt * 2)) + 1 }).map((_, i) => {
                            const ft = i * cellSizeFt * 2;
                            return (
                                <text
                                    key={`xtick-${ft}`}
                                    x={ft * pxPerFoot + 3}
                                    y={11}
                                    fill="#64748b"
                                    fontSize="9"
                                    fontFamily="monospace"
                                >
                                    {ft}ft
                                </text>
                            );
                        })}

                        {/* LAYER 1: Drawn Rooms, Terrain Zones, Walls, Doors, Stamps, Freehand & Labels (Selectable, Movable & Resizable!) */}
                        {shapes.map((rawSh: any) => {
                            const sh =
                                draggingElement?.kind === "shape" && draggingElement.id === rawSh.id
                                    ? computeTransformedElement(draggingElement)
                                    : rawSh;
                            const isSelectedEl = selectedElement?.kind === "shape" && selectedElement.id === sh.id;

                            const handleShapePointerDown = (e: React.PointerEvent) => {
                                if (role === "dm" && activeTool === "eraser") {
                                    e.stopPropagation();
                                    commitWithUndo(
                                        { type: "DELETE_SHAPE", textValue: sh.id },
                                        { type: "ADD_SHAPE", shape: rawSh }
                                    );
                                    if (isSelectedEl) setSelectedElement(null);
                                    return;
                                }
                                if (role === "dm" && activeTool === "select") {
                                    e.stopPropagation();
                                    setSelectedElement({ kind: "shape", id: sh.id });
                                    const pt = clientToMapFt(e.clientX, e.clientY, snapToGrid);
                                    setDraggingElement({
                                        kind: "shape",
                                        id: sh.id,
                                        mode: "move",
                                        startPointerXFt: pt.xFt,
                                        startPointerYFt: pt.yFt,
                                        currentPointerXFt: pt.xFt,
                                        currentPointerYFt: pt.yFt,
                                        original: rawSh
                                    });
                                    return;
                                }
                                if (sh.type === "door") {
                                    e.stopPropagation();
                                    sendMapCommand({ type: "TOGGLE_DOOR", textValue: sh.id });
                                }
                            };

                            const startHandleDrag = (mode: ElementDragMode) => (e: React.PointerEvent) => {
                                e.stopPropagation();
                                const pt = clientToMapFt(e.clientX, e.clientY, snapToGrid);
                                setDraggingElement({
                                    kind: "shape",
                                    id: sh.id,
                                    mode,
                                    startPointerXFt: pt.xFt,
                                    startPointerYFt: pt.yFt,
                                    currentPointerXFt: pt.xFt,
                                    currentPointerYFt: pt.yFt,
                                    original: rawSh
                                });
                            };

                            if (
                                sh.type === "rect" ||
                                sh.type === "terrain_difficult" ||
                                sh.type === "terrain_water" ||
                                sh.type === "terrain_hazard"
                            ) {
                                const x = sh.xFt * pxPerFoot;
                                const y = sh.yFt * pxPerFoot;
                                const w = (sh.widthFt || 10) * pxPerFoot;
                                const h = (sh.heightFt || 10) * pxPerFoot;
                                return (
                                    <g
                                        key={sh.id}
                                        onPointerDown={handleShapePointerDown}
                                        className={role === "dm" && activeTool === "select" ? "cursor-move" : undefined}
                                    >
                                        <rect
                                            x={x}
                                            y={y}
                                            width={w}
                                            height={h}
                                            fill={
                                                sh.type === "terrain_difficult"
                                                    ? "url(#difficult-terrain-hatch)"
                                                    : sh.fillColor || "#1e293b33"
                                            }
                                            stroke={isSelectedEl ? "#38bdf8" : sh.color || "#94a3b8"}
                                            strokeWidth={isSelectedEl ? (sh.strokeWidth || 2) + 1.5 : sh.strokeWidth || 2}
                                            strokeDasharray={
                                                sh.type.startsWith("terrain_") ? "6 4" : undefined
                                            }
                                            rx={4}
                                        />
                                        {sh.label && (
                                            <text
                                                x={x + 6}
                                                y={y + 14}
                                                fill={sh.color || "#cbd5e1"}
                                                fontSize="10"
                                                fontWeight="bold"
                                                opacity={0.85}
                                                className="pointer-events-none"
                                            >
                                                {sh.label}
                                            </text>
                                        )}
                                        {isSelectedEl && role === "dm" && (
                                            <>
                                                <rect
                                                    x={x - 2}
                                                    y={y - 2}
                                                    width={w + 4}
                                                    height={h + 4}
                                                    fill="none"
                                                    stroke="#38bdf8"
                                                    strokeWidth={1.5}
                                                    strokeDasharray="4 3"
                                                    className="pointer-events-none"
                                                />
                                                {(
                                                    [
                                                        { mode: "nw" as const, hx: x, hy: y, cur: "cursor-nwse-resize" },
                                                        { mode: "ne" as const, hx: x + w, hy: y, cur: "cursor-nesw-resize" },
                                                        { mode: "sw" as const, hx: x, hy: y + h, cur: "cursor-nesw-resize" },
                                                        { mode: "se" as const, hx: x + w, hy: y + h, cur: "cursor-nwse-resize" }
                                                    ]
                                                ).map((hd) => (
                                                    <circle
                                                        key={hd.mode}
                                                        cx={hd.hx}
                                                        cy={hd.hy}
                                                        r={6}
                                                        fill="#38bdf8"
                                                        stroke="#020617"
                                                        strokeWidth={2}
                                                        className={hd.cur}
                                                        onPointerDown={startHandleDrag(hd.mode)}
                                                    />
                                                ))}
                                                <text
                                                    x={x + w / 2}
                                                    y={y + h + 13}
                                                    textAnchor="middle"
                                                    fill="#38bdf8"
                                                    fontSize="10"
                                                    fontWeight="bold"
                                                    fontFamily="monospace"
                                                    className="pointer-events-none"
                                                >
                                                    {Math.round(sh.widthFt || 10)}×{Math.round(sh.heightFt || 10)} ft
                                                </text>
                                            </>
                                        )}
                                    </g>
                                );
                            }

                            if (sh.type === "circle") {
                                const cx = sh.xFt * pxPerFoot;
                                const cy = sh.yFt * pxPerFoot;
                                const rPx = (sh.radiusFt || 10) * pxPerFoot;
                                return (
                                    <g
                                        key={sh.id}
                                        onPointerDown={handleShapePointerDown}
                                        className={role === "dm" && activeTool === "select" ? "cursor-move" : undefined}
                                    >
                                        <circle
                                            cx={cx}
                                            cy={cy}
                                            r={rPx}
                                            fill={sh.fillColor || "#1e293b33"}
                                            stroke={isSelectedEl ? "#38bdf8" : sh.color || "#cbd5e1"}
                                            strokeWidth={isSelectedEl ? (sh.strokeWidth || 3) + 1.5 : sh.strokeWidth || 3}
                                        />
                                        {sh.label && sh.label !== "Circle" && (
                                            <text
                                                x={cx}
                                                y={cy + 4}
                                                textAnchor="middle"
                                                fill={sh.color || "#cbd5e1"}
                                                fontSize="10"
                                                fontWeight="bold"
                                                className="pointer-events-none"
                                            >
                                                {sh.label}
                                            </text>
                                        )}
                                        {isSelectedEl && role === "dm" && (
                                            <>
                                                <circle
                                                    cx={cx + rPx}
                                                    cy={cy}
                                                    r={6}
                                                    fill="#38bdf8"
                                                    stroke="#020617"
                                                    strokeWidth={2}
                                                    className="cursor-ew-resize"
                                                    onPointerDown={startHandleDrag("radius")}
                                                />
                                                <text
                                                    x={cx}
                                                    y={cy + rPx + 13}
                                                    textAnchor="middle"
                                                    fill="#38bdf8"
                                                    fontSize="10"
                                                    fontWeight="bold"
                                                    fontFamily="monospace"
                                                    className="pointer-events-none"
                                                >
                                                    R {sh.radiusFt || 10} ft
                                                </text>
                                            </>
                                        )}
                                    </g>
                                );
                            }

                            if (sh.type === "wall" || sh.type === "door") {
                                const isDoor = sh.type === "door";
                                const x1 = sh.xFt * pxPerFoot;
                                const y1 = sh.yFt * pxPerFoot;
                                const x2 = (sh.endXFt ?? sh.xFt) * pxPerFoot;
                                const y2 = (sh.endYFt ?? sh.yFt) * pxPerFoot;
                                return (
                                    <g
                                        key={sh.id}
                                        onPointerDown={handleShapePointerDown}
                                        onDoubleClick={(e) => {
                                            if (isDoor) {
                                                e.stopPropagation();
                                                sendMapCommand({ type: "TOGGLE_DOOR", textValue: sh.id });
                                            }
                                        }}
                                        className={
                                            role === "dm" && activeTool === "select"
                                                ? "cursor-move"
                                                : isDoor
                                                ? "cursor-pointer"
                                                : undefined
                                        }
                                    >
                                        {/* Wide invisible hit target so walls/doors are effortless to grab */}
                                        <line
                                            x1={x1}
                                            y1={y1}
                                            x2={x2}
                                            y2={y2}
                                            stroke="transparent"
                                            strokeWidth={16}
                                        />
                                        <line
                                            x1={x1}
                                            y1={y1}
                                            x2={x2}
                                            y2={y2}
                                            stroke={
                                                isSelectedEl
                                                    ? "#38bdf8"
                                                    : isDoor
                                                    ? sh.isOpen
                                                        ? "#22c55e"
                                                        : "#f59e0b"
                                                    : sh.color || "#cbd5e1"
                                            }
                                            strokeWidth={sh.strokeWidth || 5}
                                            strokeDasharray={isDoor && sh.isOpen ? "4 6" : undefined}
                                            strokeLinecap="round"
                                        />
                                        {isSelectedEl && role === "dm" && (
                                            <>
                                                <circle
                                                    cx={x1}
                                                    cy={y1}
                                                    r={6}
                                                    fill="#38bdf8"
                                                    stroke="#020617"
                                                    strokeWidth={2}
                                                    className="cursor-grab"
                                                    onPointerDown={startHandleDrag("p1")}
                                                />
                                                <circle
                                                    cx={x2}
                                                    cy={y2}
                                                    r={6}
                                                    fill="#38bdf8"
                                                    stroke="#020617"
                                                    strokeWidth={2}
                                                    className="cursor-grab"
                                                    onPointerDown={startHandleDrag("p2")}
                                                />
                                            </>
                                        )}
                                    </g>
                                );
                            }

                            if (sh.type === "freehand" && sh.points && sh.points.length > 1) {
                                const pts = sh.points
                                    .map((p: any) => `${p.xFt * pxPerFoot},${p.yFt * pxPerFoot}`)
                                    .join(" ");
                                return (
                                    <g
                                        key={sh.id}
                                        onPointerDown={handleShapePointerDown}
                                        className={role === "dm" && activeTool === "select" ? "cursor-move" : undefined}
                                    >
                                        <polyline
                                            points={pts}
                                            fill="none"
                                            stroke="transparent"
                                            strokeWidth={14}
                                        />
                                        <polyline
                                            points={pts}
                                            fill="none"
                                            stroke={isSelectedEl ? "#38bdf8" : sh.color || "#cbd5e1"}
                                            strokeWidth={sh.strokeWidth || 3}
                                            strokeLinecap="round"
                                            strokeLinejoin="round"
                                        />
                                    </g>
                                );
                            }

                            if (sh.type === "stamp") {
                                const parsed = parseStampLabel(sh.label);
                                const sx = sh.xFt * pxPerFoot;
                                const sy = sh.yFt * pxPerFoot;
                                const r = Math.max(6, 2.2 * pxPerFoot);
                                return (
                                    <g
                                        key={sh.id}
                                        transform={`translate(${sx}, ${sy})`}
                                        onPointerDown={handleShapePointerDown}
                                        className={role === "dm" && activeTool === "select" ? "cursor-move" : undefined}
                                    >
                                        <circle
                                            r={r}
                                            fill="#0f172acc"
                                            stroke={isSelectedEl ? "#38bdf8" : sh.color || "#94a3b8"}
                                            strokeWidth={isSelectedEl ? 2.5 : 1.5}
                                            strokeDasharray={isSelectedEl ? "4 2" : undefined}
                                        />
                                        <text
                                            y={5}
                                            textAnchor="middle"
                                            fontSize={Math.max(12, r * 0.9)}
                                            className="pointer-events-none"
                                        >
                                            {parsed.emoji}
                                        </text>
                                        <text
                                            y={r + 11}
                                            textAnchor="middle"
                                            fill={sh.color || "#cbd5e1"}
                                            fontSize="9"
                                            fontWeight="bold"
                                            className="pointer-events-none"
                                            style={{ textShadow: "0 1px 2px rgba(0,0,0,0.9)" }}
                                        >
                                            {parsed.displayLabel}
                                        </text>
                                    </g>
                                );
                            }

                            if (sh.type === "text" && sh.label) {
                                return (
                                    <g
                                        key={sh.id}
                                        onPointerDown={handleShapePointerDown}
                                        transform={`translate(${sh.xFt * pxPerFoot}, ${sh.yFt * pxPerFoot})`}
                                        className={role === "dm" && activeTool === "select" ? "cursor-move" : undefined}
                                    >
                                        <rect
                                            x={-4}
                                            y={-12}
                                            width={sh.label.length * 6.5 + 10}
                                            height={18}
                                            rx={4}
                                            fill="#0f172acc"
                                            stroke={isSelectedEl ? "#38bdf8" : sh.color || "#fbbf24"}
                                            strokeWidth={isSelectedEl ? 2 : 1}
                                        />
                                        <text
                                            x={2}
                                            y={1}
                                            fill={sh.color || "#fbbf24"}
                                            fontSize="11"
                                            fontWeight="bold"
                                            className="pointer-events-none"
                                        >
                                            {sh.label}
                                        </text>
                                    </g>
                                );
                            }
                            return null;
                        })}

                        <BattleMapPreTokenOverlays
                            referenceToken={referenceToken}
                            rangeRingFt={rangeRingFt}
                            aoeTemplates={aoeTemplates}
                            draggingElement={draggingElement}
                            computeTransformedElement={computeTransformedElement}
                            selectedElement={selectedElement}
                            pxPerFoot={pxPerFoot}
                            activeTool={activeTool}
                            role={role}
                            snapToGrid={snapToGrid}
                            clientToMapFt={clientToMapFt}
                            setSelectedTokenId={setSelectedTokenId}
                            setSelectedElement={setSelectedElement}
                            setDraggingElement={setDraggingElement}
                            commitWithUndo={commitWithUndo}
                        />

                        <BattleMapTokenLayer
                            sortedTokens={sortedTokens}
                            scene={scene}
                            role={role}
                            activeTool={activeTool}
                            pxPerFoot={pxPerFoot}
                            selectedTokenId={selectedTokenId}
                            draggingToken={draggingToken}
                            canMoveToken={canMoveToken}
                            setSelectedElement={setSelectedElement}
                            setSelectedTokenId={setSelectedTokenId}
                            setDraggingToken={setDraggingToken}
                            sendMapCommand={sendMapCommand}
                        />

                        <BattleMapPostTokenOverlays
                            scene={scene}
                            fogZones={fogZones}
                            shapes={shapes}
                            tokens={tokens}
                            draggingElement={draggingElement}
                            draggingToken={draggingToken}
                            activeDragTool={activeDragTool}
                            computeTransformedElement={computeTransformedElement}
                            selectedElement={selectedElement}
                            pxPerFoot={pxPerFoot}
                            activeTool={activeTool}
                            role={role}
                            diagonalRule={diagonalRule}
                            drawColor={drawColor}
                            selectedAoePresetId={selectedAoePresetId}
                            snapToGrid={snapToGrid}
                            clientToMapFt={clientToMapFt}
                            setSelectedTokenId={setSelectedTokenId}
                            setSelectedElement={setSelectedElement}
                            setDraggingElement={setDraggingElement}
                            commitWithUndo={commitWithUndo}
                        />
                    </g>
                </svg>

                {/* Floating Bottom-Left Zoom & Camera Controls */}
                <div className="absolute bottom-3 left-3 flex items-center gap-1 bg-slate-900/90 backdrop-blur-md p-1 rounded-xl border border-slate-800 shadow-lg">
                    <Button
                        size="sm"
                        variant="ghost"
                        className="h-7 w-7 p-0 text-slate-300 hover:text-white"
                        onClick={() => zoomAtViewportCenter(1 / 1.25)}
                        title="Zoom Out (Larger Battlefield View)"
                    >
                        <ZoomOut className="w-3.5 h-3.5" />
                    </Button>
                    <span className="text-[10px] font-mono font-bold px-1.5 text-slate-300">
                        {Math.round((pxPerFoot / 6) * 100)}%
                    </span>
                    <Button
                        size="sm"
                        variant="ghost"
                        className="h-7 w-7 p-0 text-slate-300 hover:text-white"
                        onClick={() => zoomAtViewportCenter(1.25)}
                        title="Zoom In (Close-Up Tactical View)"
                    >
                        <ZoomIn className="w-3.5 h-3.5" />
                    </Button>
                    <Button
                        size="sm"
                        variant="ghost"
                        className="h-7 px-2 text-[10px] font-bold text-slate-300 hover:text-white"
                        onClick={handleFitToScreen}
                    >
                        Fit Map
                    </Button>
                    {(myPlayerToken || selectedToken) && (
                        <Button
                            size="sm"
                            variant="ghost"
                            className="h-7 px-2 text-[10px] font-bold text-indigo-300 hover:text-white gap-1"
                            onClick={handleCenterOnMyToken}
                        >
                            <Crosshair className="w-3 h-3" />
                            Center Token
                        </Button>
                    )}
                </div>

                {/* Floating Bottom-Right Live Target Distance Radar (Exact Feet from Your Character to Enemies) */}
                {enemyDistances.length > 0 && (
                    <div className="absolute bottom-3 right-3 max-w-[260px] bg-slate-900/90 backdrop-blur-md p-2.5 rounded-xl border border-slate-800 shadow-lg space-y-1">
                        <div className="text-[9px] font-bold uppercase tracking-wider text-amber-400 flex items-center justify-between gap-2">
                            <span>Target Distances (from {referenceToken?.name})</span>
                        </div>
                        <div className="space-y-1 max-h-28 overflow-y-auto">
                            {enemyDistances.map((en) => (
                                <button
                                    key={en.id}
                                    type="button"
                                    onClick={() => setSelectedTokenId(en.id)}
                                    className="w-full flex items-center justify-between gap-2 text-[11px] px-1.5 py-0.5 rounded hover:bg-slate-800 text-left"
                                >
                                    <span className="truncate text-slate-200 flex items-center gap-1">
                                        <span
                                            className="w-2 h-2 rounded-full shrink-0"
                                            style={{ backgroundColor: en.color }}
                                        />
                                        {en.name}
                                        {en.state === "bloodied" && (
                                            <span className="text-[9px] text-amber-400">🩸</span>
                                        )}
                                    </span>
                                    <span
                                        className={cn(
                                            "font-mono font-bold shrink-0",
                                            en.distanceFt <= 5
                                                ? "text-red-400"
                                                : en.distanceFt <= 30
                                                ? "text-amber-300"
                                                : "text-emerald-300"
                                        )}
                                    >
                                        {en.distanceFt} ft.
                                    </span>
                                </button>
                            ))}
                        </div>
                    </div>
                )}
            </div>
        </div>
    );
}
