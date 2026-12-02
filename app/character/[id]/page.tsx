
import React from 'react';
import { notFound } from 'next/navigation';
import { characterExists } from '@/db/queries';
import { KmpCharacterSheet } from '@/components/character/kmp/KmpCharacterSheet';

interface PageProps {
    params: Promise<{ id: string }>;
}

export default async function CharacterSheetPage({ params }: PageProps) {
    const { id } = await params;
    const characterId = parseInt(id);

    if (isNaN(characterId)) {
        notFound();
    }

    // Lightweight existence check (KMP provider loads the full sheet via Ktor engine)
    const exists = await characterExists(characterId);

    if (!exists) {
        notFound();
    }

    return (
        <KmpCharacterSheet characterId={characterId} />
    );
}

