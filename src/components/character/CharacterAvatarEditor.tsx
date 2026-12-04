"use client";

import React, { useEffect, useRef, useState } from "react";
import { Camera, Upload, Trash2, ZoomIn, ZoomOut, RotateCcw, Link2, Check } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogHeader,
    DialogTitle,
    DialogTrigger
} from "@/components/ui/dialog";
import { cn } from "@/lib/utils";

interface CharacterAvatarEditorProps {
    characterName: string;
    imageUrl?: string | null;
    onSave: (nextImageUrl: string | null) => void;
    sizeClass?: string;
}

const PREVIEW_SIZE = 220;
const EXPORT_SIZE = 256;

export function CharacterAvatarEditor({
    characterName,
    imageUrl,
    onSave,
    sizeClass = "h-9 w-9 sm:h-11 sm:w-11"
}: CharacterAvatarEditorProps) {
    const fileInputRef = useRef<HTMLInputElement | null>(null);
    const canvasRef = useRef<HTMLCanvasElement | null>(null);
    const loadedImgRef = useRef<HTMLImageElement | null>(null);

    const [open, setOpen] = useState(false);
    const [sourceUrl, setSourceUrl] = useState<string>("");
    const [urlInput, setUrlInput] = useState<string>("");
    const [zoom, setZoom] = useState<number>(1);
    const [offset, setOffset] = useState<{ x: number; y: number }>({ x: 0, y: 0 });
    const [dragging, setDragging] = useState(false);
    const dragStartRef = useRef<{ x: number; y: number; origX: number; origY: number } | null>(null);
    const [imgReady, setImgReady] = useState(false);
    const [isCorsTainted, setIsCorsTainted] = useState(false);
    const [error, setError] = useState<string | null>(null);

    const resetEditor = (initialUrl?: string | null) => {
        const clean = initialUrl?.trim() || "";
        setSourceUrl(clean);
        setUrlInput(clean.startsWith("data:") ? "" : clean);
        setZoom(1);
        setOffset({ x: 0, y: 0 });
        setError(null);
        setIsCorsTainted(false);
        setImgReady(false);
    };

    useEffect(() => {
        if (!open) return;
        resetEditor(imageUrl);
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [open]);

    // Load image into an HTMLImageElement whenever sourceUrl changes
    useEffect(() => {
        if (!sourceUrl) {
            loadedImgRef.current = null;
            setImgReady(false);
            return;
        }
        let cancelled = false;
        setError(null);
        setImgReady(false);

        const loadWithCors = (withCors: boolean) => {
            const img = new Image();
            if (withCors && !sourceUrl.startsWith("data:")) {
                img.crossOrigin = "anonymous";
            }
            img.onload = () => {
                if (cancelled) return;
                loadedImgRef.current = img;
                setIsCorsTainted(!withCors && !sourceUrl.startsWith("data:"));
                setImgReady(true);
            };
            img.onerror = () => {
                if (cancelled) return;
                if (withCors && !sourceUrl.startsWith("data:")) {
                    // Retry without crossOrigin so preview still renders (falls back to saving direct URL)
                    loadWithCors(false);
                } else {
                    loadedImgRef.current = null;
                    setImgReady(false);
                    setError("Could not load that image. Try uploading a PNG, JPG, or WebP file directly.");
                }
            };
            img.src = sourceUrl;
        };

        loadWithCors(true);
        return () => {
            cancelled = true;
        };
    }, [sourceUrl]);

    // Redraw circular preview canvas whenever image, zoom, or offset changes
    useEffect(() => {
        const canvas = canvasRef.current;
        if (!canvas) return;
        const ctx = canvas.getContext("2d");
        if (!ctx) return;

        ctx.clearRect(0, 0, PREVIEW_SIZE, PREVIEW_SIZE);
        ctx.save();
        ctx.beginPath();
        ctx.arc(PREVIEW_SIZE / 2, PREVIEW_SIZE / 2, PREVIEW_SIZE / 2, 0, Math.PI * 2);
        ctx.closePath();
        ctx.clip();

        ctx.fillStyle = "#1e293b";
        ctx.fillRect(0, 0, PREVIEW_SIZE, PREVIEW_SIZE);

        const img = loadedImgRef.current;
        if (img && imgReady && img.naturalWidth > 0 && img.naturalHeight > 0) {
            const baseScale = Math.max(PREVIEW_SIZE / img.naturalWidth, PREVIEW_SIZE / img.naturalHeight);
            const scale = baseScale * zoom;
            const drawW = img.naturalWidth * scale;
            const drawH = img.naturalHeight * scale;
            const drawX = (PREVIEW_SIZE - drawW) / 2 + offset.x;
            const drawY = (PREVIEW_SIZE - drawH) / 2 + offset.y;
            ctx.drawImage(img, drawX, drawY, drawW, drawH);
        }
        ctx.restore();
    }, [imgReady, zoom, offset, sourceUrl]);

    const handleFileSelect = (file: File | undefined | null) => {
        if (!file) return;
        if (!file.type.startsWith("image/")) {
            setError("Please choose an image file (PNG, JPG, WebP, or GIF).");
            return;
        }
        if (file.size > 12 * 1024 * 1024) {
            setError("Image is larger than 12 MB. Please choose a smaller image.");
            return;
        }
        const reader = new FileReader();
        reader.onload = () => {
            const dataUrl = typeof reader.result === "string" ? reader.result : "";
            setSourceUrl(dataUrl);
            setUrlInput("");
            setZoom(1);
            setOffset({ x: 0, y: 0 });
        };
        reader.readAsDataURL(file);
    };

    const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
        if (!imgReady) return;
        e.currentTarget.setPointerCapture(e.pointerId);
        setDragging(true);
        dragStartRef.current = {
            x: e.clientX,
            y: e.clientY,
            origX: offset.x,
            origY: offset.y
        };
    };

    const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
        if (!dragging || !dragStartRef.current) return;
        const dx = e.clientX - dragStartRef.current.x;
        const dy = e.clientY - dragStartRef.current.y;
        setOffset({
            x: dragStartRef.current.origX + dx,
            y: dragStartRef.current.origY + dy
        });
    };

    const handlePointerUp = () => {
        setDragging(false);
        dragStartRef.current = null;
    };

    const handleSave = () => {
        const img = loadedImgRef.current;
        if (!sourceUrl || !img || !imgReady) {
            onSave(null);
            setOpen(false);
            return;
        }

        if (isCorsTainted && !sourceUrl.startsWith("data:")) {
            // Remote URL blocked canvas readback; save direct URL so it still renders everywhere
            onSave(sourceUrl);
            setOpen(false);
            return;
        }

        try {
            const outCanvas = document.createElement("canvas");
            outCanvas.width = EXPORT_SIZE;
            outCanvas.height = EXPORT_SIZE;
            const ctx = outCanvas.getContext("2d");
            if (!ctx) throw new Error("Canvas unsupported");

            const ratio = EXPORT_SIZE / PREVIEW_SIZE;
            const baseScale = Math.max(EXPORT_SIZE / img.naturalWidth, EXPORT_SIZE / img.naturalHeight);
            const scale = baseScale * zoom;
            const drawW = img.naturalWidth * scale;
            const drawH = img.naturalHeight * scale;
            const drawX = (EXPORT_SIZE - drawW) / 2 + offset.x * ratio;
            const drawY = (EXPORT_SIZE - drawH) / 2 + offset.y * ratio;

            ctx.fillStyle = "#0f172a";
            ctx.fillRect(0, 0, EXPORT_SIZE, EXPORT_SIZE);
            ctx.drawImage(img, drawX, drawY, drawW, drawH);

            // Prefer compact WebP (~12–25 KB), fall back to JPEG if browser lacks WebP encoder
            let dataUrl = outCanvas.toDataURL("image/webp", 0.85);
            if (!dataUrl.startsWith("data:image/webp")) {
                dataUrl = outCanvas.toDataURL("image/jpeg", 0.85);
            }
            onSave(dataUrl);
            setOpen(false);
        } catch {
            // Fallback to original URL if canvas export failed
            onSave(sourceUrl);
            setOpen(false);
        }
    };

    const initial = characterName?.trim()?.charAt(0)?.toUpperCase() || "?";

    return (
        <Dialog open={open} onOpenChange={setOpen}>
            <DialogTrigger asChild>
                <button
                    type="button"
                    title="Change Character Icon (used on Sheet, Roster, PDF & Battle Map Token)"
                    className={cn(
                        "relative rounded-full overflow-hidden border-2 border-indigo-500/40 hover:border-indigo-500 bg-indigo-500/10 flex items-center justify-center shrink-0 group transition-all shadow-sm cursor-pointer",
                        sizeClass
                    )}
                >
                    {imageUrl ? (
                        // eslint-disable-next-line @next/next/no-img-element
                        <img
                            src={imageUrl}
                            alt={`${characterName} icon`}
                            className="w-full h-full object-cover"
                        />
                    ) : (
                        <span className="font-black text-sm sm:text-base text-indigo-600 dark:text-indigo-300">
                            {initial}
                        </span>
                    )}
                    <span className="absolute inset-0 bg-slate-950/55 opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center text-white">
                        <Camera className="w-4 h-4" />
                    </span>
                </button>
            </DialogTrigger>

            <DialogContent className="sm:max-w-[440px] w-[95vw]">
                <DialogHeader>
                    <DialogTitle className="flex items-center gap-2">
                        <Camera className="w-4 h-4 text-indigo-500" />
                        Character Icon &amp; Map Token
                    </DialogTitle>
                    <DialogDescription className="text-xs">
                        Upload any portrait image, drag to center the face, and zoom to craft a crisp circular icon for your sheet, roster, PDF, and live Battle Map token.
                    </DialogDescription>
                </DialogHeader>

                <div className="space-y-4 py-1">
                    {/* Circular Cropper Preview */}
                    <div className="flex flex-col items-center gap-3">
                        <div
                            onDragOver={(e) => e.preventDefault()}
                            onDrop={(e) => {
                                e.preventDefault();
                                handleFileSelect(e.dataTransfer.files?.[0]);
                            }}
                            className="relative rounded-full p-1 bg-gradient-to-br from-indigo-500 via-purple-500 to-amber-400 shadow-lg"
                        >
                            <div className="relative rounded-full overflow-hidden bg-slate-900" style={{ width: PREVIEW_SIZE, height: PREVIEW_SIZE }}>
                                {sourceUrl ? (
                                    <canvas
                                        ref={canvasRef}
                                        width={PREVIEW_SIZE}
                                        height={PREVIEW_SIZE}
                                        onPointerDown={handlePointerDown}
                                        onPointerMove={handlePointerMove}
                                        onPointerUp={handlePointerUp}
                                        onPointerCancel={handlePointerUp}
                                        className={cn(
                                            "touch-none select-none block",
                                            dragging ? "cursor-grabbing" : "cursor-grab"
                                        )}
                                    />
                                ) : (
                                    <button
                                        type="button"
                                        onClick={() => fileInputRef.current?.click()}
                                        className="w-full h-full flex flex-col items-center justify-center gap-2 text-slate-400 hover:text-white transition-colors p-4 text-center"
                                    >
                                        <Upload className="w-8 h-8 text-indigo-400" />
                                        <span className="text-xs font-semibold">Click or drop image here</span>
                                        <span className="text-[10px] text-slate-500">PNG, JPG, WebP</span>
                                    </button>
                                )}
                            </div>
                        </div>

                        {/* Zoom & Reset Controls */}
                        {imgReady && (
                            <div className="w-full flex items-center gap-2 px-1">
                                <ZoomOut className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                                <input
                                    type="range"
                                    min={1}
                                    max={3}
                                    step={0.05}
                                    value={zoom}
                                    onChange={(e) => setZoom(parseFloat(e.target.value))}
                                    className="flex-1 accent-indigo-600 cursor-pointer"
                                />
                                <ZoomIn className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                                <Button
                                    type="button"
                                    variant="ghost"
                                    size="sm"
                                    className="h-7 px-2 text-[11px] gap-1"
                                    onClick={() => {
                                        setZoom(1);
                                        setOffset({ x: 0, y: 0 });
                                    }}
                                    title="Reset framing"
                                >
                                    <RotateCcw className="w-3 h-3" />
                                    Reset
                                </Button>
                            </div>
                        )}
                    </div>

                    {/* Upload Button + URL Input */}
                    <div className="space-y-2">
                        <input
                            ref={fileInputRef}
                            type="file"
                            accept="image/*"
                            onChange={(e) => {
                                handleFileSelect(e.target.files?.[0]);
                                e.target.value = "";
                            }}
                            className="hidden"
                        />
                        <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            className="w-full gap-2 text-xs font-semibold"
                            onClick={() => fileInputRef.current?.click()}
                        >
                            <Upload className="w-3.5 h-3.5 text-indigo-500" />
                            {sourceUrl ? "Choose Different Image..." : "Upload Portrait Image..."}
                        </Button>

                        <div className="space-y-1">
                            <Label className="text-[11px] text-slate-500 flex items-center gap-1">
                                <Link2 className="w-3 h-3" /> Or paste an image URL
                            </Label>
                            <div className="flex gap-1.5">
                                <Input
                                    value={urlInput}
                                    onChange={(e) => setUrlInput(e.target.value)}
                                    placeholder="https://example.com/portrait.png"
                                    className="h-8 text-xs"
                                    onKeyDown={(e) => {
                                        if (e.key === "Enter" && urlInput.trim()) {
                                            setSourceUrl(urlInput.trim());
                                            setZoom(1);
                                            setOffset({ x: 0, y: 0 });
                                        }
                                    }}
                                />
                                <Button
                                    type="button"
                                    variant="secondary"
                                    size="sm"
                                    className="h-8 text-xs px-3"
                                    disabled={!urlInput.trim()}
                                    onClick={() => {
                                        setSourceUrl(urlInput.trim());
                                        setZoom(1);
                                        setOffset({ x: 0, y: 0 });
                                    }}
                                >
                                    Load
                                </Button>
                            </div>
                        </div>
                    </div>

                    {error && (
                        <p className="text-xs text-red-600 dark:text-red-400 bg-red-50 dark:bg-red-950/30 border border-red-200 dark:border-red-800 rounded-md px-2.5 py-1.5">
                            {error}
                        </p>
                    )}

                    {/* Action Buttons */}
                    <div className="flex items-center justify-between gap-2 pt-1">
                        {imageUrl ? (
                            <Button
                                type="button"
                                variant="ghost"
                                size="sm"
                                className="text-xs text-red-600 hover:text-red-700 hover:bg-red-50 dark:hover:bg-red-950/30 gap-1"
                                onClick={() => {
                                    onSave(null);
                                    setOpen(false);
                                }}
                            >
                                <Trash2 className="w-3.5 h-3.5" />
                                Remove Icon
                            </Button>
                        ) : (
                            <div />
                        )}
                        <Button
                            type="button"
                            size="sm"
                            disabled={!imgReady}
                            onClick={handleSave}
                            className="gap-1.5 text-xs bg-indigo-600 hover:bg-indigo-500 text-white font-bold px-4"
                        >
                            <Check className="w-3.5 h-3.5" />
                            Save Character Icon
                        </Button>
                    </div>
                </div>
            </DialogContent>
        </Dialog>
    );
}
