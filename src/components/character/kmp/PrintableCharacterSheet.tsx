"use client";

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { ArrowLeft, Download, Printer, FileText, ScrollText, Loader2 } from "lucide-react";
import { Button } from "@/components/ui/button";

function fmtMod(n: number | undefined | null): string {
    const v = Number(n ?? 0);
    return v >= 0 ? `+${v}` : `${v}`;
}

function renderCheckboxes(count: number, maxRender = 10): string {
    const capped = Math.max(0, Math.min(count, maxRender));
    const boxes = "☐ ".repeat(capped).trim();
    return count > maxRender ? `${boxes} (+${count - maxRender})` : boxes;
}

export function PrintableCharacterSheet({ characterId }: { characterId: number }) {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const [sheet, setSheet] = useState<any | null>(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState<string | null>(null);
    const [includeSpellDescs, setIncludeSpellDescs] = useState(false);
    const [includeBioAndQuests, setIncludeBioAndQuests] = useState(true);

    useEffect(() => {
        let active = true;
        setLoading(true);
        fetch(`/api/engine/characters/${characterId}`, { cache: "no-store" })
            .then(async (res) => {
                if (!res.ok) throw new Error(`HTTP ${res.status}`);
                return res.json();
            })
            .then((data) => {
                if (active) {
                    setSheet(data);
                    setError(null);
                    if (data?.character?.name) {
                        document.title = `${data.character.name} — D&D 5e (2024) Character Sheet`;
                    }
                }
            })
            .catch((e) => {
                if (active) setError(e?.message || "Failed to load character");
            })
            .finally(() => {
                if (active) setLoading(false);
            });
        return () => {
            active = false;
        };
    }, [characterId]);

    if (loading) {
        return (
            <div className="min-h-screen flex items-center justify-center bg-slate-100 text-slate-700 gap-2 text-sm">
                <Loader2 className="w-4 h-4 animate-spin" />
                Preparing Printable Character Sheet...
            </div>
        );
    }

    if (error || !sheet?.character) {
        return (
            <div className="min-h-screen flex flex-col items-center justify-center bg-slate-100 text-slate-800 gap-3 p-6">
                <p className="text-red-600 font-semibold">Failed to load character #{characterId}: {error || "Not found"}</p>
                <Link href={`/character/${characterId}`}>
                    <Button variant="outline">Back to Character Sheet</Button>
                </Link>
            </div>
        );
    }

    const ch = sheet.character;
    const stats = sheet.combatStats || {};
    const abilities: any[] = sheet.abilityScores || [];
    const savingThrows: any[] = sheet.savingThrows || [];
    const skills: any[] = sheet.skills || [];
    const actions: any[] = sheet.actions || [];
    const resources: any[] = sheet.trackedResources || [];
    const inventory: any[] = sheet.inventoryItems || [];
    const knownSpells: any[] = sheet.knownSpells || [];
    const grantSlots: any[] = sheet.spellGrantSlots || [];
    const spellStats: any[] = sheet.spellcastingStats || [];
    const spellSlots = sheet.spellSlots || { slots: [], pactSlots: 0, pactSlotLevel: 0 };
    const classFeatures: any[] = sheet.classFeatures || [];
    const feats: any[] = ch.feats || [];
    const traits: any[] = ch.traits || [];
    const triggers: any[] = sheet.activeTriggerMatrix || [];
    const profs = sheet.proficiencies || { armor: [], weapons: [], tools: [] };
    const languages: any[] = ch.languages || [];
    const quests: any[] = (ch.quests || []).filter((q: any) => q.status === "active" || q.isTracked);

    const classString =
        (ch.classes || [])
            .map((c: any) => {
                const name = c.className || c.classId || "Adventurer";
                const sub = c.subclassName ? ` (${c.subclassName})` : c.subclassId ? ` (${c.subclassId})` : "";
                return `Lvl ${c.level} ${name}${sub}`;
            })
            .join(" / ") || `Lvl ${ch.level} Adventurer`;

    const raceName = ch.raceEntry?.name || ch.raceId || "Unknown";
    const bgName = ch.background?.name || ch.backgroundId || "—";

    const weaponAndFeatureActions = actions.filter(
        (a: any) => a.actionCategory === "weapon" || a.actionCategory === "unarmed" || a.actionCategory === "feature"
    );

    const spellLevelsPresent: number[] = Array.from(
        new Set<number>(knownSpells.map((ks: any) => Number(ks.spell?.level ?? 0)))
    ).sort((a, b) => a - b);

    const hasAnySpellcasting =
        spellStats.length > 0 || knownSpells.length > 0 || grantSlots.length > 0 || (spellSlots.pactSlots || 0) > 0;

    return (
        <div className="min-h-screen bg-slate-200 py-6 px-3 sm:px-6 print:bg-white print:p-0 text-slate-900">
            <style>{`
                @page {
                    size: letter portrait;
                    margin: 0.4in;
                }
                @media print {
                    html, body {
                        background: #ffffff !important;
                        color: #0f172a !important;
                        -webkit-print-color-adjust: exact;
                        print-color-adjust: exact;
                    }
                }
            `}</style>

            {/* Floating Non-Printable Toolbar */}
            <div className="print:hidden max-w-[8.5in] mx-auto mb-4 bg-white border border-slate-300 rounded-xl shadow-sm p-3 flex items-center justify-between gap-2 flex-wrap">
                <div className="flex items-center gap-2">
                    <Link href={`/character/${characterId}`}>
                        <Button variant="outline" size="sm" className="gap-1.5 text-xs">
                            <ArrowLeft className="w-3.5 h-3.5" />
                            Back to Sheet
                        </Button>
                    </Link>
                    <label className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-700 cursor-pointer px-2 py-1 rounded hover:bg-slate-100">
                        <input
                            type="checkbox"
                            checked={includeSpellDescs}
                            onChange={(e) => setIncludeSpellDescs(e.target.checked)}
                            className="rounded border-slate-300"
                        />
                        <FileText className="w-3.5 h-3.5 text-indigo-600" />
                        Full Spell Text
                    </label>
                    <label className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-700 cursor-pointer px-2 py-1 rounded hover:bg-slate-100">
                        <input
                            type="checkbox"
                            checked={includeBioAndQuests}
                            onChange={(e) => setIncludeBioAndQuests(e.target.checked)}
                            className="rounded border-slate-300"
                        />
                        <ScrollText className="w-3.5 h-3.5 text-amber-600" />
                        Bio &amp; Quests
                    </label>
                </div>

                <div className="flex items-center gap-2">
                    <a href={`/api/engine/characters/${characterId}/export`} download>
                        <Button variant="outline" size="sm" className="gap-1.5 text-xs">
                            <Download className="w-3.5 h-3.5" />
                            Download JSON
                        </Button>
                    </a>
                    <Button
                        size="sm"
                        className="gap-1.5 text-xs bg-indigo-600 hover:bg-indigo-500 text-white font-bold"
                        onClick={() => window.print()}
                    >
                        <Printer className="w-3.5 h-3.5" />
                        Print / Save as PDF
                    </Button>
                </div>
            </div>

            {/* Printable Sheet Container */}
            <div className="max-w-[8.5in] mx-auto bg-white border border-slate-300 shadow-md print:shadow-none print:border-0 p-5 sm:p-7 print:p-0 space-y-4">
                {/* ==================== PAGE 1: CORE SHEET & COMBAT ==================== */}
                <header className="border-b-2 border-slate-900 pb-2.5 flex items-end justify-between gap-4 flex-wrap">
                    <div className="flex items-center gap-3">
                        {ch.imageUrl && (
                            // eslint-disable-next-line @next/next/no-img-element
                            <img
                                src={ch.imageUrl}
                                alt={`${ch.name} portrait`}
                                className="h-14 w-14 rounded-full object-cover border-2 border-slate-900 shrink-0"
                            />
                        )}
                        <div>
                            <div className="text-[10px] font-bold uppercase tracking-widest text-slate-500">
                                D&amp;D 5e (2024 Revision) Character Sheet
                            </div>
                            <h1 className="text-2xl font-black tracking-tight text-slate-950 leading-tight">
                                {ch.name}
                            </h1>
                            <div className="text-xs font-semibold text-slate-700 mt-0.5">
                                {classString} • {raceName}
                            </div>
                        </div>
                    </div>
                    <div className="grid grid-cols-3 gap-x-4 gap-y-1 text-[11px] border border-slate-300 rounded-md px-3 py-1.5 bg-slate-50">
                        <div>
                            <span className="text-[9px] uppercase font-bold text-slate-500 block">Background</span>
                            <span className="font-semibold">{bgName}</span>
                        </div>
                        <div>
                            <span className="text-[9px] uppercase font-bold text-slate-500 block">Alignment</span>
                            <span className="font-semibold">{ch.alignment || "—"}</span>
                        </div>
                        <div>
                            <span className="text-[9px] uppercase font-bold text-slate-500 block">Size / XP</span>
                            <span className="font-semibold">{ch.size || "Medium"} • {(ch.xp ?? 0).toLocaleString()} XP</span>
                        </div>
                    </div>
                </header>

                {/* Ability Scores + Combat Vitals */}
                <section className="grid grid-cols-12 gap-3">
                    {/* 6 Abilities */}
                    <div className="col-span-12 sm:col-span-5 grid grid-cols-3 gap-1.5">
                        {abilities.map((ab: any) => (
                            <div
                                key={ab.ability}
                                className="border-2 border-slate-800 rounded-lg p-1.5 text-center bg-slate-50/70"
                            >
                                <div className="text-[9px] font-black uppercase tracking-wider text-slate-600">
                                    {ab.ability}
                                </div>
                                <div className="text-xl font-black leading-none my-0.5 text-slate-950 font-mono">
                                    {fmtMod(ab.modifier)}
                                </div>
                                <div className="text-[10px] font-mono font-bold text-slate-600 border-t border-slate-300 pt-0.5">
                                    {ab.effectiveValue}
                                </div>
                            </div>
                        ))}
                    </div>

                    {/* Core Combat Vitals */}
                    <div className="col-span-12 sm:col-span-7 grid grid-cols-4 gap-1.5">
                        <div className="border-2 border-slate-800 rounded-lg p-2 text-center">
                            <div className="text-[9px] font-black uppercase text-slate-500">Armor Class</div>
                            <div className="text-2xl font-black font-mono leading-tight">{stats.armorClass ?? 10}</div>
                            <div className="text-[8px] text-slate-500 leading-tight truncate" title={stats.armorClassBreakdown}>
                                {stats.armorClassSource || "AC"}
                            </div>
                        </div>
                        <div className="border-2 border-slate-800 rounded-lg p-2 text-center">
                            <div className="text-[9px] font-black uppercase text-slate-500">Initiative</div>
                            <div className="text-2xl font-black font-mono leading-tight">{fmtMod(stats.initiative)}</div>
                            <div className="text-[8px] text-slate-500">PB {fmtMod(stats.proficiencyBonus)}</div>
                        </div>
                        <div className="border-2 border-slate-800 rounded-lg p-2 text-center">
                            <div className="text-[9px] font-black uppercase text-slate-500">Speed</div>
                            <div className="text-2xl font-black font-mono leading-tight">{stats.speed ?? 30}<span className="text-xs font-semibold">ft</span></div>
                            <div className="text-[8px] text-slate-500">
                                {stats.darkvision > 0 ? `DV ${stats.darkvision} ft.` : "Normal Vision"}
                            </div>
                        </div>
                        <div className="border-2 border-slate-800 rounded-lg p-2 text-center">
                            <div className="text-[9px] font-black uppercase text-slate-500">Hit Points</div>
                            <div className="text-lg font-black font-mono leading-tight">
                                {ch.hpCurrent}<span className="text-slate-400">/</span>{ch.hpMax}
                            </div>
                            <div className="text-[8px] text-slate-500">
                                Temp: {ch.tempHp || 0} • HD {ch.hitDiceCurrent}/{ch.hitDiceMax}
                            </div>
                        </div>

                        {/* Secondary Vitals Bar */}
                        <div className="col-span-4 border border-slate-300 rounded-md px-2.5 py-1.5 flex items-center justify-between text-[10px] bg-slate-50 flex-wrap gap-2">
                            <span><strong>Passive Perc:</strong> {stats.passivePerception ?? 10}</span>
                            <span><strong>Extra Attacks:</strong> {stats.extraAttacks ?? 1}</span>
                            <span><strong>Heroic Insp:</strong> {ch.inspiration ? "☑" : "☐"}</span>
                            <span><strong>Death Saves:</strong> ✓ ○○○  ✗ ○○○</span>
                        </div>
                    </div>
                </section>

                {/* Defenses / Resistances Strip (if any) */}
                {((ch.resistances?.length || 0) > 0 || (ch.immunities?.length || 0) > 0 || (ch.vulnerabilities?.length || 0) > 0) && (
                    <div className="border border-slate-300 rounded-md px-3 py-1 text-[10px] flex flex-wrap gap-4 bg-slate-50">
                        {ch.resistances?.length > 0 && (
                            <span><strong>Resistances:</strong> {ch.resistances.join(", ")}</span>
                        )}
                        {ch.immunities?.length > 0 && (
                            <span><strong>Immunities:</strong> {ch.immunities.join(", ")}</span>
                        )}
                        {ch.vulnerabilities?.length > 0 && (
                            <span><strong>Vulnerabilities:</strong> {ch.vulnerabilities.join(", ")}</span>
                        )}
                    </div>
                )}

                {/* Main 2-Column Body: Left (Saves & Skills) | Right (Attacks, Resources, Gear) */}
                <section className="grid grid-cols-12 gap-4 items-start">
                    {/* Left Column: Saving Throws + 18 Skills */}
                    <div className="col-span-12 sm:col-span-4 space-y-3">
                        {/* Saving Throws */}
                        <div className="border border-slate-800 rounded-lg p-2.5">
                            <h2 className="text-[10px] font-black uppercase tracking-wider border-b border-slate-300 pb-1 mb-1.5">
                                Saving Throws
                            </h2>
                            <div className="grid grid-cols-2 gap-x-3 gap-y-1 text-[11px]">
                                {savingThrows.map((st: any) => (
                                    <div key={st.ability} className="flex items-center justify-between">
                                        <span className="flex items-center gap-1 uppercase font-semibold">
                                            <span className="text-[10px]">{st.isProficient ? "●" : "○"}</span>
                                            {st.ability}
                                            {st.advantageState === "ADVANTAGE" && <span className="text-[8px] font-bold text-emerald-700">(A)</span>}
                                            {st.advantageState === "DISADVANTAGE" && <span className="text-[8px] font-bold text-red-700">(D)</span>}
                                        </span>
                                        <span className="font-mono font-bold">{fmtMod(st.total)}</span>
                                    </div>
                                ))}
                            </div>
                        </div>

                        {/* 18 Skills */}
                        <div className="border border-slate-800 rounded-lg p-2.5">
                            <div className="flex items-center justify-between border-b border-slate-300 pb-1 mb-1.5">
                                <h2 className="text-[10px] font-black uppercase tracking-wider">Skills</h2>
                                <span className="text-[8px] text-slate-500">○ None • ● Prof • ◆ Exp</span>
                            </div>
                            <div className="space-y-0.5 text-[10.5px]">
                                {skills.map((sk: any) => (
                                    <div key={sk.key} className="flex items-center justify-between border-b border-slate-100 last:border-0 py-0.5">
                                        <span className="flex items-center gap-1 truncate">
                                            <span className="text-[9px] w-3 text-center">
                                                {sk.isExpertise ? "◆" : sk.isProficient ? "●" : "○"}
                                            </span>
                                            <span className={sk.isProficient || sk.isExpertise ? "font-semibold" : "text-slate-700"}>
                                                {sk.name}
                                            </span>
                                            <span className="text-[8.5px] uppercase text-slate-400">({sk.ability})</span>
                                            {sk.advantageState === "ADVANTAGE" && <span className="text-[8px] font-bold text-emerald-700">(A)</span>}
                                            {sk.advantageState === "DISADVANTAGE" && <span className="text-[8px] font-bold text-red-700">(D)</span>}
                                        </span>
                                        <span className="font-mono font-bold ml-2">{fmtMod(sk.total)}</span>
                                    </div>
                                ))}
                            </div>
                        </div>
                    </div>

                    {/* Right Column: Combat Actions, Resources, Equipment & Currency */}
                    <div className="col-span-12 sm:col-span-8 space-y-3">
                        {/* Attacks & Combat Features */}
                        <div className="border border-slate-800 rounded-lg p-2.5">
                            <h2 className="text-[10px] font-black uppercase tracking-wider border-b border-slate-300 pb-1 mb-1.5">
                                Weapons, Attacks &amp; Species Actions
                            </h2>
                            <table className="w-full text-[10.5px] border-collapse">
                                <thead>
                                    <tr className="text-left text-[9px] uppercase text-slate-500 border-b border-slate-300">
                                        <th className="py-1 pr-2">Action</th>
                                        <th className="py-1 pr-2">Cost / Range</th>
                                        <th className="py-1 pr-2">Hit / DC</th>
                                        <th className="py-1">Damage / Effect</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {weaponAndFeatureActions.map((atk: any) => {
                                        const hitOrDc =
                                            atk.toHitBonus != null
                                                ? fmtMod(atk.toHitBonus)
                                                : atk.saveDC != null
                                                ? `DC ${atk.saveDC} ${atk.saveAbility}`
                                                : "—";
                                        const dmgText = atk.baseDamageDice
                                            ? `${atk.baseDamageDice}${atk.damageBonus ? fmtMod(atk.damageBonus) : ""} ${atk.damageType || ""}`
                                            : atk.healingDice
                                            ? `Heal ${atk.healingDice}${atk.healingBonus ? fmtMod(atk.healingBonus) : ""}`
                                            : "—";
                                        return (
                                            <tr key={atk.id} className="border-b border-slate-100 last:border-0 align-top">
                                                <td className="py-1 pr-2 font-semibold">
                                                    {atk.name}
                                                    {atk.weaponMastery && (
                                                        <span className="ml-1 text-[8.5px] font-bold px-1 py-0.25 rounded bg-amber-100 text-amber-900 border border-amber-300">
                                                            {atk.weaponMastery}
                                                        </span>
                                                    )}
                                                    {!atk.isProficient && (
                                                        <span className="ml-1 text-[8px] text-red-700 font-bold">(No Prof)</span>
                                                    )}
                                                </td>
                                                <td className="py-1 pr-2 text-slate-600 whitespace-nowrap">
                                                    {atk.castingTime} • {atk.range}
                                                </td>
                                                <td className="py-1 pr-2 font-mono font-bold whitespace-nowrap">{hitOrDc}</td>
                                                <td className="py-1 font-mono">{dmgText}</td>
                                            </tr>
                                        );
                                    })}
                                </tbody>
                            </table>
                        </div>

                        {/* Tracked Resources */}
                        {resources.length > 0 && (
                            <div className="border border-slate-800 rounded-lg p-2.5">
                                <h2 className="text-[10px] font-black uppercase tracking-wider border-b border-slate-300 pb-1 mb-1.5">
                                    Class, Species &amp; Feat Resources
                                </h2>
                                <div className="grid grid-cols-1 sm:grid-cols-2 gap-1.5 text-[10.5px]">
                                    {resources.map((tr: any) => (
                                        <div key={tr.resource?.id} className="flex items-center justify-between border border-slate-200 rounded px-2 py-1">
                                            <div className="min-w-0 pr-2">
                                                <div className="font-semibold truncate">{tr.resource?.name}</div>
                                                <div className="text-[8.5px] uppercase text-slate-500">
                                                    Recharge: {tr.resource?.rechargeOn || "long"} ({tr.max - tr.used}/{tr.max})
                                                </div>
                                            </div>
                                            <div className="font-mono text-xs tracking-tight shrink-0">
                                                {renderCheckboxes(tr.max, 8)}
                                            </div>
                                        </div>
                                    ))}
                                </div>
                            </div>
                        )}

                        {/* Equipment & Currency */}
                        <div className="border border-slate-800 rounded-lg p-2.5">
                            <div className="flex items-center justify-between border-b border-slate-300 pb-1 mb-1.5 flex-wrap gap-2">
                                <h2 className="text-[10px] font-black uppercase tracking-wider">
                                    Inventory &amp; Currency ({Math.round(stats.currentWeight ?? 0)} / {Math.round(stats.maxCarryWeight ?? 150)} lb.)
                                </h2>
                                <div className="text-[10px] font-mono font-bold flex items-center gap-2">
                                    <span>PP: {ch.pp ?? 0}</span>
                                    <span>GP: {ch.gp ?? 0}</span>
                                    <span>EP: {ch.ep ?? 0}</span>
                                    <span>SP: {ch.sp ?? 0}</span>
                                    <span>CP: {ch.cp ?? 0}</span>
                                </div>
                            </div>
                            {inventory.length === 0 ? (
                                <p className="text-[10px] italic text-slate-500">No items carried.</p>
                            ) : (
                                <div className="grid grid-cols-1 sm:grid-cols-2 gap-x-4 gap-y-0.5 text-[10px]">
                                    {inventory.map((inv: any) => {
                                        const label = !inv.isIdentified && inv.item?.isMagical
                                            ? inv.item?.name
                                            : inv.item?.trueName || inv.item?.name || inv.item?.id;
                                        return (
                                            <div key={`${inv.item?.id}-${inv.instanceId}`} className="flex items-center justify-between border-b border-slate-100 py-0.5">
                                                <span className="truncate pr-2">
                                                    {inv.equipped ? "★ " : "• "}
                                                    <span className={inv.equipped ? "font-semibold" : ""}>{label}</span>
                                                    {inv.quantity > 1 && <span className="text-slate-500"> ×{inv.quantity}</span>}
                                                    {inv.isAttuned && <span className="ml-1 text-[8px] uppercase font-bold text-purple-700">[Attuned]</span>}
                                                </span>
                                                {inv.item?.usesMax > 0 && (
                                                    <span className="font-mono text-[9px] text-slate-500 shrink-0">
                                                        {inv.currentUses ?? inv.item.usesMax}/{inv.item.usesMax} chg
                                                    </span>
                                                )}
                                            </div>
                                        );
                                    })}
                                </div>
                            )}
                        </div>
                    </div>
                </section>

                {/* ==================== PAGE 2: SPELLCASTING, FEATURES & BIO ==================== */}
                <div className="break-before-page pt-2 space-y-4">
                    {/* Spellcasting Section */}
                    {hasAnySpellcasting && (
                        <section className="border border-slate-800 rounded-lg p-3 space-y-2.5">
                            <div className="flex items-center justify-between border-b-2 border-slate-800 pb-1.5 flex-wrap gap-2">
                                <h2 className="text-xs font-black uppercase tracking-wider">
                                    Spellcasting &amp; Grimoire
                                </h2>
                                <div className="flex flex-wrap items-center gap-3 text-[11px] font-mono font-bold">
                                    {spellStats.map((st: any) => (
                                        <span key={st.classId}>
                                            {st.className} ({st.ability}): DC {st.saveDC} • Atk {fmtMod(st.attackBonus)}
                                        </span>
                                    ))}
                                    {sheet.maxPreparedSpells > 0 && (
                                        <span className="text-slate-600">
                                            Prepared: {sheet.preparedSpellsCount}/{sheet.maxPreparedSpells}
                                        </span>
                                    )}
                                </div>
                            </div>

                            {/* Spell Slots Checkboxes */}
                            <div className="flex flex-wrap gap-2 text-[10px]">
                                {[1, 2, 3, 4, 5, 6, 7, 8, 9].map((lvl) => {
                                    const maxS = spellSlots.slots?.[lvl] ?? 0;
                                    if (maxS <= 0) return null;
                                    return (
                                        <div key={lvl} className="border border-slate-300 rounded px-2 py-0.5 bg-slate-50 font-mono">
                                            <strong>L{lvl}:</strong> {renderCheckboxes(maxS)}
                                        </div>
                                    );
                                })}
                                {(spellSlots.pactSlots ?? 0) > 0 && (
                                    <div className="border border-purple-400 rounded px-2 py-0.5 bg-purple-50 font-mono">
                                        <strong>Pact (L{spellSlots.pactSlotLevel}):</strong> {renderCheckboxes(spellSlots.pactSlots)}
                                    </div>
                                )}
                            </div>

                            {/* Granted Free-Cast / Choice Spells */}
                            {grantSlots.length > 0 && (
                                <div className="space-y-1">
                                    <h3 className="text-[9.5px] font-black uppercase text-slate-600">
                                        Always-Prepared Feat, Class &amp; Species Grants
                                    </h3>
                                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-1 text-[10px]">
                                        {grantSlots.map((slot: any) => (
                                            <div key={slot.slotId} className="flex items-center justify-between border border-slate-200 rounded px-2 py-0.5">
                                                <span className="truncate pr-2">
                                                    <strong>{slot.selectedSpellName || "(Unselected)"}</strong>{" "}
                                                    <span className="text-slate-500">— {slot.sourceName}</span>
                                                </span>
                                                {slot.grantsFreeCastPerLongRest && (
                                                    <span className="font-mono text-[9px] shrink-0">1/LR ☐</span>
                                                )}
                                            </div>
                                        ))}
                                    </div>
                                </div>
                            )}

                            {/* Spells Grouped by Level */}
                            {spellLevelsPresent.length > 0 && (
                                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                                    {spellLevelsPresent.map((lvl) => {
                                        const list = knownSpells.filter((ks: any) => Number(ks.spell?.level ?? 0) === lvl);
                                        return (
                                            <div key={lvl} className="space-y-1">
                                                <h3 className="text-[9.5px] font-black uppercase tracking-wider border-b border-slate-300 pb-0.5">
                                                    {lvl === 0 ? "Cantrips (At Will)" : `Level ${lvl} Spells`}
                                                </h3>
                                                <div className="space-y-1 text-[10px]">
                                                    {list.map((ks: any) => {
                                                        const sp = ks.spell || {};
                                                        return (
                                                            <div key={`${sp.id}-${ks.source}`} className="border-b border-slate-100 last:border-0 pb-0.5">
                                                                <div className="flex items-center justify-between gap-1">
                                                                    <span className="font-semibold">
                                                                        {lvl === 0 || ks.alwaysPrepared ? "★ " : ks.prepared ? "● " : "○ "}
                                                                        {sp.name}
                                                                        {sp.isConcentration && <span className="ml-1 text-[8px] font-bold uppercase text-purple-700">[C]</span>}
                                                                        {(ks.isRitual || sp.isRitual) && <span className="ml-1 text-[8px] font-bold uppercase text-amber-700">[R]</span>}
                                                                    </span>
                                                                    <span className="text-[9px] text-slate-500 shrink-0">
                                                                        {sp.castingTime} • {sp.range}
                                                                    </span>
                                                                </div>
                                                                {includeSpellDescs && sp.description && (
                                                                    <p className="text-[9px] text-slate-600 leading-snug mt-0.5">
                                                                        {sp.description}
                                                                    </p>
                                                                )}
                                                            </div>
                                                        );
                                                    })}
                                                </div>
                                            </div>
                                        );
                                    })}
                                </div>
                            )}
                        </section>
                    )}

                    {/* Features, Feats, Traits, Proficiencies */}
                    <section className="grid grid-cols-12 gap-3">
                        <div className="col-span-12 sm:col-span-7 border border-slate-800 rounded-lg p-2.5 space-y-2">
                            <h2 className="text-[10px] font-black uppercase tracking-wider border-b border-slate-300 pb-1">
                                Class Features, Feats &amp; Species Traits
                            </h2>
                            {feats.length > 0 && (
                                <div>
                                    <h3 className="text-[9px] font-bold uppercase text-slate-500">Feats</h3>
                                    <ul className="text-[10px] space-y-0.5 mt-0.5">
                                        {feats.map((f: any, idx: number) => (
                                            <li key={`${f.id}-${idx}`}>
                                                <strong>{f.name}:</strong> <span className="text-slate-700">{f.description}</span>
                                            </li>
                                        ))}
                                    </ul>
                                </div>
                            )}
                            {classFeatures.length > 0 && (
                                <div>
                                    <h3 className="text-[9px] font-bold uppercase text-slate-500">Class Features</h3>
                                    <ul className="text-[10px] space-y-0.5 mt-0.5">
                                        {classFeatures.map((cf: any, idx: number) => (
                                            <li key={`${cf.name}-${idx}`}>
                                                <strong>{cf.name} (L{cf.level}):</strong> <span className="text-slate-700">{cf.description}</span>
                                            </li>
                                        ))}
                                    </ul>
                                </div>
                            )}
                            {traits.length > 0 && (
                                <div>
                                    <h3 className="text-[9px] font-bold uppercase text-slate-500">Species Traits</h3>
                                    <ul className="text-[10px] space-y-0.5 mt-0.5">
                                        {traits.map((t: any, idx: number) => (
                                            <li key={`${t.id}-${idx}`}>
                                                <strong>{t.name}:</strong> <span className="text-slate-700">{t.description}</span>
                                            </li>
                                        ))}
                                    </ul>
                                </div>
                            )}
                        </div>

                        <div className="col-span-12 sm:col-span-5 space-y-3">
                            {/* Proficiencies & Languages */}
                            <div className="border border-slate-800 rounded-lg p-2.5 space-y-1.5 text-[10px]">
                                <h2 className="text-[10px] font-black uppercase tracking-wider border-b border-slate-300 pb-1">
                                    Proficiencies &amp; Languages
                                </h2>
                                <div>
                                    <strong>Armor:</strong>{" "}
                                    {profs.armor?.length > 0 ? profs.armor.map((p: any) => p.name).join(", ") : "None"}
                                </div>
                                <div>
                                    <strong>Weapons:</strong>{" "}
                                    {profs.weapons?.length > 0 ? profs.weapons.map((p: any) => p.name).join(", ") : "None"}
                                </div>
                                <div>
                                    <strong>Tools:</strong>{" "}
                                    {profs.tools?.length > 0 ? profs.tools.map((p: any) => p.name).join(", ") : "None"}
                                </div>
                                <div>
                                    <strong>Languages:</strong>{" "}
                                    {languages.length > 0
                                        ? languages.map((l: any) => l.languageName || l.languageId).join(", ")
                                        : "Common"}
                                </div>
                            </div>

                            {/* Active Combat Triggers */}
                            {triggers.length > 0 && (
                                <div className="border border-slate-800 rounded-lg p-2.5 space-y-1 text-[9.5px]">
                                    <h2 className="text-[10px] font-black uppercase tracking-wider border-b border-slate-300 pb-1">
                                        Active Triggers &amp; Masteries
                                    </h2>
                                    <ul className="space-y-1">
                                        {triggers.slice(0, 12).map((tr: any) => (
                                            <li key={tr.id}>
                                                <strong>{tr.sourceName}:</strong>{" "}
                                                <span className="text-slate-700">{tr.effectSummary}</span>
                                            </li>
                                        ))}
                                    </ul>
                                </div>
                            )}
                        </div>
                    </section>

                    {/* Optional Bio, Notes & Active Quests */}
                    {includeBioAndQuests && (ch.appearance || ch.backstory || ch.notes || quests.length > 0) && (
                        <section className="border border-slate-800 rounded-lg p-2.5 space-y-2 text-[10px]">
                            <h2 className="text-[10px] font-black uppercase tracking-wider border-b border-slate-300 pb-1">
                                Bio, Notes &amp; Active Quests
                            </h2>
                            {ch.appearance && (
                                <div><strong>Appearance:</strong> <span className="whitespace-pre-line text-slate-700">{ch.appearance}</span></div>
                            )}
                            {ch.backstory && (
                                <div><strong>Backstory:</strong> <span className="whitespace-pre-line text-slate-700">{ch.backstory}</span></div>
                            )}
                            {ch.notes && (
                                <div><strong>Notes:</strong> <span className="whitespace-pre-line text-slate-700">{ch.notes}</span></div>
                            )}
                            {quests.length > 0 && (
                                <div>
                                    <strong>Active Quests:</strong>
                                    <ul className="mt-0.5 space-y-0.5">
                                        {quests.map((q: any) => (
                                            <li key={q.id}>
                                                • <strong>{q.title}</strong>
                                                {q.location ? ` (${q.location})` : ""}
                                                {q.objectives?.length > 0 && (
                                                    <span className="text-slate-600">
                                                        {" "}— {q.objectives.map((o: any) => `${o.isCompleted ? "☑" : "☐"} ${o.description}`).join("; ")}
                                                    </span>
                                                )}
                                            </li>
                                        ))}
                                    </ul>
                                </div>
                            )}
                        </section>
                    )}
                </div>
            </div>
        </div>
    );
}
