"use client";

import { useEffect, useState } from "react";
import { KmpCharacterProvider, useKmpCharacter } from "@/components/character/kmp/KmpCharacterProvider";
import { KmpAbilityScoreList } from "@/components/character/kmp/KmpAbilityScoreList";
import { KmpCombatStats } from "@/components/character/kmp/KmpCombatStats";
import { KmpVitalsStatusStrip } from "@/components/character/kmp/KmpVitalsStatusStrip";
import { KmpSpellList } from "@/components/character/kmp/KmpSpellList";
import { KmpInventoryList } from "@/components/character/kmp/KmpInventoryList";
import { KmpAttacksList } from "@/components/character/kmp/KmpAttacksList";
import { KmpFeaturesTab } from "@/components/character/kmp/KmpFeaturesTab";
import { KmpQuestLog, PinnedQuestHudBanner } from "@/components/character/kmp/KmpQuestLog";
import { KmpTurnCheatSheet } from "@/components/character/kmp/KmpTurnCheatSheet";
import { KmpResourceList } from "@/components/character/kmp/KmpResourceList";
import { KmpSkillsPanel } from "@/components/character/kmp/KmpSkillsPanel";
import { ActionRollComposer } from "@/components/character/ActionRollComposer";
import { EventLogPanel } from "@/components/character/EventLogPanel";
import { CoPilotSidebar } from "@/components/copilot/CoPilotSidebar";

import { BioTab } from "@/components/character/BioTab";
import { CharacterAvatarEditor } from "@/components/character/CharacterAvatarEditor";
import { CurrencyTracker } from "@/components/character/CurrencyTracker";
import { ExperienceBar } from "@/components/character/ExperienceBar";
import { KmpLevelUpFlow } from "@/components/character/kmp/KmpLevelUpFlow";

import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import {
    DropdownMenu,
    DropdownMenuContent,
    DropdownMenuItem,
    DropdownMenuSeparator,
    DropdownMenuTrigger
} from "@/components/ui/dropdown-menu";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import {
    ArrowLeft,
    Moon,
    Sun,
    Dices,
    Swords,
    BookOpen,
    Backpack,
    ScrollText,
    Sparkles,
    Zap,
    X,
    RotateCcw,
    SlidersHorizontal,
    Compass,
    Printer,
    FileJson,
    MoreHorizontal,
    Pencil,
    History,
    ChevronDown,
    ArrowUpRight
} from "lucide-react";
import Link from "next/link";
import { fetchClasses } from "@/app/actions";
import { cn } from "@/lib/utils";

type WorkspaceTab = "stats" | "actions" | "spells" | "gear" | "character";

