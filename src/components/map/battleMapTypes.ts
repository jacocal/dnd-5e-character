export type MapTool =
    | "select"
    | "pan"
    | "ruler"
    | "ping"
    | "aoe"
    | "freehand"
    | "wall"
    | "door"
    | "rect"
    | "circle"
    | "terrain_difficult"
    | "terrain_water"
    | "terrain_hazard"
    | "stamp"
    | "text"
    | "fog"
    | "eraser";

export type SelectedElement = { kind: "shape" | "fog" | "aoe"; id: string } | null;

export type ElementDragMode =
    | "move"
    | "nw"
    | "ne"
    | "sw"
    | "se"
    | "p1"
    | "p2"
    | "radius"
    | "aoe_origin"
    | "aoe_target";

export interface DraggingElementState {
    kind: "shape" | "fog" | "aoe";
    id: string;
    mode: ElementDragMode;
    startPointerXFt: number;
    startPointerYFt: number;
    currentPointerXFt: number;
    currentPointerYFt: number;
    original: any;
}

export interface UndoEntry {
    undoCmd: any;
    redoCmd: any;
}

export const MONSTER_PRESETS = [
    { name: "Goblin Ambush", label: "GB", sizeCategory: "Small", sizeFt: 5, ac: 15, speedFt: 30, color: "#ea580c" },
    { name: "Shadow Cultist", label: "SC", sizeCategory: "Medium", sizeFt: 5, ac: 13, speedFt: 30, color: "#ef4444" },
    { name: "Skeleton Warrior", label: "SK", sizeCategory: "Medium", sizeFt: 5, ac: 13, speedFt: 30, color: "#94a3b8" },
    { name: "Sanctum Ogre", label: "OG", sizeCategory: "Large", sizeFt: 10, ac: 11, speedFt: 40, color: "#dc2626" },
    { name: "Shadow Wyvern", label: "WY", sizeCategory: "Huge", sizeFt: 15, ac: 15, speedFt: 80, color: "#991b1b" },
    { name: "Adult Red Dragon", label: "RD", sizeCategory: "Huge", sizeFt: 15, ac: 19, speedFt: 80, color: "#b91c1c" },
    { name: "Ancient Titan", label: "AT", sizeCategory: "Gargantuan", sizeFt: 20, ac: 20, speedFt: 50, color: "#7f1d1d" },
    { name: "Allied Guard (NPC)", label: "GD", sizeCategory: "Medium", sizeFt: 5, ac: 16, speedFt: 30, color: "#0ea5e9" }
];

export const AOE_PRESETS = [
    { id: "sphere-20", label: "20ft Sphere (Fireball)", shape: "sphere", sizeFt: 20, widthFt: 20, color: "#f97316" },
    { id: "cone-15", label: "15ft Cone (Burning Hands)", shape: "cone", sizeFt: 15, widthFt: 15, color: "#ef4444" },
    { id: "cone-30", label: "30ft Cone (Fear / Breath)", shape: "cone", sizeFt: 30, widthFt: 30, color: "#a855f7" },
    { id: "cone-60", label: "60ft Cone (Cone of Cold)", shape: "cone", sizeFt: 60, widthFt: 60, color: "#38bdf8" },
    { id: "cube-15", label: "15ft Cube (Thunderwave)", shape: "cube", sizeFt: 15, widthFt: 15, color: "#6366f1" },
    { id: "line-60", label: "60×5ft Line (Gust / Sunbeam)", shape: "line", sizeFt: 60, widthFt: 5, color: "#eab308" },
    { id: "line-100", label: "100×5ft Line (Lightning Bolt)", shape: "line", sizeFt: 100, widthFt: 5, color: "#06b6d4" }
];

/**
 * Calculates D&D 5e distance in feet between two points (x1, y1) and (x2, y2) in feet,
 * supporting both Standard 5e (5ft diagonals) and Tactical Variant (5-10-5ft alternating diagonals),
 * plus optional 2x Difficult Terrain penalty when crossing terrain_difficult / terrain_water zones.
 */
export function calculateTacticalDistanceFt(
    x1Ft: number,
    y1Ft: number,
    x2Ft: number,
    y2Ft: number,
    diagonalRule: string = "standard",
    shapes: any[] = []
): { baseFt: number; terrainPenaltyFt: number; totalFt: number } {
    const dxFt = Math.abs(x2Ft - x1Ft);
    const dyFt = Math.abs(y2Ft - y1Ft);
    const dxCells = dxFt / 5.0;
    const dyCells = dyFt / 5.0;
    const diagCells = Math.min(dxCells, dyCells);
    const straightCells = Math.max(dxCells, dyCells) - diagCells;

    const baseCells =
        diagonalRule === "5-10-5"
            ? straightCells + Math.floor(diagCells * 1.5)
            : straightCells + diagCells;
    const baseFt = Math.round((baseCells * 5.0) / 5.0) * 5;

    // Sample 10 points along the segment to check how much passes through difficult terrain
    const difficultZones = (shapes || []).filter(
        (s) => s.type === "terrain_difficult" || s.type === "terrain_water"
    );
    if (difficultZones.length === 0 || baseFt === 0) {
        return { baseFt, terrainPenaltyFt: 0, totalFt: baseFt };
    }

    let difficultSamples = 0;
    const steps = 10;
    for (let i = 1; i <= steps; i++) {
        const t = i / steps;
        const sx = x1Ft + (x2Ft - x1Ft) * t;
        const sy = y1Ft + (y2Ft - y1Ft) * t;
        const inDiff = difficultZones.some((z) => {
            const minX = Math.min(z.xFt, z.xFt + (z.widthFt || 0));
            const maxX = Math.max(z.xFt, z.xFt + (z.widthFt || 0));
            const minY = Math.min(z.yFt, z.yFt + (z.heightFt || 0));
            const maxY = Math.max(z.yFt, z.yFt + (z.heightFt || 0));
            return sx >= minX && sx <= maxX && sy >= minY && sy <= maxY;
        });
        if (inDiff) difficultSamples++;
    }

    const penaltyFt = Math.round(((baseFt * (difficultSamples / steps)) / 5.0)) * 5;
    return {
        baseFt,
        terrainPenaltyFt: penaltyFt,
        totalFt: baseFt + penaltyFt
    };
}

export function parseRangeFtFromString(rangeStr?: string | null): number | null {
    if (!rangeStr) return null;
    const lower = rangeStr.toLowerCase();
    if (lower.includes("touch") || lower.includes("reach")) return 5;
    const m = lower.match(/(\d+)\s*(?:ft|feet)/);
    return m ? parseInt(m[1], 10) : null;
}

export interface BattleMapCanvasProps {
    role?: "player" | "dm";
    allowRoleSwitch?: boolean;
    characterId?: number;
    characterName?: string;
    characterActions?: any[];
    className?: string;
}
