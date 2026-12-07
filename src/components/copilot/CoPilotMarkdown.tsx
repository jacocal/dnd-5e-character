"use client";

import React from "react";
import { cn } from "@/lib/utils";

export interface CoPilotEntityHints {
    spells?: string[];
    items?: string[];
}

const COMMON_SPELLS = [
    "Fireball",
    "Magic Missile",
    "Misty Step",
    "Shield",
    "Cure Wounds",
    "Healing Word",
    "Witch Bolt",
    "Toll the Dead",
    "Toll The Dead",
    "Eldritch Blast",
    "Fire Bolt",
    "Mage Hand",
    "Sacred Flame",
    "Guiding Bolt",
    "Bless",
    "Hex",
    "Hunter's Mark",
    "Counterspell",
    "Detect Magic",
    "Invisibility",
    "Thunderwave",
    "Burning Hands",
    "Chromatic Orb",
    "Spirit Guardians",
    "Hold Person",
    "Web",
    "Haste",
    "Fly",
    "Revivify",
    "Identify"
];

const DAMAGE_TYPES: Record<string, string> = {
    fire: "text-orange-800 dark:text-orange-300 bg-orange-500/12 border-orange-500/30",
    lightning: "text-sky-800 dark:text-sky-300 bg-sky-500/12 border-sky-500/30",
    cold: "text-cyan-800 dark:text-cyan-300 bg-cyan-500/12 border-cyan-500/30",
    necrotic: "text-emerald-900 dark:text-emerald-300 bg-emerald-600/12 border-emerald-600/30",
    radiant: "text-amber-800 dark:text-amber-300 bg-amber-500/15 border-amber-500/35",
    acid: "text-lime-800 dark:text-lime-300 bg-lime-500/12 border-lime-500/30",
    poison: "text-emerald-800 dark:text-emerald-300 bg-emerald-500/12 border-emerald-500/30",
    psychic: "text-fuchsia-800 dark:text-fuchsia-300 bg-fuchsia-500/12 border-fuchsia-500/30",
    force: "text-primary bg-primary/10 border-primary/25",
    thunder: "text-blue-800 dark:text-blue-300 bg-blue-500/12 border-blue-500/30"
};

