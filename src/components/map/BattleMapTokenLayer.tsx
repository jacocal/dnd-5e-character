"use client";

import React from "react";
import { cn } from "@/lib/utils";
import { TOKEN_CONDITIONS } from "./battleMapGeometry";
import type { MapTool, SelectedElement } from "./battleMapTypes";

export interface BattleMapTokenLayerProps {
    sortedTokens: any[];
    scene: any;
    role: "player" | "dm";
    activeTool: MapTool;
    pxPerFoot: number;
    selectedTokenId: string | null;
    draggingToken: {
        tokenId: string;
        startXFt: number;
        startYFt: number;
        currentXFt: number;
        currentYFt: number;
    } | null;
    canMoveToken: (token: any) => boolean;
    setSelectedElement: React.Dispatch<React.SetStateAction<SelectedElement>>;
    setSelectedTokenId: React.Dispatch<React.SetStateAction<string | null>>;
    setDraggingToken: React.Dispatch<React.SetStateAction<any>>;
    sendMapCommand: (cmd: any) => Promise<void>;
}

export function BattleMapTokenLayer({
    sortedTokens,
    scene,
    role,
    activeTool,
    pxPerFoot,
    selectedTokenId,
    draggingToken,
    canMoveToken,
    setSelectedElement,
    setSelectedTokenId,
    setDraggingToken,
    sendMapCommand
}: BattleMapTokenLayerProps) {
    return (
        <>
                        {/* LAYER 4: Character, Companion, NPC & Monster Tokens */}
                        {sortedTokens.map((token: any) => {
                            if (token.isHidden && role !== "dm") return null;

                            const isDraggingThis = draggingToken?.tokenId === token.id;
                            const drawXFt = isDraggingThis && draggingToken ? draggingToken.currentXFt : token.xFt;
                            const drawYFt = isDraggingThis && draggingToken ? draggingToken.currentYFt : token.yFt;
                            const cx = drawXFt * pxPerFoot;
                            const cy = drawYFt * pxPerFoot;
                            const radiusPx = Math.max(5.5, ((token.sizeFt || 5) * pxPerFoot) / 2 - 1.5);
                            const isSelected = selectedTokenId === token.id;
                            const isActiveTurn = scene.activeTurnTokenId === token.id;
                            const isDead = token.state === "dead";
                            const isBloodied = token.state === "bloodied";
                            const movable = canMoveToken(token);

                            return (
                                <g
                                    key={token.id}
                                    transform={`translate(${cx}, ${cy})`}
                                    onPointerDown={(e) => {
                                        e.stopPropagation();
                                        setSelectedElement(null);
                                        setSelectedTokenId(token.id);
                                        if (role === "dm" && activeTool === "eraser") {
                                            sendMapCommand({
                                                type: "DELETE_TOKEN",
                                                tokenId: token.id
                                            });
                                            return;
                                        }
                                        if (activeTool === "select" && movable) {
                                            setDraggingToken({
                                                tokenId: token.id,
                                                startXFt: token.xFt,
                                                startYFt: token.yFt,
                                                currentXFt: token.xFt,
                                                currentYFt: token.yFt
                                            });
                                        }
                                    }}
                                    className={cn(
                                        movable ? "cursor-grab active:cursor-grabbing" : "cursor-pointer",
                                        token.isHidden && "opacity-55"
                                    )}
                                >
                                    {/* Active Turn Pulsing Aura */}
                                    {isActiveTurn && !isDead && (
                                        <circle
                                            r={radiusPx + 6}
                                            fill="none"
                                            stroke="#fbbf24"
                                            strokeWidth={2.5}
                                            strokeDasharray="5 3"
                                        />
                                    )}

                                    {/* Selected Token Highlight Ring */}
                                    {isSelected && (
                                        <circle
                                            r={radiusPx + 3.5}
                                            fill="none"
                                            stroke="#38bdf8"
                                            strokeWidth={2.5}
                                        />
                                    )}

                                    {/* Main Token Medallion (Custom Circular Portrait Icon or Colored Fill) */}
                                    <circle
                                        r={radiusPx}
                                        fill={isDead ? "#1e293b" : token.color}
                                        stroke={
                                            isDead
                                                ? "#64748b"
                                                : isBloodied
                                                ? "#f59e0b"
                                                : "#ffffff"
                                        }
                                        strokeWidth={isBloodied ? 3 : 2}
                                        strokeDasharray={token.isHidden ? "4 3" : undefined}
                                    />
                                    {token.imageUrl && (
                                        <>
                                            <defs>
                                                <clipPath id={`token-clip-${token.id.replace(/[^a-zA-Z0-9_-]/g, "_")}`}>
                                                    <circle r={Math.max(2, radiusPx - 2)} />
                                                </clipPath>
                                            </defs>
                                            <image
                                                href={token.imageUrl}
                                                x={-Math.max(2, radiusPx - 2)}
                                                y={-Math.max(2, radiusPx - 2)}
                                                width={Math.max(4, (radiusPx - 2) * 2)}
                                                height={Math.max(4, (radiusPx - 2) * 2)}
                                                preserveAspectRatio="xMidYMid slice"
                                                clipPath={`url(#token-clip-${token.id.replace(/[^a-zA-Z0-9_-]/g, "_")})`}
                                                opacity={isDead ? 0.35 : 1}
                                            />
                                            {/* Crisp Token Border Ring over Portrait */}
                                            <circle
                                                r={radiusPx}
                                                fill="none"
                                                stroke={
                                                    isDead
                                                        ? "#64748b"
                                                        : isBloodied
                                                        ? "#f59e0b"
                                                        : token.color || "#ffffff"
                                                }
                                                strokeWidth={isBloodied ? 3.5 : 2.5}
                                                strokeDasharray={token.isHidden ? "4 3" : undefined}
                                            />
                                        </>
                                    )}

                                    {/* Dead Skull Overlay or Token Initials Label */}
                                    {isDead ? (
                                        <>
                                            <line
                                                x1={-radiusPx * 0.55}
                                                y1={-radiusPx * 0.55}
                                                x2={radiusPx * 0.55}
                                                y2={radiusPx * 0.55}
                                                stroke="#ef4444"
                                                strokeWidth={3}
                                            />
                                            <line
                                                x1={radiusPx * 0.55}
                                                y1={-radiusPx * 0.55}
                                                x2={-radiusPx * 0.55}
                                                y2={radiusPx * 0.55}
                                                stroke="#ef4444"
                                                strokeWidth={3}
                                            />
                                            <text
                                                y={4}
                                                textAnchor="middle"
                                                fill="#fca5a5"
                                                fontSize={Math.max(10, radiusPx * 0.75)}
                                                fontWeight="black"
                                            >
                                                ☠
                                            </text>
                                        </>
                                    ) : !token.imageUrl ? (
                                        <text
                                            y={4}
                                            textAnchor="middle"
                                            fill="#ffffff"
                                            fontSize={Math.max(10, radiusPx * 0.65)}
                                            fontWeight="bold"
                                            fontFamily="monospace"
                                        >
                                            {token.label}
                                        </text>
                                    ) : null}

                                    {/* Companion / Wild Shape Emerald Identity Ring */}
                                    {!isDead && (token.tokenType === "companion" || (token.tokenType === "player" && token.name?.includes("("))) && (
                                        <circle
                                            r={radiusPx + 2.2}
                                            fill="none"
                                            stroke="#10b981"
                                            strokeWidth={1.8}
                                            strokeDasharray={token.tokenType === "companion" ? "3 2" : undefined}
                                        />
                                    )}

                                    {/* Bloodied Badge */}
                                    {isBloodied && !isDead && (
                                        <circle
                                            cx={radiusPx * 0.7}
                                            cy={-radiusPx * 0.7}
                                            r={5}
                                            fill="#f59e0b"
                                            stroke="#0f172a"
                                            strokeWidth={1.5}
                                        />
                                    )}

                                    {/* Token Name Plate */}
                                    <text
                                        y={radiusPx + 12}
                                        textAnchor="middle"
                                        fill={isDead ? "#64748b" : "#f8fafc"}
                                        fontSize="10"
                                        fontWeight="bold"
                                        style={{ textShadow: "0 1px 3px rgba(0,0,0,0.95)" }}
                                    >
                                        {token.name}
                                        {isDead ? " (Dead)" : isBloodied ? " (Bloodied)" : ""}
                                    </text>

                                    {/* Token Condition Icons Badge */}
                                    {!isDead && token.conditions && token.conditions.length > 0 && (
                                        <g transform={`translate(0, ${-radiusPx - 10})`} className="pointer-events-none">
                                            <rect
                                                x={-Math.max(18, token.conditions.length * 10)}
                                                y={-8}
                                                width={Math.max(36, token.conditions.length * 20)}
                                                height={15}
                                                rx={7}
                                                fill="#020617e6"
                                                stroke="#f59e0b"
                                                strokeWidth={1}
                                            />
                                            <text
                                                y={3}
                                                textAnchor="middle"
                                                fill="#fde68a"
                                                fontSize="9"
                                                fontWeight="bold"
                                            >
                                                {token.conditions
                                                    .map((c: string) => {
                                                        const match = TOKEN_CONDITIONS.find(
                                                            (tc) => tc.name.toLowerCase() === c.toLowerCase()
                                                        );
                                                        return match ? match.icon : "•";
                                                    })
                                                    .join(" ")}
                                            </text>
                                        </g>
                                    )}
                                </g>
                            );
                        })}
        </>
    );
}
