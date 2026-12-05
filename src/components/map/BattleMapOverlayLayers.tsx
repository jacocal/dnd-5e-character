"use client";

import React from "react";
import { isTokenInsideAoe } from "./battleMapGeometry";
import {
    AOE_PRESETS,
    calculateTacticalDistanceFt,
    type DraggingElementState,
    type ElementDragMode,
    type MapTool,
    type SelectedElement
} from "./battleMapTypes";

export interface BattleMapPreTokenOverlaysProps {
    referenceToken: any;
    rangeRingFt: number;
    aoeTemplates: any[];
    draggingElement: DraggingElementState | null;
    computeTransformedElement: (drag: DraggingElementState) => any;
    selectedElement: SelectedElement;
    pxPerFoot: number;
    activeTool: MapTool;
    role: "player" | "dm";
    snapToGrid: boolean;
    clientToMapFt: (clientX: number, clientY: number, snap?: boolean) => { xFt: number; yFt: number };
    setSelectedTokenId: React.Dispatch<React.SetStateAction<string | null>>;
    setSelectedElement: React.Dispatch<React.SetStateAction<SelectedElement>>;
    setDraggingElement: React.Dispatch<React.SetStateAction<DraggingElementState | null>>;
    commitWithUndo: (doCmd: any, undoCmd: any) => void;
}

