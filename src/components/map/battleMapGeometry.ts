export const DRAW_COLOR_SWATCHES = [
    { hex: "#cbd5e1", label: "Stone" },
    { hex: "#a16207", label: "Wood" },
    { hex: "#22c55e", label: "Foliage" },
    { hex: "#38bdf8", label: "Water" },
    { hex: "#f97316", label: "Fire" },
    { hex: "#ef4444", label: "Danger" },
    { hex: "#a855f7", label: "Arcane" },
    { hex: "#fbbf24", label: "Gold" }
] as const;

export interface MapStampPreset {
    id: string;
    label: string;
    emoji: string;
    defaultColor: string;
}

export const MAP_STAMP_PRESETS: MapStampPreset[] = [
    { id: "table", label: "Tavern Table", emoji: "🪑", defaultColor: "#d97706" },
    { id: "pillar", label: "Stone Pillar", emoji: "🏛️", defaultColor: "#94a3b8" },
    { id: "tree", label: "Tree", emoji: "🌲", defaultColor: "#22c55e" },
    { id: "boulder", label: "Boulder / Cover", emoji: "🪨", defaultColor: "#94a3b8" },
    { id: "campfire", label: "Campfire / Torch", emoji: "🔥", defaultColor: "#f97316" },
    { id: "chest", label: "Treasure Chest", emoji: "🧰", defaultColor: "#fbbf24" },
    { id: "stairs", label: "Stairs", emoji: "🪜", defaultColor: "#cbd5e1" },
    { id: "altar", label: "Altar / Shrine", emoji: "⛩️", defaultColor: "#a855f7" }
];

export interface TokenConditionInfo {
    name: string;
    icon: string;
    tip: string;
}

export const TOKEN_CONDITIONS: TokenConditionInfo[] = [
    { name: "Prone", icon: "⬇️", tip: "Melee attacks within 5ft have Advantage; Ranged attacks have Disadvantage; Costs half movement to stand." },
    { name: "Concentrating", icon: "✨", tip: "When taking damage, roll a CON save (DC 10 or half damage taken) to maintain the spell." },
    { name: "Poisoned", icon: "☠️", tip: "Disadvantage on Attack rolls and Ability checks." },
    { name: "Grappled", icon: "✊", tip: "Speed becomes 0 until the grapple ends." },
    { name: "Restrained", icon: "🕸️", tip: "Speed 0, attacks against have Advantage, your attacks & DEX saves have Disadvantage." },
    { name: "Stunned", icon: "💫", tip: "Incapacitated, auto-fails STR/DEX saves, attacks against have Advantage." },
    { name: "Invisible", icon: "👻", tip: "Attacks against have Disadvantage; your attacks have Advantage." },
    { name: "Frightened", icon: "😱", tip: "Disadvantage on checks/attacks while source of fear is in sight; cannot move closer." },
    { name: "Blinded", icon: "🙈", tip: "Auto-fails sight checks; your attacks have Disadvantage; attacks against have Advantage." }
];

export const SCENE_PRESETS = [
    { id: "tavern", label: "🍺 Tavern Brawl", desc: "Common room, bar counter, tables, hearth & brawlers" },
    { id: "ambush", label: "🌲 Goblin Road Ambush", desc: "Dirt road, dense thicket, creek, hidden camp & goblins" },
    { id: "crypt", label: "⚰️ Ancient Crypt Chamber", desc: "Antechamber, pressure plate, pillars, fogged sanctum" }
] as const;

export function parseStampLabel(rawLabel?: string | null): { stampId: string; displayLabel: string; emoji: string } {
    if (!rawLabel) return { stampId: "table", displayLabel: "Prop", emoji: "📍" };
    const colonIdx = rawLabel.indexOf(":");
    const stampId = colonIdx > 0 ? rawLabel.slice(0, colonIdx) : rawLabel;
    const displayLabel = colonIdx > 0 ? rawLabel.slice(colonIdx + 1) : rawLabel;
    const preset = MAP_STAMP_PRESETS.find((p) => p.id === stampId);
    return {
        stampId: preset?.id || "table",
        displayLabel: displayLabel || preset?.label || "Prop",
        emoji: preset?.emoji || "📍"
    };
}

/**
 * Checks whether a token center (txFt, tyFt) lies inside an AoE template.
 */
export function isTokenInsideAoe(
    txFt: number,
    tyFt: number,
    aoe: {
        shape: string;
        originXFt: number;
        originYFt: number;
        targetXFt: number;
        targetYFt: number;
        sizeFt: number;
        widthFt?: number;
    }
): boolean {
    const dx = txFt - aoe.originXFt;
    const dy = tyFt - aoe.originYFt;
    const dist = Math.hypot(dx, dy);

    if (aoe.shape === "sphere") {
        return dist <= aoe.sizeFt + 2.5;
    }

    if (aoe.shape === "cube") {
        const half = aoe.sizeFt / 2 + 1.5;
        return Math.abs(dx) <= half && Math.abs(dy) <= half;
    }

    const aimAngle = Math.atan2(aoe.targetYFt - aoe.originYFt, aoe.targetXFt - aoe.originXFt);

    if (aoe.shape === "cone") {
        if (dist > aoe.sizeFt + 2.0 || dist < 0.5) return false;
        const ptAngle = Math.atan2(dy, dx);
        let diff = Math.abs(ptAngle - aimAngle);
        if (diff > Math.PI) diff = Math.PI * 2 - diff;
        // D&D 5e cone half-angle is ~26.57 deg (0.4636 rad)
        return diff <= 0.49;
    }

    if (aoe.shape === "line") {
        const ux = Math.cos(aimAngle);
        const uy = Math.sin(aimAngle);
        const proj = dx * ux + dy * uy;
        if (proj < -1 || proj > aoe.sizeFt + 2) return false;
        const perp = Math.abs(-dx * uy + dy * ux);
        return perp <= (aoe.widthFt || 5) / 2 + 2.0;
    }

    return false;
}
