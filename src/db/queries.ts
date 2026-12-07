import { db } from "./index";
import { eq } from "drizzle-orm";
import { characters, classes } from "./schema";

export async function getClasses() {
    return await db.query.classes.findMany({
        orderBy: (classes, { asc }) => [asc(classes.name)],
    });
}

export async function getBackgrounds() {
    return await db.query.backgrounds.findMany({
        orderBy: (backgrounds, { asc }) => [asc(backgrounds.name)],
    });
}

export async function getRaces() {
    return await db.query.races.findMany({
        orderBy: (races, { asc }) => [asc(races.name)],
    });
}

export async function getFeats() {
    return await db.query.feats.findMany({
        orderBy: (feats, { asc }) => [asc(feats.name)],
    });
}

export async function getLanguages() {
    return await db.query.languages.findMany({
        orderBy: (languages, { asc }) => [asc(languages.name)],
    });
}

export async function getAllCharacters() {
    noStore();
    try {
        return await db.query.characters.findMany({
            with: {
                raceEntry: true,
                background: true,
                classes: {
                    with: {
                        class: true,
                        subclass: true
                    }
                }
            },
            orderBy: (characters, { desc }) => [desc(characters.updatedAt)]
        });
    } catch (err: any) {
        const msg = `${err?.message || ""} ${err?.cause?.message || ""}`;
        if (err?.cause?.code === "42703" || msg.includes("is_archived")) {
            const rows = await db.query.characters.findMany({
                columns: { isArchived: false },
                with: {
                    raceEntry: true,
                    background: true,
                    classes: {
                        with: {
                            class: true,
                            subclass: true
                        }
                    }
                },
                orderBy: (characters, { desc }) => [desc(characters.updatedAt)]
            });
            return rows.map((r) => ({ ...r, isArchived: false }));
        }
        throw err;
    }
}


import { unstable_noStore as noStore } from "next/cache";

export async function characterExists(id: number): Promise<boolean> {
    noStore();
    const row = await db
        .select({ id: characters.id })
        .from(characters)
        .where(eq(characters.id, id))
        .limit(1);
    return row.length > 0;
}

export async function getCharacterById(id: number) {
    noStore();
    const runQuery = async (includeItemMechanics: boolean) =>
        db.query.characters.findFirst({
            where: eq(characters.id, id),
            with: {
                classes: {
                    with: {
                        class: true,
                        subclass: true,
                    }
                },
                spells: {
                    with: {
                        spell: true
                    }
                },
                inventory: {
                    with: {
                        item: includeItemMechanics
                            ? true
                            : { columns: { mechanics: false } }
                    }
                },
                languages: {
                    with: {
                        language: true
                    }
                },
                conditions: {
                    with: {
                        condition: true
                    }
                },
                raceEntry: true,
                background: true,
                quests: {
                    with: {
                        objectives: true,
                        logs: true
                    }
                },
                resources: {
                    with: {
                        resource: true
                    }
                }
            }
        });

    try {
        return await runQuery(true);
    } catch (err: any) {
        const msg = `${err?.message || ""} ${err?.cause?.message || ""}`;
        if (err?.cause?.code === "42703" || msg.includes("mechanics")) {
            return await runQuery(false);
        }
        throw err;
    }
}