export function BattleMapPreTokenOverlays({
    referenceToken,
    rangeRingFt,
    aoeTemplates,
    draggingElement,
    computeTransformedElement,
    selectedElement,
    pxPerFoot,
    activeTool,
    role,
    snapToGrid,
    clientToMapFt,
    setSelectedTokenId,
    setSelectedElement,
    setDraggingElement,
    commitWithUndo
}: BattleMapPreTokenOverlaysProps) {
    return (
        <>
                        {/* LAYER 2: Weapon / Spell Range Ring around Reference Token */}
                        {rangeRingFt > 0 && referenceToken && (
                            <g className="pointer-events-none">
                                <circle
                                    cx={referenceToken.xFt * pxPerFoot}
                                    cy={referenceToken.yFt * pxPerFoot}
                                    r={rangeRingFt * pxPerFoot}
                                    fill="#6366f112"
                                    stroke="#818cf8"
                                    strokeWidth={2}
                                    strokeDasharray="8 4"
                                />
                                <text
                                    x={referenceToken.xFt * pxPerFoot}
                                    y={(referenceToken.yFt - rangeRingFt) * pxPerFoot - 6}
                                    textAnchor="middle"
                                    fill="#a5b4fc"
                                    fontSize="11"
                                    fontWeight="bold"
                                    fontFamily="monospace"
                                >
                                    Range: {rangeRingFt} ft.
                                </text>
                            </g>
                        )}

                        {/* LAYER 3: Active Spell AoE Templates (Selectable, Movable, Re-Aimable!) */}
                        {aoeTemplates.map((rawAoe: any) => {
                            const aoe =
                                draggingElement?.kind === "aoe" && draggingElement.id === rawAoe.id
                                    ? computeTransformedElement(draggingElement)
                                    : rawAoe;
                            const isSelectedAoe = selectedElement?.kind === "aoe" && selectedElement.id === aoe.id;
                            const ox = aoe.originXFt * pxPerFoot;
                            const oy = aoe.originYFt * pxPerFoot;
                            const tx = aoe.targetXFt * pxPerFoot;
                            const ty = aoe.targetYFt * pxPerFoot;
                            const sPx = aoe.sizeFt * pxPerFoot;
                            const angleRad = Math.atan2(ty - oy, tx - ox);
                            const endX = ox + sPx * Math.cos(angleRad);
                            const endY = oy + sPx * Math.sin(angleRad);

                            const handleAoePointerDown = (e: React.PointerEvent) => {
                                if (activeTool === "eraser") {
                                    e.stopPropagation();
                                    commitWithUndo(
                                        { type: "DELETE_AOE", textValue: aoe.id },
                                        { type: "UPSERT_AOE", aoeTemplate: rawAoe }
                                    );
                                    if (isSelectedAoe) setSelectedElement(null);
                                    return;
                                }
                                if (activeTool === "select") {
                                    e.stopPropagation();
                                    setSelectedElement({ kind: "aoe", id: aoe.id });
                                    const pt = clientToMapFt(e.clientX, e.clientY, snapToGrid);
                                    setDraggingElement({
                                        kind: "aoe",
                                        id: aoe.id,
                                        mode: "move",
                                        startPointerXFt: pt.xFt,
                                        startPointerYFt: pt.yFt,
                                        currentPointerXFt: pt.xFt,
                                        currentPointerYFt: pt.yFt,
                                        original: rawAoe
                                    });
                                }
                            };

                            const startAoeHandle = (mode: "aoe_origin" | "aoe_target") => (e: React.PointerEvent) => {
                                e.stopPropagation();
                                const pt = clientToMapFt(e.clientX, e.clientY, snapToGrid);
                                setDraggingElement({
                                    kind: "aoe",
                                    id: aoe.id,
                                    mode,
                                    startPointerXFt: pt.xFt,
                                    startPointerYFt: pt.yFt,
                                    currentPointerXFt: pt.xFt,
                                    currentPointerYFt: pt.yFt,
                                    original: rawAoe
                                });
                            };

                            const renderAoeHandles = () =>
                                isSelectedAoe ? (
                                    <>
                                        <circle
                                            cx={ox}
                                            cy={oy}
                                            r={6}
                                            fill="#38bdf8"
                                            stroke="#020617"
                                            strokeWidth={2}
                                            className="cursor-move"
                                            onPointerDown={startAoeHandle("aoe_origin")}
                                        />
                                        {(aoe.shape === "cone" || aoe.shape === "line") && (
                                            <circle
                                                cx={endX}
                                                cy={endY}
                                                r={6}
                                                fill="#fbbf24"
                                                stroke="#020617"
                                                strokeWidth={2}
                                                className="cursor-grab"
                                                onPointerDown={startAoeHandle("aoe_target")}
                                            />
                                        )}
                                    </>
                                ) : null;

                            if (aoe.shape === "sphere") {
                                return (
                                    <g
                                        key={aoe.id}
                                        onPointerDown={handleAoePointerDown}
                                        className={activeTool === "select" ? "cursor-move" : undefined}
                                    >
                                        <circle
                                            cx={ox}
                                            cy={oy}
                                            r={sPx}
                                            fill={`${aoe.color}33`}
                                            stroke={isSelectedAoe ? "#38bdf8" : aoe.color}
                                            strokeWidth={isSelectedAoe ? 3 : 2}
                                            strokeDasharray="6 3"
                                        />
                                        <text
                                            x={ox}
                                            y={oy - sPx - 5}
                                            textAnchor="middle"
                                            fill={aoe.color}
                                            fontSize="10"
                                            fontWeight="bold"
                                            className="pointer-events-none"
                                        >
                                            {aoe.label} ({aoe.sizeFt}ft)
                                        </text>
                                        {renderAoeHandles()}
                                    </g>
                                );
                            }

                            if (aoe.shape === "cube") {
                                return (
                                    <g
                                        key={aoe.id}
                                        onPointerDown={handleAoePointerDown}
                                        className={activeTool === "select" ? "cursor-move" : undefined}
                                    >
                                        <rect
                                            x={ox - sPx / 2}
                                            y={oy - sPx / 2}
                                            width={sPx}
                                            height={sPx}
                                            fill={`${aoe.color}33`}
                                            stroke={isSelectedAoe ? "#38bdf8" : aoe.color}
                                            strokeWidth={isSelectedAoe ? 3 : 2}
                                            strokeDasharray="6 3"
                                        />
                                        <text
                                            x={ox}
                                            y={oy - sPx / 2 - 5}
                                            textAnchor="middle"
                                            fill={aoe.color}
                                            fontSize="10"
                                            fontWeight="bold"
                                            className="pointer-events-none"
                                        >
                                            {aoe.label}
                                        </text>
                                        {renderAoeHandles()}
                                    </g>
                                );
                            }

                            if (aoe.shape === "cone") {
                                // 53.13-degree D&D 5e cone (width at end equals length)
                                const halfAngle = 0.4636;
                                const x1 = ox + sPx * Math.cos(angleRad - halfAngle);
                                const y1 = oy + sPx * Math.sin(angleRad - halfAngle);
                                const x2 = ox + sPx * Math.cos(angleRad + halfAngle);
                                const y2 = oy + sPx * Math.sin(angleRad + halfAngle);
                                return (
                                    <g
                                        key={aoe.id}
                                        onPointerDown={handleAoePointerDown}
                                        className={activeTool === "select" ? "cursor-move" : undefined}
                                    >
                                        <polygon
                                            points={`${ox},${oy} ${x1},${y1} ${x2},${y2}`}
                                            fill={`${aoe.color}38`}
                                            stroke={isSelectedAoe ? "#38bdf8" : aoe.color}
                                            strokeWidth={isSelectedAoe ? 3 : 2}
                                        />
                                        <text
                                            x={(ox + x1 + x2) / 3}
                                            y={(oy + y1 + y2) / 3}
                                            textAnchor="middle"
                                            fill="#ffffff"
                                            fontSize="10"
                                            fontWeight="bold"
                                            className="pointer-events-none"
                                        >
                                            {aoe.sizeFt}ft Cone
                                        </text>
                                        {renderAoeHandles()}
                                    </g>
                                );
                            }

                            if (aoe.shape === "line") {
                                return (
                                    <g
                                        key={aoe.id}
                                        onPointerDown={handleAoePointerDown}
                                        className={activeTool === "select" ? "cursor-move" : undefined}
                                    >
                                        <line
                                            x1={ox}
                                            y1={oy}
                                            x2={endX}
                                            y2={endY}
                                            stroke={isSelectedAoe ? "#38bdf8" : aoe.color}
                                            strokeWidth={(aoe.widthFt || 5) * pxPerFoot}
                                            strokeOpacity={0.4}
                                            strokeLinecap="round"
                                        />
                                        <text
                                            x={(ox + endX) / 2}
                                            y={(oy + endY) / 2 - 8}
                                            textAnchor="middle"
                                            fill={aoe.color}
                                            fontSize="10"
                                            fontWeight="bold"
                                            className="pointer-events-none"
                                        >
                                            {aoe.label}
                                        </text>
                                        {renderAoeHandles()}
                                    </g>
                                );
                            }
                            return null;
                        })}

        </>
    );
}