function KmpPageContent({ characterId }: { characterId: number }) {
    const {
        viewModel: vm,
        state,
        sheet,
        isLoading,
        error,
        openRollComposer,
        executeQuickRoll,
        executeInstantRoll,
        composerOpen,
        setComposerOpen,
        composerRequest,
        lastRollOutcome,
        toastRollOutcome,
        lastInstantRequest,
        dismissToastRoll,
        concentrationCheckDc,
        dismissConcentrationCheck,
        liveUpdateNotice,
        dismissLiveUpdateNotice,
        editMode,
        setEditMode,
        preferredDiceMode,
        setPreferredDiceMode
    } = useKmpCharacter();

    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const [classes, setClasses] = useState<any[]>([]);
    const [activeTab, setActiveTab] = useState<WorkspaceTab>("actions");
    const [activityLogOpen, setActivityLogOpen] = useState(false);
    const [openQuestIdFromHud, setOpenQuestIdFromHud] = useState<number | null>(null);

    useEffect(() => {
        fetchClasses().then(setClasses);
        if (typeof window !== "undefined" && characterId) {
            window.localStorage.setItem("dnd_battlemap_char_id", String(characterId));
        }
    }, [characterId]);

    if (isLoading && !sheet) {
        return (
            <div className="flex items-center justify-center min-h-screen bg-background text-muted-foreground">
                <div className="animate-pulse text-sm font-medium">Loading character sheet...</div>
            </div>
        );
    }

    if (error && !sheet) {
        return (
            <div className="flex items-center justify-center min-h-screen bg-background text-destructive text-sm">
                Error: {error}
            </div>
        );
    }

    const { character } = state || {};

    if (!character) {
        return (
            <div className="flex items-center justify-center min-h-screen bg-background">
                <div className="text-center py-12 space-y-3">
                    <Button onClick={() => vm?.loadCharacter(characterId)}>Reload Character</Button>
                    <p className="text-xs text-muted-foreground">Character ID: {characterId}</p>
                </div>
            </div>
        );
    }

    const classString =
        character.classes?.length > 0
            ? character.classes
                  .map(
                      (c: {
                          classId: string;
                          className?: string;
                          subclassId?: string;
                          subclassName?: string;
                          level: number;
                      }) => {
                          const name = c.className || c.classId || "Unknown";
                          const subName = c.subclassName
                              ? ` (${c.subclassName})`
                              : c.subclassId
                                ? ` (${c.subclassId})`
                                : "";
                          return `Lv ${c.level} ${name}${subName}`;
                      }
                  )
                  .join(" / ")
            : "Commoner";

    const hasSpellsTab =
        (state?.resolvedSpellcastingStats || []).length > 0 ||
        (state?.resolvedSpells || []).length > 0 ||
        (state?.spellGrantSlots || []).length > 0;

    const unselectedGrantsCount = (state?.spellGrantSlots || []).filter((s: any) => !s.selectedSpellId).length;
    const preparedCount = state?.preparedSpellsCount ?? 0;
    const maxPrepared = state?.maxPreparedSpells ?? 0;
    const eventCount = (character.events || []).length;

    const desktopTabs: Array<{ id: WorkspaceTab; label: string; icon: any; badge?: string | number }> = [
        { id: "actions", label: "Actions", icon: Swords },
        ...(hasSpellsTab
            ? [
                  {
                      id: "spells" as WorkspaceTab,
                      label: "Spells",
                      icon: BookOpen,
                      badge: maxPrepared > 0 ? `${preparedCount}/${maxPrepared}` : undefined
                  }
              ]
            : []),
        {
            id: "gear",
            label: "Gear",
            icon: Backpack,
            badge: (state?.resolvedItems || []).length || undefined
        },
        { id: "character", label: "Character", icon: ScrollText }
    ];

    const mobileTabs: Array<{ id: WorkspaceTab; label: string; icon: any; badge?: string | number }> = [
        { id: "stats", label: "Stats", icon: SlidersHorizontal },
        ...desktopTabs.map((t) => ({ ...t, label: t.id === "character" ? "Char" : t.label }))
    ];

    const resolvedDesktopTab: WorkspaceTab =
        activeTab === "stats"
            ? "actions"
            : activeTab === "spells" && !hasSpellsTab
              ? "actions"
              : activeTab;

    return (
        <div className="flex flex-col min-h-screen bg-muted/30 dark:bg-background pb-24 lg:pb-12">
            {/* Interactive Action & Roll Composer */}
            <ActionRollComposer
                open={composerOpen}
                onOpenChange={setComposerOpen}
                initialRequest={composerRequest}
                sheet={sheet}
                lastRollOutcome={lastRollOutcome}
                onExecuteRoll={executeQuickRoll}
                concentrationRequiredDc={concentrationCheckDc}
                onDismissConcentrationPrompt={dismissConcentrationCheck}
                defaultDiceMode={preferredDiceMode}
                onChangeDefaultDiceMode={setPreferredDiceMode}
            />

            {/* Slide-Over Activity & Roll History Drawer */}
            <Sheet open={activityLogOpen} onOpenChange={setActivityLogOpen}>
                <SheetContent side="right" className="w-full sm:max-w-md flex flex-col">
                    <SheetHeader className="pb-3 border-b border-border">
                        <SheetTitle className="flex items-center justify-between pr-6 text-base">
                            <span className="flex items-center gap-2">
                                <History className="w-4 h-4 text-indigo-500" />
                                Activity &amp; Roll Log
                            </span>
                            <Badge variant="secondary" className="font-mono text-[11px]">
                                {eventCount}
                            </Badge>
                        </SheetTitle>
                    </SheetHeader>
                    <div className="pt-3 flex-1">
                        <EventLogPanel events={character.events || []} embedded />
                    </div>
                </SheetContent>
            </Sheet>

            {/* Slim Calm Header */}
            <header className="bg-background/95 backdrop-blur-md border-b border-border sticky top-0 z-30">
                <div className="container mx-auto max-w-7xl px-3 sm:px-5 h-14 flex items-center justify-between gap-2">
                    {/* Left: Back + Avatar + Name/Class */}
                    <div className="flex items-center gap-2 min-w-0 flex-1">
                        <Link href="/">
                            <Button
                                variant="ghost"
                                size="icon"
                                className="shrink-0 h-8 w-8 -ml-1 text-muted-foreground hover:text-foreground"
                                title="Back to Party Roster"
                            >
                                <ArrowLeft className="w-4 h-4" />
                            </Button>
                        </Link>

                        <CharacterAvatarEditor
                            characterName={character.name}
                            imageUrl={character.imageUrl}
                            onSave={(nextUrl) => vm?.updateAvatar(nextUrl)}
                        />

                        <div className="min-w-0 flex-1">
                            <div className="flex items-center gap-2">
                                <h1 className="text-sm sm:text-base font-bold text-foreground leading-tight truncate">
                                    {character.name}
                                </h1>
                                <Badge
                                    variant="secondary"
                                    className="hidden sm:inline-flex text-[10px] h-5 px-2 font-semibold truncate max-w-[260px]"
                                >
                                    {classString}
                                </Badge>
                            </div>
                            <p className="text-[11px] text-muted-foreground truncate">
                                <span className="sm:hidden">{classString}</span>
                                <span className="hidden sm:inline">
                                    {character.raceEntry?.name || character.raceId} ·{" "}
                                    {character.background?.name || "Adventurer"}
                                </span>
                            </p>
                        </div>
                    </div>

                    {/* Right: Calm Minimal Controls */}
                    <div className="flex items-center gap-1.5 shrink-0">
                        {/* Direct Link to Character-Scoped Battle Map */}
                        <Link href={`/map?characterId=${characterId}`}>
                            <Button
                                variant="outline"
                                size="sm"
                                className="h-8 px-2.5 gap-1.5 text-xs font-medium"
                                title="Open Full-Screen Battle Map for this character"
                            >
                                <Compass className="w-3.5 h-3.5 text-indigo-500" />
                                <span className="hidden sm:inline">Battle Map</span>
                            </Button>
                        </Link>

                        {/* Rest Dropdown (Desktop; mobile uses Vitals Bottom Sheet) */}
                        <DropdownMenu>
                            <DropdownMenuTrigger asChild>
                                <Button
                                    variant="outline"
                                    size="sm"
                                    className="hidden md:inline-flex h-8 px-2.5 gap-1 text-xs font-medium"
                                >
                                    <Moon className="w-3.5 h-3.5 text-indigo-400" />
                                    <span>Rest</span>
                                    <ChevronDown className="w-3 h-3 opacity-60" />
                                </Button>
                            </DropdownMenuTrigger>
                            <DropdownMenuContent align="end" className="w-52">
                                <DropdownMenuItem
                                    className="cursor-pointer gap-2 text-xs"
                                    onSelect={() => vm?.shortRest()}
                                >
                                    <Sun className="w-3.5 h-3.5 text-amber-500" />
                                    <div>
                                        <div className="font-semibold">Short Rest</div>
                                        <div className="text-[10px] text-muted-foreground">
                                            Pact Slots &amp; Short Rest features
                                        </div>
                                    </div>
                                </DropdownMenuItem>
                                <DropdownMenuItem
                                    className="cursor-pointer gap-2 text-xs"
                                    onSelect={() => {
                                        const clsList: any[] = character.classes || [];
                                        const availCls =
                                            clsList.find((c: any) => (c.level || 1) - (c.hitDiceUsed || 0) > 0) ||
                                            clsList[0];
                                        openRollComposer({
                                            rollType: "hit_die",
                                            targetId: availCls?.classId || "hit_die",
                                            label: `Spend ${availCls?.className || "Class"} Hit Die (1d${availCls?.hitDie || 8})`
                                        });
                                    }}
                                >
                                    <Dices className="w-3.5 h-3.5 text-emerald-500" />
                                    <div>
                                        <div className="font-semibold">Spend Hit Die</div>
                                        <div className="text-[10px] text-muted-foreground">
                                            Roll Hit Die + CON to heal (Short Rest)
                                        </div>
                                    </div>
                                </DropdownMenuItem>
                                <DropdownMenuItem
                                    className="cursor-pointer gap-2 text-xs"
                                    onSelect={() => vm?.longRest()}
                                >
                                    <Moon className="w-3.5 h-3.5 text-indigo-400" />
                                    <div>
                                        <div className="font-semibold">Long Rest</div>
                                        <div className="text-[10px] text-muted-foreground">
                                            Full HP, Slots, Hit Dice &amp; Resources
                                        </div>
                                    </div>
                                </DropdownMenuItem>
                            </DropdownMenuContent>
                        </DropdownMenu>

                        {/* Dice Tray Icon */}
                        <Button
                            variant="ghost"
                            size="icon"
                            className="h-8 w-8 text-muted-foreground hover:text-foreground"
                            onClick={() =>
                                openRollComposer({
                                    rollType: "custom_dice",
                                    targetId: "1d20",
                                    label: "Tabletop Dice Tray"
                                })
                            }
                            title="Open Tabletop Dice Tray"
                        >
                            <Dices className="w-4 h-4" />
                        </Button>

                        {/* AI Co-Pilot Sidebar Trigger */}
                        <CoPilotSidebar
                            characterId={character.id}
                            characterName={character.name}
                            knownEntities={{
                                spells: (state?.resolvedSpells || [])
                                    .map((s: any) => s.spell?.name || s.name)
                                    .filter(Boolean),
                                items: (state?.resolvedItems || [])
                                    .map((inv: any) => inv.item?.trueName || inv.item?.name)
                                    .filter(Boolean)
                            }}
                            onOpenRollComposer={openRollComposer}
                            onQuickSimulatedRoll={executeQuickRoll}
                            onLearnAndPrepareSpell={(spellId) => vm?.prepareSpell(spellId, true)}
                            onAddQuestObjective={(qId, desc) => vm?.addQuestObjective(qId, desc, 99)}
                            onAddQuestLog={(qId, content) => vm?.addQuestLog(qId, content)}
                            onCreateExtractedQuest={(qData) =>
                                vm?.addQuest(
                                    qData.title,
                                    qData.description,
                                    qData.category || "main",
                                    qData.giver,
                                    qData.location,
                                    qData.rewardXp || 0,
                                    qData.rewardGp || 0,
                                    qData.rewardNotes,
                                    qData.objectives || []
                                )
                            }
                        />

                        {/* Edit Mode Toggle */}
                        <Button
                            type="button"
                            variant={editMode ? "default" : "ghost"}
                            size="sm"
                            onClick={() => setEditMode(!editMode)}
                            className={cn(
                                "h-8 px-2.5 gap-1 text-xs font-medium",
                                editMode
                                    ? "bg-amber-500 hover:bg-amber-600 text-slate-950"
                                    : "text-muted-foreground hover:text-foreground"
                            )}
                            title={
                                editMode
                                    ? "Exit Edit Mode (back to Tap-to-Roll)"
                                    : "Enter Edit Mode (edit proficiencies & overrides)"
                            }
                        >
                            <Pencil className="w-3.5 h-3.5" />
                            <span className="hidden md:inline">{editMode ? "Editing" : "Edit"}</span>
                        </Button>

                        {/* More Menu (Activity Log, Character/Level Up, Export) */}
                        <DropdownMenu>
                            <DropdownMenuTrigger asChild>
                                <Button
                                    variant="ghost"
                                    size="icon"
                                    className="h-8 w-8 text-muted-foreground hover:text-foreground"
                                    title="More tools & export"
                                >
                                    <MoreHorizontal className="w-4 h-4" />
                                </Button>
                            </DropdownMenuTrigger>
                            <DropdownMenuContent align="end" className="w-52">
                                <DropdownMenuItem
                                    className="cursor-pointer gap-2 text-xs"
                                    onSelect={() => setActivityLogOpen(true)}
                                >
                                    <History className="w-3.5 h-3.5 text-indigo-500" />
                                    <span>Activity &amp; Roll Log</span>
                                    {eventCount > 0 && (
                                        <span className="ml-auto text-[10px] font-mono text-muted-foreground">
                                            {eventCount}
                                        </span>
                                    )}
                                </DropdownMenuItem>
                                <DropdownMenuItem
                                    className="cursor-pointer gap-2 text-xs"
                                    onSelect={() => setActiveTab("character")}
                                >
                                    <ScrollText className="w-3.5 h-3.5 text-amber-500" />
                                    <span>Level Up, Quests &amp; Bio</span>
                                </DropdownMenuItem>
                                <DropdownMenuSeparator />
                                <DropdownMenuItem
                                    className="cursor-pointer gap-2 text-xs"
                                    onSelect={() => {
                                        window.open(`/character/${characterId}/print`, "_blank", "noopener,noreferrer");
                                    }}
                                >
                                    <Printer className="w-3.5 h-3.5 text-indigo-500" />
                                    <span>Print / Save as PDF</span>
                                </DropdownMenuItem>
                                <DropdownMenuItem
                                    className="cursor-pointer gap-2 text-xs"
                                    onSelect={() => {
                                        const a = document.createElement("a");
                                        a.href = `/api/engine/characters/${characterId}/export`;
                                        a.download = "";
                                        document.body.appendChild(a);
                                        a.click();
                                        document.body.removeChild(a);
                                    }}
                                >
                                    <FileJson className="w-3.5 h-3.5 text-emerald-500" />
                                    <span>Download JSON Backup</span>
                                </DropdownMenuItem>
                            </DropdownMenuContent>
                        </DropdownMenu>
                    </div>
                </div>
            </header>

            <main className="container mx-auto px-3 sm:px-5 pt-3 sm:pt-4 flex-grow w-full max-w-7xl space-y-4">
                {/* Quiet Actionable Notices (only when actually needed) */}
                {editMode && (
                    <div className="px-3.5 py-2 rounded-xl bg-amber-500/10 border border-amber-500/30 text-amber-900 dark:text-amber-200 flex items-center justify-between gap-2 text-xs">
                        <span className="flex items-center gap-2">
                            <Pencil className="w-3.5 h-3.5 text-amber-600 dark:text-amber-400 shrink-0" />
                            <span>
                                <strong>Edit Mode active</strong> — click skill/save rows to edit proficiencies or adjust
                                character overrides.
                            </span>
                        </span>
                        <Button size="sm" variant="ghost" className="h-6 text-xs" onClick={() => setEditMode(false)}>
                            Done
                        </Button>
                    </div>
                )}

                {unselectedGrantsCount > 0 && hasSpellsTab && (
                    <button
                        type="button"
                        onClick={() => setActiveTab("spells")}
                        className="w-full px-3.5 py-2 rounded-xl bg-amber-500/10 hover:bg-amber-500/15 border border-amber-500/30 text-amber-900 dark:text-amber-200 flex items-center justify-between gap-2 text-xs transition-colors"
                    >
                        <span className="flex items-center gap-2">
                            <Sparkles className="w-3.5 h-3.5 text-amber-500 shrink-0" />
                            <span>
                                <strong>{unselectedGrantsCount}</strong> unselected Feat/Species spell choice(s) ready
                            </span>
                        </span>
                        <span className="font-semibold underline shrink-0">Choose in Spells →</span>
                    </button>
                )}

                {/* ONE Unified Vitals & Status Strip (Desktop Strip + Mobile 1-Row Pill & Bottom Sheet) */}
                <KmpVitalsStatusStrip />

                {/* Optional Pinned Quest Chip (renders null unless a quest is actively pinned) */}
                <PinnedQuestHudBanner
                    onOpenQuestInDrawer={(qId) => {
                        setOpenQuestIdFromHud(qId);
                        setActiveTab("character");
                    }}
                />

                {/* Main 2-Pane Workspace: Persistent Left Rail on Desktop + 4 Clean Zero-Overlap Tabs */}
                <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
                    {/* Left Rail: Abilities, Saves & Skills (Stats tab on mobile) */}
                    <aside
                        className={cn(
                            "space-y-4 lg:col-span-4",
                            activeTab === "stats" ? "block" : "hidden lg:block"
                        )}
                    >
                        <div className="bg-card p-4 rounded-2xl shadow-xs border border-border">
                            <KmpAbilityScoreList />
                        </div>

                        <div className="bg-card p-4 rounded-2xl shadow-xs border border-border">
                            <KmpCombatStats />
                        </div>

                        <div className="bg-card p-4 rounded-2xl shadow-xs border border-border">
                            <KmpSkillsPanel />
                        </div>
                    </aside>

                    {/* Right Main Workspace */}
                    <section
                        className={cn(
                            "lg:col-span-8 space-y-4",
                            activeTab === "stats" ? "hidden lg:block" : "block"
                        )}
                    >
                        {/* Desktop shadcn Tabs Navigation Bar */}
                        <div className="hidden lg:block">
                            <Tabs
                                value={resolvedDesktopTab}
                                onValueChange={(v) => setActiveTab(v as WorkspaceTab)}
                            >
                                <TabsList className="w-full h-11 p-1 bg-card border border-border shadow-xs grid auto-cols-fr grid-flow-col">
                                    {desktopTabs.map((t) => {
                                        const Icon = t.icon;
                                        return (
                                            <TabsTrigger
                                                key={t.id}
                                                value={t.id}
                                                className="gap-2 text-xs data-[state=active]:bg-indigo-600 data-[state=active]:text-white"
                                            >
                                                <Icon className="w-3.5 h-3.5 shrink-0" />
                                                <span>{t.label}</span>
                                                {t.badge !== undefined && (
                                                    <span className="text-[10px] px-1.5 py-0.2 rounded-full font-mono bg-black/10 dark:bg-white/10">
                                                        {t.badge}
                                                    </span>
                                                )}
                                            </TabsTrigger>
                                        );
                                    })}
                                </TabsList>
                            </Tabs>
                        </div>

                        {/* TAB 1: Actions (Weapons, Stances, Companions & Class/Species Resources — no spellbook/log clutter) */}
                        {(activeTab === "actions" || activeTab === "stats") && (
                            <div className="space-y-4 animate-in fade-in duration-150">
                                <div className="bg-card p-4 rounded-2xl shadow-xs border border-border">
                                    <KmpAttacksList />
                                </div>

                                <div className="bg-card p-4 rounded-2xl shadow-xs border border-border">
                                    <h2 className="text-[11px] font-semibold uppercase text-muted-foreground mb-3 tracking-wider">
                                        Class, Species &amp; Feat Resources
                                    </h2>
                                    <KmpResourceList />
                                </div>
                            </div>
                        )}

                        {/* TAB 2: Spells (Single Source of Truth for Spell Slots, Casting & Preparation) */}
                        {activeTab === "spells" && hasSpellsTab && (
                            <div className="animate-in fade-in duration-150">
                                <KmpSpellList />
                            </div>
                        )}

                        {/* TAB 3: Gear (Inventory, Attunement, Consumables & Currency) */}
                        {activeTab === "gear" && (
                            <div className="space-y-4 animate-in fade-in duration-150">
                                <div className="bg-card p-4 rounded-2xl shadow-xs border border-border flex items-center justify-between flex-wrap gap-3">
                                    <div>
                                        <h2 className="text-[11px] font-semibold uppercase text-muted-foreground tracking-wider">
                                            Coin Purse
                                        </h2>
                                        <p className="text-xs text-muted-foreground">
                                            Track currency or convert earn/spend
                                        </p>
                                    </div>
                                    <CurrencyTracker />
                                </div>

                                <KmpInventoryList />
                            </div>
                        )}

                        {/* TAB 4: Character (XP/Level Up + Segmented Features / Triggers / Quests & Bio) */}
                        {activeTab === "character" && (
                            <div className="space-y-4 animate-in fade-in duration-150">
                                {/* Progression & Character Tools Bar */}
                                <div className="bg-card p-4 rounded-2xl shadow-xs border border-border space-y-3">
                                    <div className="flex items-center justify-between gap-2 flex-wrap">
                                        <h2 className="text-[11px] font-semibold uppercase text-muted-foreground tracking-wider">
                                            Progression &amp; Reference
                                        </h2>
                                        <div className="flex items-center gap-2 flex-wrap">
                                            <KmpQuestLog
                                                externalOpenQuestId={openQuestIdFromHud}
                                                onClearExternalOpenQuestId={() => setOpenQuestIdFromHud(null)}
                                            />
                                            <KmpTurnCheatSheet />
                                            <KmpLevelUpFlow classes={classes} />
                                        </div>
                                    </div>
                                    <ExperienceBar />
                                </div>

                                <div className="bg-card p-4 rounded-2xl shadow-xs border border-border">
                                    <Tabs defaultValue="features" className="w-full space-y-4">
                                        <TabsList className="w-full grid grid-cols-3 bg-muted/60">
                                            <TabsTrigger value="features" className="text-xs">
                                                Features &amp; Choices
                                            </TabsTrigger>
                                            <TabsTrigger value="triggers" className="text-xs">
                                                Rules &amp; Triggers
                                            </TabsTrigger>
                                            <TabsTrigger value="bio" className="text-xs">
                                                Notes &amp; Bio
                                            </TabsTrigger>
                                        </TabsList>

                                        <TabsContent value="features" className="mt-0">
                                            <KmpFeaturesTab section="features" />
                                        </TabsContent>

                                        <TabsContent value="triggers" className="mt-0">
                                            <KmpFeaturesTab section="triggers" />
                                        </TabsContent>

                                        <TabsContent value="bio" className="mt-0">
                                            <BioTab />
                                        </TabsContent>
                                    </Tabs>
                                </div>
                            </div>
                        )}
                    </section>
                </div>
            </main>

            {/* Mobile & Tablet Fixed Bottom 4–5 Tab Thumb Navigation (<1024px) */}
            <nav
                aria-label="Mobile Character Sheet Navigation"
                className="lg:hidden fixed bottom-0 inset-x-0 z-40 bg-background/95 backdrop-blur-md border-t border-border shadow-[0_-4px_16px_rgba(0,0,0,0.08)] px-1.5 pt-1 pb-[max(0.35rem,env(safe-area-inset-bottom))]"
            >
                <div
                    className={cn(
                        "grid gap-1 max-w-lg mx-auto",
                        mobileTabs.length === 5 ? "grid-cols-5" : "grid-cols-4"
                    )}
                >
                    {mobileTabs.map((tab) => {
                        const Icon = tab.icon;
                        const isActive = activeTab === tab.id;
                        return (
                            <button
                                key={tab.id}
                                type="button"
                                onClick={() => setActiveTab(tab.id)}
                                className={cn(
                                    "relative flex flex-col items-center justify-center py-1.5 px-1 rounded-xl transition-all select-none",
                                    isActive
                                        ? "bg-indigo-600 text-white shadow-xs"
                                        : "text-muted-foreground hover:bg-muted"
                                )}
                            >
                                <div className="relative flex items-center justify-center">
                                    <Icon className="w-4 h-4" />
                                    {tab.badge !== undefined && (
                                        <span
                                            className={cn(
                                                "ml-1 text-[9px] font-mono font-bold px-1 rounded-full leading-tight",
                                                isActive ? "bg-indigo-800 text-indigo-100" : "bg-muted text-foreground"
                                            )}
                                        >
                                            {tab.badge}
                                        </span>
                                    )}
                                </div>
                                <span className="text-[10px] font-semibold mt-0.5 leading-none truncate max-w-full">
                                    {tab.label}
                                </span>
                            </button>
                        );
                    })}
                </div>
            </nav>

            {/* Floating Live Table Sync Toast */}
            {liveUpdateNotice && (
                <div className="fixed top-16 right-4 z-50 w-[min(92vw,340px)] animate-in slide-in-from-top-3 fade-in duration-200">
                    <div className="rounded-xl border border-emerald-500/40 bg-slate-950/95 text-slate-100 shadow-2xl p-3 flex items-start justify-between gap-2.5 backdrop-blur-md">
                        <div className="flex items-start gap-2 min-w-0">
                            <Sparkles className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
                            <div className="min-w-0">
                                <div className="text-[10px] font-bold uppercase tracking-wider text-emerald-400">
                                    Live Table Sync
                                </div>
                                <div className="text-xs font-bold text-white truncate">{liveUpdateNotice.title}</div>
                                {liveUpdateNotice.summary && (
                                    <div className="text-[11px] text-slate-300 mt-0.5 break-words">
                                        {liveUpdateNotice.summary}
                                    </div>
                                )}
                            </div>
                        </div>
                        <button
                            type="button"
                            onClick={dismissLiveUpdateNotice}
                            className="p-1 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 shrink-0"
                        >
                            <X className="w-3.5 h-3.5" />
                        </button>
                    </div>
                </div>
            )}

            {/* Sleek Floating Roll Result Toast with Direct Activity Log Drawer Trigger */}
            {toastRollOutcome && !composerOpen && (
                <div className="fixed bottom-20 lg:bottom-5 right-3 sm:right-5 left-3 sm:left-auto z-50 sm:w-full sm:max-w-sm animate-in fade-in slide-in-from-bottom-3 duration-200">
                    <div
                        className={cn(
                            "p-3.5 rounded-2xl border shadow-2xl backdrop-blur-md space-y-2.5",
                            toastRollOutcome.isCriticalHit
                                ? "bg-amber-950/95 border-amber-400 text-amber-100"
                                : toastRollOutcome.isCriticalFail
                                  ? "bg-red-950/95 border-red-500 text-red-100"
                                  : "bg-slate-950/95 border-slate-700 text-slate-100"
                        )}
                    >
                        <div className="flex items-start justify-between gap-3">
                            <div className="min-w-0 flex-1">
                                <div className="flex items-center gap-1.5 flex-wrap">
                                    <Zap className="w-3.5 h-3.5 text-amber-400 shrink-0" />
                                    <span className="font-semibold text-sm truncate">{toastRollOutcome.title}</span>
                                    {toastRollOutcome.isCriticalHit && (
                                        <Badge className="bg-amber-500 text-slate-950 font-black text-[9px] h-4 px-1.5">
                                            CRIT!
                                        </Badge>
                                    )}
                                    {toastRollOutcome.isCriticalFail && (
                                        <Badge className="bg-red-600 text-white font-black text-[9px] h-4 px-1.5">
                                            NAT 1!
                                        </Badge>
                                    )}
                                </div>
                                <div className="text-[11px] font-mono text-slate-300 mt-1 break-words">
                                    {toastRollOutcome.detailedFormula || toastRollOutcome.summary}
                                </div>
                            </div>

                            <div className="flex items-center gap-2 shrink-0">
                                <div className="text-right">
                                    <div className="text-[8px] uppercase text-slate-400 font-bold">
                                        {toastRollOutcome.totalTempHp > 0 && toastRollOutcome.totalD20Result == null
                                            ? "Temp HP"
                                            : toastRollOutcome.totalHealing > 0 && toastRollOutcome.totalD20Result == null
                                              ? "Healed"
                                              : toastRollOutcome.totalDamage > 0 &&
                                                  toastRollOutcome.totalD20Result == null
                                                ? "Damage"
                                                : "Total"}
                                    </div>
                                    <div
                                        className={cn(
                                            "text-2xl font-black font-mono leading-none tabular-nums",
                                            toastRollOutcome.totalTempHp > 0 && toastRollOutcome.totalD20Result == null
                                                ? "text-cyan-400"
                                                : toastRollOutcome.totalHealing > 0 &&
                                                    toastRollOutcome.totalD20Result == null
                                                  ? "text-emerald-400"
                                                  : "text-white"
                                        )}
                                    >
                                        {toastRollOutcome.totalD20Result ??
                                            (toastRollOutcome.totalTempHp > 0
                                                ? `+${toastRollOutcome.totalTempHp}`
                                                : toastRollOutcome.totalHealing > 0
                                                  ? `+${toastRollOutcome.totalHealing}`
                                                  : toastRollOutcome.totalDamage)}
                                    </div>
                                </div>
                                <button
                                    type="button"
                                    onClick={dismissToastRoll}
                                    className="p-1 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800"
                                >
                                    <X className="w-4 h-4" />
                                </button>
                            </div>
                        </div>

                        {toastRollOutcome.triggeredEffects && toastRollOutcome.triggeredEffects.length > 0 && (
                            <div className="space-y-1 pt-1.5 border-t border-slate-800/80">
                                {toastRollOutcome.triggeredEffects.slice(0, 2).map((eff: string, idx: number) => (
                                    <div
                                        key={idx}
                                        className="text-[10px] px-2 py-0.5 rounded bg-indigo-950/70 border border-indigo-500/30 text-indigo-200"
                                    >
                                        ⚡ {eff}
                                    </div>
                                ))}
                            </div>
                        )}

                        <div className="flex items-center justify-between gap-2 pt-1.5 border-t border-slate-800/80">
                            <div className="flex items-center gap-1.5">
                                {lastInstantRequest && (
                                    <Button
                                        size="sm"
                                        variant="outline"
                                        className="h-7 text-[11px] gap-1 bg-slate-900 border-slate-700 text-slate-200 hover:bg-slate-800"
                                        onClick={() => executeInstantRoll(lastInstantRequest)}
                                    >
                                        <RotateCcw className="w-3 h-3" />
                                        Again
                                    </Button>
                                )}
                                <Button
                                    size="sm"
                                    variant="ghost"
                                    className="h-7 px-2 text-[11px] gap-1 text-slate-300 hover:text-white hover:bg-slate-800"
                                    onClick={() => setActivityLogOpen(true)}
                                >
                                    Log
                                    <ArrowUpRight className="w-3 h-3" />
                                </Button>
                            </div>
                            {lastInstantRequest && (
                                <Button
                                    size="sm"
                                    className="h-7 text-[11px] gap-1 bg-indigo-600 hover:bg-indigo-500 text-white"
                                    onClick={() => openRollComposer(lastInstantRequest)}
                                >
                                    <Dices className="w-3 h-3" />
                                    Composer
                                </Button>
                            )}
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
}

interface KmpCharacterSheetProps {
    characterId: number;
}

export function KmpCharacterSheet({ characterId }: KmpCharacterSheetProps) {
    return (
        <KmpCharacterProvider characterId={characterId}>
            <KmpPageContent characterId={characterId} />
        </KmpCharacterProvider>
    );
}
