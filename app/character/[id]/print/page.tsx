import { notFound } from "next/navigation";
import { PrintableCharacterSheet } from "@/components/character/kmp/PrintableCharacterSheet";

export const dynamic = "force-dynamic";

export default async function PrintCharacterPage({
    params
}: {
    params: Promise<{ id: string }>;
}) {
    const { id } = await params;
    const numericId = parseInt(id, 10);
    if (Number.isNaN(numericId) || numericId <= 0) {
        notFound();
    }
    return <PrintableCharacterSheet characterId={numericId} />;
}