function escapeRegExp(s: string): string {
    return s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

function buildLookupSets(entities?: CoPilotEntityHints) {
    const spellSet = new Set<string>(COMMON_SPELLS.map((s) => s.toLowerCase()));
    (entities?.spells || []).forEach((s) => {
        if (s && s.trim().length >= 3) spellSet.add(s.trim().toLowerCase());
    });

    const itemSet = new Set<string>();
    (entities?.items || []).forEach((it) => {
        if (it && it.trim().length >= 3) itemSet.add(it.trim().toLowerCase());
    });

    const allSpellsSorted = Array.from(spellSet).sort((a, b) => b.length - a.length);
    const allItemsSorted = Array.from(itemSet).sort((a, b) => b.length - a.length);
    return { spellSet, itemSet, allSpellsSorted, allItemsSorted };
}

/**
 * Highlights D&D entities (spells, items, dice formulas, AC/DC/HP stats, abilities/saves, damage types)
 * inside plain text segments with visually distinct pills.
 */
function renderGameTokens(
    text: string,
    lookup: ReturnType<typeof buildLookupSets>,
    keyPrefix: string
): React.ReactNode[] {
    if (!text) return [];

    // Dynamic regex matching exact known spells/items first, then dice/stats/abilities/saves/damage types
    const parts: string[] = [];
    if (lookup.allSpellsSorted.length > 0) {
        parts.push(`(?<spell>\\b(?:${lookup.allSpellsSorted.slice(0, 80).map(escapeRegExp).join("|")})\\b)`);
    }
    if (lookup.allItemsSorted.length > 0) {
        parts.push(`(?<item>\\b(?:${lookup.allItemsSorted.slice(0, 60).map(escapeRegExp).join("|")})\\b)`);
    }
    parts.push(`(?<hp>\\b\\d+\\/\\d+\\s*HP\\b|\\b\\d+\\s*HP\\b)`);
    parts.push(`(?<ac>\\bAC\\s*\\d+\\b)`);
    parts.push(`(?<dc>\\bDC\\s*\\d+\\b)`);
    parts.push(`(?<dice>\\b\\d*d(?:4|6|8|10|12|20|100)(?:\\s*[+-]\\s*\\d+)?\\b)`);
    parts.push(`(?<bonus>[+-]\\d+\\s*(?:to hit|Spell Attack|Attack|Damage|Initiative|Proficiency)?)`);
    parts.push(`(?<save>\\b(?:STR|DEX|CON|INT|WIS|CHA)\\s+Save\\b|\\b(?:STR|DEX|CON|INT|WIS|CHA)\\b)`);
    parts.push(`(?<adv>\\bAdvantage\\b|\\bDisadvantage\\b|\\bConcentration\\b|\\bCritical Hit\\b)`);
    parts.push(`(?<dmg>\\b(?:Fire|Lightning|Cold|Necrotic|Radiant|Acid|Poison|Psychic|Force|Thunder)\\b)`);

    const regex = new RegExp(parts.join("|"), "gi");
    const out: React.ReactNode[] = [];
    let lastIndex = 0;
    let match: RegExpExecArray | null;
    let idx = 0;

    while ((match = regex.exec(text)) !== null) {
        if (match.index > lastIndex) {
            out.push(text.slice(lastIndex, match.index));
        }
        const token = match[0];
        const groups = match.groups || {};
        const k = `${keyPrefix}-t-${idx++}`;

        if (groups.spell) {
            out.push(
                <span
                    key={k}
                    className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded-md bg-primary/10 border border-primary/25 text-primary font-semibold text-[11px] align-baseline"
                >
                    <span className="text-[10px]">✨</span>
                    {token}
                </span>
            );
        } else if (groups.item) {
            out.push(
                <span
                    key={k}
                    className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded-md bg-amber-500/12 border border-amber-500/30 text-amber-800 dark:text-amber-300 font-semibold text-[11px] align-baseline"
                >
                    <span className="text-[10px]">⚔️</span>
                    {token}
                </span>
            );
        } else if (groups.hp) {
            out.push(
                <span
                    key={k}
                    className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded bg-rose-500/12 border border-rose-500/30 text-rose-800 dark:text-rose-300 font-mono font-bold text-[11px]"
                >
                    ❤️ {token}
                </span>
            );
        } else if (groups.ac) {
            out.push(
                <span
                    key={k}
                    className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded bg-sky-500/12 border border-sky-500/30 text-sky-800 dark:text-sky-300 font-mono font-bold text-[11px]"
                >
                    🛡️ {token}
                </span>
            );
        } else if (groups.dc) {
            out.push(
                <span
                    key={k}
                    className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded bg-primary/10 border border-primary/25 text-primary font-mono font-bold text-[11px]"
                >
                    🎯 {token}
                </span>
            );
        } else if (groups.dice) {
            out.push(
                <span
                    key={k}
                    className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded bg-amber-500/15 border border-amber-500/35 text-amber-800 dark:text-amber-300 font-mono font-bold text-[11px]"
                >
                    🎲 {token}
                </span>
            );
        } else if (groups.bonus) {
            out.push(
                <span
                    key={k}
                    className="px-1 py-0.2 mx-0.5 rounded bg-emerald-500/12 border border-emerald-500/30 text-emerald-800 dark:text-emerald-300 font-mono font-bold text-[11px]"
                >
                    {token}
                </span>
            );
        } else if (groups.save) {
            out.push(
                <span
                    key={k}
                    className="px-1 py-0.2 mx-0.5 rounded bg-muted border border-border text-foreground font-mono font-bold text-[10px] uppercase"
                >
                    {token}
                </span>
            );
        } else if (groups.adv) {
            const lowerTok = token.toLowerCase();
            const isDis = lowerTok.includes("disadvantage");
            const isConc = lowerTok.includes("concentration");
            out.push(
                <span
                    key={k}
                    className={cn(
                        "inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded font-semibold text-[11px] border",
                        isConc
                            ? "bg-primary/10 border-primary/30 text-primary"
                            : isDis
                            ? "bg-destructive/12 border-destructive/30 text-destructive"
                            : "bg-emerald-500/12 border-emerald-500/30 text-emerald-800 dark:text-emerald-300"
                    )}
                >
                    {isConc ? `⚡ ${token}` : token}
                </span>
            );
        } else if (groups.dmg) {
            const cls = DAMAGE_TYPES[token.toLowerCase()] || "text-foreground bg-muted border-border";
            out.push(
                <span
                    key={k}
                    className={cn("px-1.5 py-0.2 mx-0.5 rounded font-semibold text-[10px] border", cls)}
                >
                    {token}
                </span>
            );
        } else {
            out.push(token);
        }

        lastIndex = regex.lastIndex;
    }

    if (lastIndex < text.length) {
        out.push(text.slice(lastIndex));
    }
    return out;
}

/**
 * Parses inline markdown (**bold**, *italic*, `code`) and applies D&D entity pills inside.
 */
function renderInlineMarkdown(
    line: string,
    lookup: ReturnType<typeof buildLookupSets>,
    keyPrefix: string
): React.ReactNode[] {
    const inlineRegex = /(`[^`]+`|\*\*[^*]+\*\*|\*[^*]+\*|_[^_]+_)/g;
    const nodes: React.ReactNode[] = [];
    let lastIndex = 0;
    let m: RegExpExecArray | null;
    let idx = 0;

    while ((m = inlineRegex.exec(line)) !== null) {
        if (m.index > lastIndex) {
            nodes.push(...renderGameTokens(line.slice(lastIndex, m.index), lookup, `${keyPrefix}-p-${idx++}`));
        }
        const raw = m[0];
        const k = `${keyPrefix}-m-${idx++}`;

        if (raw.startsWith("`") && raw.endsWith("`")) {
            const inner = raw.slice(1, -1);
            const lower = inner.toLowerCase();
            if (lookup.spellSet.has(lower)) {
                nodes.push(
                    <span
                        key={k}
                        className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded-md bg-primary/10 border border-primary/25 text-primary font-semibold text-[11px]"
                    >
                        ✨ {inner}
                    </span>
                );
            } else if (lookup.itemSet.has(lower)) {
                nodes.push(
                    <span
                        key={k}
                        className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded-md bg-amber-500/12 border border-amber-500/30 text-amber-800 dark:text-amber-300 font-semibold text-[11px]"
                    >
                        ⚔️ {inner}
                    </span>
                );
            } else {
                nodes.push(
                    <code
                        key={k}
                        className="px-1.5 py-0.5 rounded bg-muted border border-border text-foreground font-mono text-[11px]"
                    >
                        {inner}
                    </code>
                );
            }
        } else if (raw.startsWith("**") && raw.endsWith("**")) {
            const inner = raw.slice(2, -2);
            nodes.push(
                <strong key={k} className="font-bold text-foreground">
                    {renderGameTokens(inner, lookup, `${k}-b`)}
                </strong>
            );
        } else {
            const inner = raw.slice(1, -1);
            const lower = inner.toLowerCase();
            if (lookup.spellSet.has(lower)) {
                nodes.push(
                    <span
                        key={k}
                        className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded-md bg-primary/10 border border-primary/25 text-primary font-semibold text-[11px]"
                    >
                        ✨ {inner}
                    </span>
                );
            } else if (lookup.itemSet.has(lower)) {
                nodes.push(
                    <span
                        key={k}
                        className="inline-flex items-center gap-0.5 px-1.5 py-0.2 mx-0.5 rounded-md bg-amber-500/12 border border-amber-500/30 text-amber-800 dark:text-amber-300 font-semibold text-[11px]"
                    >
                        ⚔️ {inner}
                    </span>
                );
            } else {
                nodes.push(
                    <em key={k} className="italic text-muted-foreground">
                        {renderGameTokens(inner, lookup, `${k}-i`)}
                    </em>
                );
            }
        }
        lastIndex = inlineRegex.lastIndex;
    }

    if (lastIndex < line.length) {
        nodes.push(...renderGameTokens(line.slice(lastIndex), lookup, `${keyPrefix}-e-${idx++}`));
    }
    return nodes;
}

export function CoPilotMarkdown({
    content,
    entities,
    className
}: {
    content: string;
    entities?: CoPilotEntityHints;
    className?: string;
}) {
    const lookup = React.useMemo(() => buildLookupSets(entities), [entities]);
    const lines = content.replace(/\r\n/g, "\n").split("\n");

    const blocks: React.ReactNode[] = [];
    let i = 0;

    while (i < lines.length) {
        const rawLine = lines[i];
        const trimmed = rawLine.trim();

        if (!trimmed) {
            i++;
            continue;
        }

        // Special connection banner: *(Connected to Local Ollama ...)*
        if (/^\*\(Connected to .+\)\*$/.test(trimmed)) {
            const inner = trimmed.slice(2, -2);
            blocks.push(
                <div
                    key={`conn-${i}`}
                    className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-emerald-500/12 border border-emerald-500/30 text-emerald-800 dark:text-emerald-300 text-[10px] font-medium mb-1"
                >
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 shrink-0" />
                    <span>{inner}</span>
                </div>
            );
            i++;
            continue;
        }

        // Special fallback note: _Note: ..._ or _Generated with ..._
        if (/^_(?:Note:|Generated with ).+_$/.test(trimmed)) {
            const inner = trimmed.slice(1, -1);
            blocks.push(
                <div
                    key={`note-${i}`}
                    className="p-2.5 rounded-lg bg-amber-500/10 border border-amber-500/30 text-[11px] text-amber-900 dark:text-amber-200 leading-relaxed"
                >
                    {renderInlineMarkdown(inner, lookup, `note-${i}`)}
                </div>
            );
            i++;
            continue;
        }

        // Horizontal rule
        if (/^(-{3,}|\*{3,})$/.test(trimmed)) {
            blocks.push(<hr key={`hr-${i}`} className="border-border my-2" />);
            i++;
            continue;
        }

        // Headings (#, ##, ###)
        const headingMatch = trimmed.match(/^(#{1,4})\s+(.+)$/);
        if (headingMatch) {
            const level = headingMatch[1].length;
            const text = headingMatch[2];
            blocks.push(
                <div
                    key={`h-${i}`}
                    className={cn(
                        "font-display font-bold tracking-tight pt-1",
                        level === 1
                            ? "text-sm text-foreground border-b border-border pb-1"
                            : level === 2
                            ? "text-[13px] text-primary"
                            : "text-xs text-foreground"
                    )}
                >
                    {renderInlineMarkdown(text, lookup, `h-${i}`)}
                </div>
            );
            i++;
            continue;
        }

        // Markdown Table
        if (trimmed.startsWith("|") && i + 1 < lines.length && lines[i + 1].trim().startsWith("|") && lines[i + 1].includes("---")) {
            const headerCells = trimmed.split("|").map((c) => c.trim()).filter(Boolean);
            i += 2; // skip header & separator
            const bodyRows: string[][] = [];
            while (i < lines.length && lines[i].trim().startsWith("|")) {
                bodyRows.push(lines[i].trim().split("|").map((c) => c.trim()).filter(Boolean));
                i++;
            }
            blocks.push(
                <div key={`tbl-${i}`} className="overflow-x-auto rounded-lg border border-border bg-background/60">
                    <table className="w-full text-[11px] text-left border-collapse">
                        <thead>
                            <tr className="border-b border-border bg-muted/60 text-foreground">
                                {headerCells.map((hc, cIdx) => (
                                    <th key={cIdx} className="px-2.5 py-1.5 font-bold">
                                        {renderInlineMarkdown(hc, lookup, `th-${i}-${cIdx}`)}
                                    </th>
                                ))}
                            </tr>
                        </thead>
                        <tbody>
                            {bodyRows.map((row, rIdx) => (
                                <tr key={rIdx} className="border-b border-border/60 last:border-0">
                                    {row.map((cell, cIdx) => (
                                        <td key={cIdx} className="px-2.5 py-1.5 text-foreground">
                                            {renderInlineMarkdown(cell, lookup, `td-${i}-${rIdx}-${cIdx}`)}
                                        </td>
                                    ))}
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            );
            continue;
        }

        // Blockquote
        if (trimmed.startsWith(">")) {
            const quoteLines: string[] = [];
            while (i < lines.length && lines[i].trim().startsWith(">")) {
                quoteLines.push(lines[i].trim().replace(/^>\s?/, ""));
                i++;
            }
            blocks.push(
                <blockquote
                    key={`bq-${i}`}
                    className="pl-3 border-l-2 border-primary/50 text-muted-foreground italic space-y-1 text-xs"
                >
                    {quoteLines.map((ql, qi) => (
                        <p key={qi}>{renderInlineMarkdown(ql, lookup, `bq-${i}-${qi}`)}</p>
                    ))}
                </blockquote>
            );
            continue;
        }

        // Unordered list (*, -, •)
        if (/^[-*•]\s+/.test(trimmed)) {
            const items: string[] = [];
            while (i < lines.length && /^\s*[-*•]\s+/.test(lines[i])) {
                items.push(lines[i].trim().replace(/^[-*•]\s+/, ""));
                i++;
            }
            blocks.push(
                <ul key={`ul-${i}`} className="space-y-1.5 pl-1">
                    {items.map((item, li) => (
                        <li key={li} className="flex items-start gap-2 text-xs text-foreground leading-relaxed">
                            <span className="mt-1.5 w-1.5 h-1.5 rounded-full bg-primary/70 shrink-0" />
                            <span className="flex-1 min-w-0">{renderInlineMarkdown(item, lookup, `ul-${i}-${li}`)}</span>
                        </li>
                    ))}
                </ul>
            );
            continue;
        }

        // Ordered list (1., 2., ...)
        if (/^\d+\.\s+/.test(trimmed)) {
            const items: string[] = [];
            while (i < lines.length && /^\s*\d+\.\s+/.test(lines[i])) {
                items.push(lines[i].trim().replace(/^\d+\.\s+/, ""));
                i++;
            }
            blocks.push(
                <ol key={`ol-${i}`} className="space-y-1.5 pl-1">
                    {items.map((item, li) => (
                        <li key={li} className="flex items-start gap-2 text-xs text-foreground leading-relaxed">
                            <span className="px-1.5 py-0.2 rounded bg-primary/10 text-primary font-mono font-bold text-[10px] shrink-0 mt-0.5">
                                {li + 1}
                            </span>
                            <span className="flex-1 min-w-0">{renderInlineMarkdown(item, lookup, `ol-${i}-${li}`)}</span>
                        </li>
                    ))}
                </ol>
            );
            continue;
        }

        // Regular paragraph
        blocks.push(
            <p key={`p-${i}`} className="text-xs text-foreground leading-relaxed">
                {renderInlineMarkdown(trimmed, lookup, `p-${i}`)}
            </p>
        );
        i++;
    }

    return <div className={cn("space-y-2", className)}>{blocks}</div>;
}