export interface BattleMapPostTokenOverlaysProps {
    scene: any;
    fogZones: any[];
    shapes: any[];
    tokens: any[];
    draggingElement: DraggingElementState | null;
    draggingToken: {
        tokenId: string;
        startXFt: number;
        startYFt: number;
        currentXFt: number;
        currentYFt: number;
    } | null;
    activeDragTool: any;
    computeTransformedElement: (drag: DraggingElementState) => any;
    selectedElement: SelectedElement;
    pxPerFoot: number;
    activeTool: MapTool;
    role: "player" | "dm";
    diagonalRule: string;
    drawColor: string;
    selectedAoePresetId: string;
    snapToGrid: boolean;
    clientToMapFt: (clientX: number, clientY: number, snap?: boolean) => { xFt: number; yFt: number };
    setSelectedTokenId: React.Dispatch<React.SetStateAction<string | null>>;
    setSelectedElement: React.Dispatch<React.SetStateAction<SelectedElement>>;
    setDraggingElement: React.Dispatch<React.SetStateAction<DraggingElementState | null>>;
    commitWithUndo: (doCmd: any, undoCmd: any) => void;
}

export function BattleMapPostTokenOverlays({
    scene,
    fogZones,
    shapes,
    tokens,
    draggingElement,
    draggingToken,
    activeDragTool,
    computeTransformedElement,
    selectedElement,
    pxPerFoot,
    activeTool,
    role,
    diagonalRule,
    drawColor,
    selectedAoePresetId,
    snapToGrid,
    clientToMapFt,
    setSelectedTokenId,
    setSelectedElement,
    setDraggingElement,
    commitWithUndo
}: BattleMapPostTokenOverlaysProps) {
    return (
        <>
                        {/* LAYER 5: Fog of War Zones (Opaque to Players, Selectable/Movable/Resizable for DM!) */}
                        {fogZones.map((rawFz: any) => {
                            const fz =
                                draggingElement?.kind === "fog" && draggingElement.id === rawFz.id
                                    ? computeTransformedElement(draggingElement)
                                    : rawFz;
                            const isSelectedFog = selectedElement?.kind === "fog" && selectedElement.id === fz.id;
                            const fx = fz.xFt * pxPerFoot;
                            const fy = fz.yFt * pxPerFoot;
                            const fw = fz.widthFt * pxPerFoot;
                            const fh = fz.heightFt * pxPerFoot;

                            const startFogHandle = (mode: ElementDragMode) => (e: React.PointerEvent) => {
                                e.stopPropagation();
                                const pt = clientToMapFt(e.clientX, e.clientY, snapToGrid);
                                setDraggingElement({
                                    kind: "fog",
                                    id: fz.id,
                                    mode,
                                    startPointerXFt: pt.xFt,
                                    startPointerYFt: pt.yFt,
                                    currentPointerXFt: pt.xFt,
                                    currentPointerYFt: pt.yFt,
                                    original: rawFz
                                });
                            };

                            return (
                                <g
                                    key={fz.id}
                                    onPointerDown={(e) => {
                                        if (role !== "dm") return;
                                        if (activeTool === "eraser" || activeTool === "fog") {
                                            e.stopPropagation();
                                            commitWithUndo(
                                                { type: "DELETE_FOG", textValue: fz.id },
                                                { type: "ADD_FOG", fogZone: rawFz }
                                            );
                                            if (isSelectedFog) setSelectedElement(null);
                                            return;
                                        }
                                        if (activeTool === "select") {
                                            e.stopPropagation();
                                            setSelectedElement({ kind: "fog", id: fz.id });
                                            const pt = clientToMapFt(e.clientX, e.clientY, snapToGrid);
                                            setDraggingElement({
                                                kind: "fog",
                                                id: fz.id,
                                                mode: "move",
                                                startPointerXFt: pt.xFt,
                                                startPointerYFt: pt.yFt,
                                                currentPointerXFt: pt.xFt,
                                                currentPointerYFt: pt.yFt,
                                                original: rawFz
                                            });
                                        }
                                    }}
                                    className={
                                        role === "dm"
                                            ? activeTool === "select"
                                                ? "cursor-move"
                                                : "cursor-pointer"
                                            : "pointer-events-none"
                                    }
                                >
                                    <rect
                                        x={fx}
                                        y={fy}
                                        width={fw}
                                        height={fh}
                                        fill="#020617"
                                        fillOpacity={role === "dm" ? 0.45 : 0.97}
                                        stroke={role === "dm" ? (isSelectedFog ? "#38bdf8" : "#a855f7") : "#020617"}
                                        strokeWidth={role === "dm" ? (isSelectedFog ? 3 : 2) : 0}
                                        strokeDasharray={role === "dm" ? "6 4" : undefined}
                                    />
                                    {role === "dm" && (
                                        <text
                                            x={fx + fw / 2}
                                            y={fy + fh / 2}
                                            textAnchor="middle"
                                            fill="#d8b4fe"
                                            fontSize="10"
                                            fontWeight="bold"
                                            className="pointer-events-none"
                                        >
                                            👁️ Fog ({Math.round(fz.widthFt)}×{Math.round(fz.heightFt)} ft)
                                        </text>
                                    )}
                                    {role === "dm" && isSelectedFog && (
                                        <>
                                            {(
                                                [
                                                    { mode: "nw" as const, hx: fx, hy: fy, cur: "cursor-nwse-resize" },
                                                    { mode: "ne" as const, hx: fx + fw, hy: fy, cur: "cursor-nesw-resize" },
                                                    { mode: "sw" as const, hx: fx, hy: fy + fh, cur: "cursor-nesw-resize" },
                                                    { mode: "se" as const, hx: fx + fw, hy: fy + fh, cur: "cursor-nwse-resize" }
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
                                                    onPointerDown={startFogHandle(hd.mode)}
                                                />
                                            ))}
                                        </>
                                    )}
                                </g>
                            );
                        })}

                        {/* LAYER 6: Live Token Movement Vector & Speed Budget Ruler */}
                        {draggingToken && (() => {
                            const movedToken = tokens.find((t) => t.id === draggingToken.tokenId);
                            const speedLimit = movedToken?.speedFt || 30;
                            const dist = calculateTacticalDistanceFt(
                                draggingToken.startXFt,
                                draggingToken.startYFt,
                                draggingToken.currentXFt,
                                draggingToken.currentYFt,
                                diagonalRule,
                                shapes
                            );
                            const strokeColor =
                                dist.totalFt <= speedLimit
                                    ? "#22c55e"
                                    : dist.totalFt <= speedLimit * 2
                                    ? "#f59e0b"
                                    : "#ef4444";
                            const x1 = draggingToken.startXFt * pxPerFoot;
                            const y1 = draggingToken.startYFt * pxPerFoot;
                            const x2 = draggingToken.currentXFt * pxPerFoot;
                            const y2 = draggingToken.currentYFt * pxPerFoot;
                            const midX = (x1 + x2) / 2;
                            const midY = (y1 + y2) / 2 - 14;

                            return (
                                <g className="pointer-events-none">
                                    <circle
                                        cx={x1}
                                        cy={y1}
                                        r={6}
                                        fill={strokeColor}
                                        fillOpacity={0.5}
                                    />
                                    <line
                                        x1={x1}
                                        y1={y1}
                                        x2={x2}
                                        y2={y2}
                                        stroke={strokeColor}
                                        strokeWidth={3.5}
                                        strokeDasharray="6 4"
                                    />
                                    <rect
                                        x={midX - 65}
                                        y={midY - 13}
                                        width={130}
                                        height={20}
                                        rx={6}
                                        fill="#020617ee"
                                        stroke={strokeColor}
                                        strokeWidth={1.5}
                                    />
                                    <text
                                        x={midX}
                                        y={midY + 1}
                                        textAnchor="middle"
                                        fill={strokeColor}
                                        fontSize="11"
                                        fontWeight="bold"
                                        fontFamily="monospace"
                                    >
                                        {dist.totalFt} / {speedLimit} ft
                                        {dist.terrainPenaltyFt > 0 ? " (2× Diff)" : ""}
                                        {dist.totalFt > speedLimit && dist.totalFt <= speedLimit * 2
                                            ? " [DASH]"
                                            : ""}
                                    </text>
                                </g>
                            );
                        })()}

                        {/* LAYER 7: True Live Ghost Previews for Rooms, Circles, Terrain, Fog, Walls, Freehand, AoE & Ruler */}
                        {activeDragTool && (() => {
                            const dt = activeDragTool;
                            const x1 = dt.startXFt * pxPerFoot;
                            const y1 = dt.startYFt * pxPerFoot;
                            const x2 = dt.currentXFt * pxPerFoot;
                            const y2 = dt.currentYFt * pxPerFoot;

                            // 1. Live Rectangle / Terrain / Fog Ghost Preview
                            if (
                                ["rect", "terrain_difficult", "terrain_water", "terrain_hazard", "fog"].includes(
                                    dt.tool
                                )
                            ) {
                                const minXFt = Math.min(dt.startXFt, dt.currentXFt);
                                const minYFt = Math.min(dt.startYFt, dt.currentYFt);
                                const wFt = Math.max(5, Math.abs(dt.currentXFt - dt.startXFt));
                                const hFt = Math.max(5, Math.abs(dt.currentYFt - dt.startYFt));
                                const rx = minXFt * pxPerFoot;
                                const ry = minYFt * pxPerFoot;
                                const rw = wFt * pxPerFoot;
                                const rh = hFt * pxPerFoot;
                                const previewColor =
                                    dt.tool === "fog"
                                        ? "#a855f7"
                                        : dt.tool === "terrain_difficult"
                                        ? "#d97706"
                                        : dt.tool === "terrain_water"
                                        ? "#0ea5e9"
                                        : dt.tool === "terrain_hazard"
                                        ? "#ef4444"
                                        : drawColor;
                                return (
                                    <g className="pointer-events-none">
                                        <rect
                                            x={rx}
                                            y={ry}
                                            width={rw}
                                            height={rh}
                                            fill={dt.tool === "fog" ? "#02061788" : `${previewColor}33`}
                                            stroke={previewColor}
                                            strokeWidth={2.5}
                                            strokeDasharray="6 4"
                                            rx={4}
                                        />
                                        <rect
                                            x={rx + rw / 2 - 44}
                                            y={ry + rh / 2 - 10}
                                            width={88}
                                            height={20}
                                            rx={6}
                                            fill="#020617ee"
                                            stroke={previewColor}
                                        />
                                        <text
                                            x={rx + rw / 2}
                                            y={ry + rh / 2 + 4}
                                            textAnchor="middle"
                                            fill={previewColor}
                                            fontSize="11"
                                            fontWeight="bold"
                                            fontFamily="monospace"
                                        >
                                            {Math.round(wFt)}×{Math.round(hFt)} ft
                                        </text>
                                    </g>
                                );
                            }

                            // 2. Live Circle Ghost Preview
                            if (dt.tool === "circle") {
                                const rFt = Math.max(
                                    5,
                                    Math.round(Math.hypot(dt.currentXFt - dt.startXFt, dt.currentYFt - dt.startYFt) * 2) /
                                        2
                                );
                                const rPx = rFt * pxPerFoot;
                                return (
                                    <g className="pointer-events-none">
                                        <circle
                                            cx={x1}
                                            cy={y1}
                                            r={rPx}
                                            fill={`${drawColor}28`}
                                            stroke={drawColor}
                                            strokeWidth={2.5}
                                            strokeDasharray="6 4"
                                        />
                                        <line
                                            x1={x1}
                                            y1={y1}
                                            x2={x2}
                                            y2={y2}
                                            stroke={drawColor}
                                            strokeWidth={1.5}
                                            strokeDasharray="3 3"
                                        />
                                        <rect
                                            x={x1 - 54}
                                            y={y1 - rPx - 24}
                                            width={108}
                                            height={19}
                                            rx={6}
                                            fill="#020617ee"
                                            stroke={drawColor}
                                        />
                                        <text
                                            x={x1}
                                            y={y1 - rPx - 11}
                                            textAnchor="middle"
                                            fill={drawColor}
                                            fontSize="10"
                                            fontWeight="bold"
                                            fontFamily="monospace"
                                        >
                                            R {rFt}ft (Dia {rFt * 2}ft)
                                        </text>
                                    </g>
                                );
                            }

                            // 3. Live Freehand Stroke Preview
                            if (dt.tool === "freehand" && dt.points.length > 1) {
                                const pts = dt.points
                                    .map((p: any) => `${p.xFt * pxPerFoot},${p.yFt * pxPerFoot}`)
                                    .join(" ");
                                return (
                                    <polyline
                                        points={pts}
                                        fill="none"
                                        stroke={drawColor}
                                        strokeWidth={3.5}
                                        strokeLinecap="round"
                                        strokeLinejoin="round"
                                        opacity={0.85}
                                        className="pointer-events-none"
                                    />
                                );
                            }

                            // 4. Live Spell AoE Ghost Preview + Affected Token Rings & Ally Friendly-Fire Warning
                            if (dt.tool === "aoe") {
                                const preset =
                                    AOE_PRESETS.find((p) => p.id === selectedAoePresetId) || AOE_PRESETS[0];
                                const previewAoe = {
                                    shape: preset.shape,
                                    originXFt: dt.startXFt,
                                    originYFt: dt.startYFt,
                                    targetXFt:
                                        dt.currentXFt === dt.startXFt && dt.currentYFt === dt.startYFt
                                            ? dt.startXFt + preset.sizeFt
                                            : dt.currentXFt,
                                    targetYFt: dt.currentYFt,
                                    sizeFt: preset.sizeFt,
                                    widthFt: preset.widthFt
                                };
                                const sPx = preset.sizeFt * pxPerFoot;
                                const angleRad = Math.atan2(
                                    (previewAoe.targetYFt - previewAoe.originYFt) * pxPerFoot,
                                    (previewAoe.targetXFt - previewAoe.originXFt) * pxPerFoot
                                );
                                const hitTokens = tokens.filter(
                                    (t) =>
                                        t.state !== "dead" &&
                                        (!t.isHidden || role === "dm") &&
                                        isTokenInsideAoe(t.xFt, t.yFt, previewAoe)
                                );
                                const hitAllies = hitTokens.filter(
                                    (t) => t.tokenType === "player" || t.tokenType === "companion"
                                );
                                const halfAngle = 0.4636;
                                const cx1 = x1 + sPx * Math.cos(angleRad - halfAngle);
                                const cy1 = y1 + sPx * Math.sin(angleRad - halfAngle);
                                const cx2 = x1 + sPx * Math.cos(angleRad + halfAngle);
                                const cy2 = y1 + sPx * Math.sin(angleRad + halfAngle);
                                const lx2 = x1 + sPx * Math.cos(angleRad);
                                const ly2 = y1 + sPx * Math.sin(angleRad);

                                return (
                                    <g className="pointer-events-none">
                                        {preset.shape === "sphere" && (
                                            <circle
                                                cx={x1}
                                                cy={y1}
                                                r={sPx}
                                                fill={`${preset.color}38`}
                                                stroke={preset.color}
                                                strokeWidth={2.5}
                                                strokeDasharray="6 3"
                                            />
                                        )}
                                        {preset.shape === "cube" && (
                                            <rect
                                                x={x1 - sPx / 2}
                                                y={y1 - sPx / 2}
                                                width={sPx}
                                                height={sPx}
                                                fill={`${preset.color}38`}
                                                stroke={preset.color}
                                                strokeWidth={2.5}
                                                strokeDasharray="6 3"
                                            />
                                        )}
                                        {preset.shape === "cone" && (
                                            <polygon
                                                points={`${x1},${y1} ${cx1},${cy1} ${cx2},${cy2}`}
                                                fill={`${preset.color}40`}
                                                stroke={preset.color}
                                                strokeWidth={2.5}
                                            />
                                        )}
                                        {preset.shape === "line" && (
                                            <line
                                                x1={x1}
                                                y1={y1}
                                                x2={lx2}
                                                y2={ly2}
                                                stroke={preset.color}
                                                strokeWidth={(preset.widthFt || 5) * pxPerFoot}
                                                strokeOpacity={0.45}
                                                strokeLinecap="round"
                                            />
                                        )}

                                        {/* Highlight every token caught inside the live AoE preview */}
                                        {hitTokens.map((ht: any) => (
                                            <circle
                                                key={`aoe-hit-${ht.id}`}
                                                cx={ht.xFt * pxPerFoot}
                                                cy={ht.yFt * pxPerFoot}
                                                r={Math.max(14, ((ht.sizeFt || 5) * pxPerFoot) / 2 + 5)}
                                                fill="none"
                                                stroke={
                                                    ht.tokenType === "player" || ht.tokenType === "companion"
                                                        ? "#ef4444"
                                                        : "#fbbf24"
                                                }
                                                strokeWidth={3}
                                            />
                                        ))}

                                        <rect
                                            x={x1 - 90}
                                            y={y1 - 30}
                                            width={180}
                                            height={20}
                                            rx={6}
                                            fill="#020617ee"
                                            stroke={hitAllies.length > 0 ? "#ef4444" : preset.color}
                                        />
                                        <text
                                            x={x1}
                                            y={y1 - 16}
                                            textAnchor="middle"
                                            fill={hitAllies.length > 0 ? "#fca5a5" : "#fef08a"}
                                            fontSize="10"
                                            fontWeight="bold"
                                        >
                                            {hitAllies.length > 0
                                                ? `⚠️ Hits ${hitAllies.length} Ally! (${hitTokens.length} total)`
                                                : `${preset.label} • ${hitTokens.length} target${hitTokens.length === 1 ? "" : "s"}`}
                                        </text>
                                    </g>
                                );
                            }

                            // 5. Wall, Door & Ruler Preview
                            const dist = calculateTacticalDistanceFt(
                                dt.startXFt,
                                dt.startYFt,
                                dt.currentXFt,
                                dt.currentYFt,
                                diagonalRule,
                                shapes
                            );
                            const strokeCol =
                                dt.tool === "door"
                                    ? "#f59e0b"
                                    : dt.tool === "wall"
                                    ? drawColor
                                    : "#38bdf8";
                            return (
                                <g className="pointer-events-none">
                                    <line
                                        x1={x1}
                                        y1={y1}
                                        x2={x2}
                                        y2={y2}
                                        stroke={strokeCol}
                                        strokeWidth={dt.tool === "door" ? 6 : dt.tool === "wall" ? 5 : 3}
                                        strokeDasharray={dt.tool === "ruler" ? "5 3" : undefined}
                                        strokeLinecap="round"
                                    />
                                    <rect
                                        x={(x1 + x2) / 2 - 54}
                                        y={(y1 + y2) / 2 - 22}
                                        width={108}
                                        height={18}
                                        rx={5}
                                        fill="#020617ee"
                                        stroke={strokeCol}
                                    />
                                    <text
                                        x={(x1 + x2) / 2}
                                        y={(y1 + y2) / 2 - 10}
                                        textAnchor="middle"
                                        fill={strokeCol}
                                        fontSize="11"
                                        fontWeight="bold"
                                        fontFamily="monospace"
                                    >
                                        {dt.tool === "ruler" && dist.terrainPenaltyFt > 0
                                            ? `${dist.totalFt}ft (2×Diff)`
                                            : `${dist.baseFt} ft.`}
                                    </text>
                                </g>
                            );
                        })()}

                        {/* LAYER 8: Live Map Ping Sonar Ring */}
                        {scene.lastPing && (
                            <g
                                transform={`translate(${scene.lastPing.xFt * pxPerFoot}, ${
                                    scene.lastPing.yFt * pxPerFoot
                                })`}
                                className="pointer-events-none"
                            >
                                <circle
                                    r={18}
                                    fill="none"
                                    stroke={scene.lastPing.color || "#38bdf8"}
                                    strokeWidth={3}
                                    className="animate-ping"
                                />
                                <circle
                                    r={5}
                                    fill={scene.lastPing.color || "#38bdf8"}
                                />
                                <text
                                    y={-12}
                                    textAnchor="middle"
                                    fill={scene.lastPing.color || "#38bdf8"}
                                    fontSize="10"
                                    fontWeight="bold"
                                >
                                    📍 {scene.lastPing.senderName}
                                </text>
                            </g>
                        )}
        </>
    );
}
