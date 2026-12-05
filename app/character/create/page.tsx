import Link from "next/link";
import { ArrowLeft } from "lucide-react";
import { db } from "@/db";
import { Button } from "@/components/ui/button";
import CharacterCreationWizard from "@/components/character/create/CharacterCreationWizard";
import type { CreationCatalog } from "@/components/character/create/creationTypes";

export const dynamic = "force-dynamic";

export default async function CreateCharacterPage() {
    const [classes, subclasses, races, traits, backgrounds, feats, spells, items, languages] =
        await Promise.all([
            db.query.classes.findMany({ orderBy: (t, { asc }) => [asc(t.name)] }),
            db.query.subclasses.findMany({ orderBy: (t, { asc }) => [asc(t.name)] }),
            db.query.races.findMany({ orderBy: (t, { asc }) => [asc(t.name)] }),
            db.query.traits.findMany({ orderBy: (t, { asc }) => [asc(t.name)] }),
            db.query.backgrounds.findMany({ orderBy: (t, { asc }) => [asc(t.name)] }),
            db.query.feats.findMany({ orderBy: (t, { asc }) => [asc(t.name)] }),
            db.query.spells.findMany({ orderBy: (t, { asc }) => [asc(t.level), asc(t.name)] }),
            db.query.items.findMany({ orderBy: (t, { asc }) => [asc(t.name)] }),
            db.query.languages.findMany({ orderBy: (t, { asc }) => [asc(t.name)] }),
        ]);

    const catalog: CreationCatalog = {
        classes: classes.map((c) => ({
            id: c.id,
            name: c.name,
            hitDie: c.hitDie,
            savingThrows: c.savingThrows || [],
            spellcastingAbility: c.spellcastingAbility,
            spellcastingType: c.spellcastingType,
            spellPrepMode: c.spellPrepMode,
            proficiencies: (c.proficiencies as CreationCatalog["classes"][number]["proficiencies"]) || null,
            skillOptions: (c.skillOptions as CreationCatalog["classes"][number]["skillOptions"]) || null,
            startingEquipmentOptions:
                (c.startingEquipmentOptions as CreationCatalog["classes"][number]["startingEquipmentOptions"]) || null,
        })),
        subclasses: subclasses.map((s) => ({
            id: s.id,
            classId: s.classId,
            name: s.name,
            description: s.description,
            spellcastingType: s.spellcastingType,
            grantedSpells: (s.grantedSpells as Record<string, string[]>) || null,
        })),
        races: races.map((r) => ({
            id: r.id,
            name: r.name,
            description: r.description,
            traitOptions: (r.traitOptions as string[]) || null,
            modifiers: (r.modifiers as CreationCatalog["races"][number]["modifiers"]) || null,
        })),
        traits: traits.map((t) => ({
            id: t.id,
            name: t.name,
            description: t.description,
            race: t.race,
        })),
        backgrounds: backgrounds.map((b) => ({
            id: b.id,
            name: b.name,
            description: b.description,
            abilityOptions: b.abilityOptions || null,
            modifiers: (b.modifiers as CreationCatalog["backgrounds"][number]["modifiers"]) || null,
            originFeatId: b.originFeatId,
            originFeatClass: b.originFeatClass,
            toolProficiencies:
                (b.toolProficiencies as CreationCatalog["backgrounds"][number]["toolProficiencies"]) || null,
            startingEquipmentOptions:
                (b.startingEquipmentOptions as CreationCatalog["backgrounds"][number]["startingEquipmentOptions"]) || null,
        })),
        feats: feats.map((f) => ({
            id: f.id,
            name: f.name,
            description: f.description,
            category: f.category,
            repeatable: f.repeatable,
            prerequisites: f.prerequisites,
        })),
        spells: spells.map((sp) => ({
            id: sp.id,
            name: sp.name,
            level: sp.level,
            school: sp.school,
            castingTime: sp.castingTime,
            range: sp.range,
            isRitual: sp.isRitual,
            isConcentration: sp.isConcentration,
            description: sp.description,
            classes: sp.classes || [],
        })),
        items: items.map((it) => ({
            id: it.id,
            name: it.name,
            type: it.type,
            category: it.category,
            damageDice: it.damageDice,
            weaponMastery: it.weaponMastery,
            properties: it.properties || null,
            armorClass: it.armorClass,
            tags: it.tags || [],
        })),
        languages: languages.map((l) => ({
            id: l.id,
            name: l.name,
            type: l.type || "Standard",
        })),
    };

    return (
        <div className="min-h-screen bg-slate-50 dark:bg-slate-950 flex flex-col">
            <header className="bg-white dark:bg-slate-900 shadow-sm p-4 border-b border-slate-200 dark:border-slate-800">
                <div className="container mx-auto max-w-7xl flex items-center justify-between gap-4">
                    <div className="flex items-center gap-3">
                        <Link href="/">
                            <Button variant="ghost" size="icon" className="shrink-0">
                                <ArrowLeft size={20} />
                            </Button>
                        </Link>
                        <div>
                            <h1 className="text-xl font-bold text-slate-900 dark:text-white">
                                2024 Character Builder
                            </h1>
                            <p className="text-xs text-slate-500 dark:text-slate-400">
                                Guided Level 1–20 D&amp;D 5e (2024) builder with live KMP rules engine preview
                            </p>
                        </div>
                    </div>
                </div>
            </header>

            <main className="flex-1">
                <CharacterCreationWizard catalog={catalog} />
            </main>
        </div>
    );
}
