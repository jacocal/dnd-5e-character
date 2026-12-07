"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Archive, ArchiveRestore } from "lucide-react";
import { Button } from "@/components/ui/button";

interface ArchiveCharacterButtonProps {
    characterId: number;
    characterName: string;
    isArchived: boolean;
    compact?: boolean;
    onToggled?: (archived: boolean) => void;
}

export function ArchiveCharacterButton({
    characterId,
    characterName,
    isArchived,
    compact = true,
    onToggled
}: ArchiveCharacterButtonProps) {
    const router = useRouter();
    const [pending, setPending] = useState(false);

    const handleToggle = async (e: React.MouseEvent) => {
        e.preventDefault();
        e.stopPropagation();
        if (pending) return;
        setPending(true);
        try {
            const nextArchived = !isArchived;
            const resp = await fetch(`/api/engine/characters/${characterId}/archive`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ archived: nextArchived })
            });
            if (resp.ok) {
                onToggled?.(nextArchived);
                router.refresh();
            }
        } finally {
            setPending(false);
        }
    };

    if (isArchived) {
        return (
            <Button
                type="button"
                variant="outline"
                size="sm"
                disabled={pending}
                onClick={handleToggle}
                title={`Restore ${characterName} to the active campaign party`}
                className="h-7 px-2.5 text-xs gap-1.5 font-semibold"
            >
                <ArchiveRestore className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" />
                <span>{pending ? "Restoring..." : "Restore"}</span>
            </Button>
        );
    }

    if (compact) {
        return (
            <Button
                type="button"
                variant="ghost"
                size="icon"
                disabled={pending}
                onClick={handleToggle}
                className="text-muted-foreground hover:text-amber-600 dark:hover:text-amber-400 hover:bg-amber-500/10"
                title={`Archive ${characterName} (hides from Battle Map & DM Command Center)`}
                aria-label={`Archive ${characterName}`}
            >
                <Archive className="w-4 h-4" />
            </Button>
        );
    }

    return (
        <Button
            type="button"
            variant="outline"
            size="sm"
            disabled={pending}
            onClick={handleToggle}
            className="h-7 px-2.5 text-xs gap-1.5"
        >
            <Archive className="w-3.5 h-3.5 text-amber-600 dark:text-amber-400" />
            <span>{pending ? "Archiving..." : "Archive"}</span>
        </Button>
    );
}
