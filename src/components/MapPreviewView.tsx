import React, { useEffect, useMemo, useState } from 'react';
import {
  Check,
  Compass,
  Copy,
  Grid2x2,
  MapPin,
  Minus,
  Plus,
  Search,
  Trash2,
  X,
} from 'lucide-react';
import {
  CoordFormat,
  DIMENSION_META,
  DimensionId,
  RESOURCE_PACK_META,
  ResourcePackTheme,
  StructureCategory,
  WORLD_STRUCTURES,
  WorldStructure,
  XAERO_COLORS,
  XaeroWaypoint,
  filterStructures,
  formatCoordinates,
  getXaeroColorHex,
  horizontalDistance,
} from '../data/worldStructures';
import { StructureMapCanvas } from './StructureMapCanvas';
import { XaeroMinimapHud } from './XaeroMinimapHud';
import { VanillaStructureSprite } from './VanillaSprites';

interface MapPreviewViewProps {
  dimension: DimensionId;
  onDimensionChange: (dim: DimensionId) => void;
  theme: ResourcePackTheme;
  onThemeChange: (theme: ResourcePackTheme) => void;
  coordFormat: CoordFormat;
  onCoordFormatChange: (fmt: CoordFormat) => void;
  waypoints: XaeroWaypoint[];
  onAddWaypoint: (structure: WorldStructure, colorIndex: number, temporary: boolean) => void;
  onRemoveWaypointByStructureId: (structureId: string) => void;
  defaultKey: string;
  requireShift: boolean;
  keybindLabel: string;
}

const CATEGORY_OPTIONS_BY_DIM: Record<
  DimensionId,
  { value: StructureCategory | 'all'; label: string }[]
> = {
  overworld: [
    { value: 'all', label: 'All' },
    { value: 'settlement', label: 'Settlements' },
    { value: 'dungeon', label: 'Dungeons' },
    { value: 'monument', label: 'Monuments' },
    { value: 'ruin', label: 'Ruins' },
  ],
  the_nether: [
    { value: 'all', label: 'All' },
    { value: 'nether', label: 'Fortress & Bastion' },
    { value: 'ruin', label: 'Ruins & Fossils' },
  ],
  the_end: [
    { value: 'all', label: 'All' },
    { value: 'end', label: 'End Cities' },
  ],
};

export const MapPreviewView: React.FC<MapPreviewViewProps> = ({
  dimension,
  onDimensionChange,
  theme,
  onThemeChange,
  coordFormat,
  onCoordFormatChange,
  waypoints,
  onAddWaypoint,
  onRemoveWaypointByStructureId,
  defaultKey,
  requireShift,
  keybindLabel,
}) => {
  const [mapOpen, setMapOpen] = useState(true);
  const [searchQuery, setSearchQuery] = useState('');
  const [category, setCategory] = useState<StructureCategory | 'all'>('all');
  const [selectedId, setSelectedId] = useState<string | null>('ov-trial-chambers');
  const [showChunkGrid, setShowChunkGrid] = useState(true);
  const [zoom, setZoom] = useState(0.48);
  const [pan, setPan] = useState({ x: 0, z: 0 });
  const [cursorBlock, setCursorBlock] = useState<{ x: number; z: number } | null>(null);
  const [copiedText, setCopiedText] = useState<string | null>(null);
  const [lootedIds, setLootedIds] = useState<Set<string>>(() => new Set(['ov-desert-pyramid']));
  const [hideLooted, setHideLooted] = useState(false);
  const [lootSyncNotice, setLootSyncNotice] = useState<string | null>(null);
  const [wpTemporary, setWpTemporary] = useState(false);
  const [wpColorOverride, setWpColorOverride] = useState<number | null>(null);

  const dimMeta = DIMENSION_META[dimension];
  const packMeta = RESOURCE_PACK_META[theme];
  const player = dimMeta.defaultPlayer;

  const visibleStructures = useMemo(() => {
    const filtered = filterStructures(WORLD_STRUCTURES, dimension, searchQuery, category).filter(
      (s) => !hideLooted || !lootedIds.has(s.id)
    );
    return filtered.sort(
      (a, b) => horizontalDistance(player, a) - horizontalDistance(player, b)
    );
  }, [dimension, searchQuery, category, player, hideLooted, lootedIds]);

  const selectedStructure = useMemo(
    () =>
      visibleStructures.find((s) => s.id === selectedId) ??
      WORLD_STRUCTURES.find((s) => s.id === selectedId && s.dimension === dimension) ??
      null,
    [visibleStructures, selectedId, dimension]
  );

  const existingWaypoint = useMemo(
    () =>
      selectedStructure
        ? waypoints.find((w) => w.structureId === selectedStructure.id) ?? null
        : null,
    [selectedStructure, waypoints]
  );

  // Dynamic keybind toggle synced with Mod Config (default Shift + M)
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      const isTyping =
        target &&
        (target.tagName === 'INPUT' ||
          target.tagName === 'TEXTAREA' ||
          target.tagName === 'SELECT');
      if (isTyping) return;

      const keyMatch = e.key.toLowerCase() === defaultKey.toLowerCase();
      const modMatch = requireShift ? e.shiftKey : !e.shiftKey;
      if (keyMatch && modMatch) {
        e.preventDefault();
        setMapOpen((prev) => !prev);
      } else if (e.key === 'Escape' && mapOpen) {
        setMapOpen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [mapOpen, defaultKey, requireShift]);

  const handleDimensionSwitch = (nextDim: DimensionId) => {
    onDimensionChange(nextDim);
    setCategory('all');
    setPan({ x: 0, z: 0 });
    const first = WORLD_STRUCTURES.find((s) => s.dimension === nextDim);
    setSelectedId(first ? first.id : null);
    setWpColorOverride(null);
    setCopiedText(null);
  };

  const handleSelectStructure = (structure: WorldStructure | null, panToTarget = false) => {
    setSelectedId(structure ? structure.id : null);
    setWpColorOverride(structure ? structure.colorIndex : null);
    setCopiedText(null);
    if (structure && panToTarget) {
      setPan({
        x: Math.round(-(structure.x - player.x) * zoom),
        z: Math.round(-(structure.z - player.z) * zoom),
      });
    }
  };

  const handleCopyCoords = async () => {
    if (!selectedStructure) return;
    const formatted = formatCoordinates(selectedStructure, coordFormat);
    try {
      await navigator.clipboard.writeText(formatted);
    } catch {
      // Clipboard may be restricted in headless contexts; still reflect copied string in UI
    }
    setCopiedText(formatted);
  };

  const handleCreateWaypoint = () => {
    if (!selectedStructure) return;
    const chosenColor = wpColorOverride ?? selectedStructure.colorIndex;
    onAddWaypoint(selectedStructure, chosenColor, wpTemporary);
  };

  const handleToggleLooted = () => {
    if (!selectedStructure) return;
    const next = new Set(lootedIds);
    const nowLooted = !next.has(selectedStructure.id);
    if (nowLooted) {
      next.add(selectedStructure.id);
    } else {
      next.delete(selectedStructure.id);
    }
    setLootedIds(next);
    setLootSyncNotice(
      nowLooted
        ? `[SA] Looted ${selectedStructure.name} (${selectedStructure.x}, ${selectedStructure.z}) — synced to server mod users`
        : `[SA] Unmarked ${selectedStructure.name} (${selectedStructure.x}, ${selectedStructure.z}) — synced to server`
    );
  };

  const panelClass =
    theme === 'vanilla'
      ? 'mc-panel-vanilla'
      : theme === 'dark_default'
      ? 'mc-panel-dark-default'
      : 'mc-panel-dark-tweaks';

  const btnClass =
    theme === 'vanilla'
      ? 'mc-btn-vanilla'
      : theme === 'dark_default'
      ? 'mc-btn-dark-default'
      : 'mc-btn-dark-tweaks';

  const inputClass =
    theme === 'vanilla'
      ? 'bg-[#000000] text-white border-2 border-[#A0A0A0] placeholder:text-[#888888]'
      : 'bg-[#0C0E12] text-[#E4E7EC] border-2 border-[#4B5260] placeholder:text-[#747C8C]';

  const subSurfaceClass =
    theme === 'vanilla'
      ? 'bg-[#B4B4B4] border border-[#7A7A7A]'
      : theme === 'dark_default'
      ? 'bg-[#212121] border border-[#3C3C3C]'
      : 'bg-[#171A1F] border border-[#2D323B]';

  const slotClass =
    theme === 'vanilla'
      ? 'mc-slot-vanilla'
      : theme === 'dark_default'
      ? 'mc-slot-dark-default'
      : 'mc-slot-dark-tweaks';

  const activeColorIdx = wpColorOverride ?? selectedStructure?.colorIndex ?? 10;

  return (
    <div className="space-y-5">
      {/* Control Strip: Resource Pack Theme + Dimension + Keybind trigger */}
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-[#252A33] pb-4">
        <div className="flex flex-wrap items-center gap-5">
          <div>
            <div className="text-xs font-medium text-[#8F98A8] mb-1.5">
              Resource Pack Preview
            </div>
            <div
              role="group"
              aria-label="Resource pack theme"
              className="inline-flex items-center gap-1 p-1 bg-[#181B21] border border-[#262C36] rounded-lg"
            >
              {(['vanilla', 'dark_default', 'dark_tweaks'] as ResourcePackTheme[]).map(
                (t) => (
                  <button
                    key={t}
                    type="button"
                    onClick={() => onThemeChange(t)}
                    className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 ${
                      theme === t
                        ? 'bg-[#2B3340] text-white'
                        : 'text-[#9AA3B2] hover:text-white'
                    }`}
                  >
                    {RESOURCE_PACK_META[t].label}
                  </button>
                )
              )}
            </div>
          </div>

          <div>
            <div className="text-xs font-medium text-[#8F98A8] mb-1.5">
              Dimension
            </div>
            <div
              role="group"
              aria-label="Minecraft dimension"
              className="inline-flex items-center gap-1 p-1 bg-[#181B21] border border-[#262C36] rounded-lg"
            >
              {(['overworld', 'the_nether', 'the_end'] as DimensionId[]).map(
                (dim) => (
                  <button
                    key={dim}
                    type="button"
                    onClick={() => handleDimensionSwitch(dim)}
                    className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 ${
                      dimension === dim
                        ? 'bg-[#3B9A62] text-white'
                        : 'text-[#9AA3B2] hover:text-white'
                    }`}
                  >
                    {DIMENSION_META[dim].label}
                  </button>
                )
              )}
            </div>
          </div>
        </div>

        <div className="flex items-center gap-4 shrink-0">
          <div className="hidden 2xl:flex items-center gap-2 text-xs text-[#8F98A8] font-mono tabular-nums whitespace-nowrap">
            <span>Luma {packMeta.detectedLuma.toFixed(2)}</span>
            <span aria-hidden="true">·</span>
            <span>Ink {packMeta.inkHex}</span>
          </div>
          <button
            type="button"
            onClick={() => setMapOpen((prev) => !prev)}
            className="px-3.5 py-2 text-xs font-medium rounded-lg border border-[#303744] bg-[#1A1F27] text-[#E8ECF2] hover:bg-[#232934] transition-colors whitespace-nowrap shrink-0"
          >
            {mapOpen
              ? `Close Map (${keybindLabel})`
              : `Open Structure Map (${keybindLabel})`}
          </button>
        </div>
      </div>

      {/* Main In-Game Viewport Simulation */}
      <div className="relative rounded-xl border border-[#252A33] bg-[#0B0D11] p-4 lg:p-6 overflow-hidden">
        {/* Subtle world backdrop tint behind the Minecraft Screen overlay */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 opacity-40"
          style={{
            background:
              dimension === 'overworld'
                ? 'radial-gradient(circle at 20% 20%, #243C29 0%, #0C1116 65%)'
                : dimension === 'the_nether'
                ? 'radial-gradient(circle at 20% 20%, #441919 0%, #100B0C 65%)'
                : 'radial-gradient(circle at 20% 20%, #2B1F42 0%, #0C0A12 65%)',
          }}
        />

        <div className="relative z-10 flex flex-col xl:flex-row items-start gap-5">
          {/* Primary Vanilla / Dark-Mode Minecraft Screen Container */}
          {mapOpen ? (
            <div
              data-testid="minecraft-structure-screen"
              data-theme={theme}
              className={`flex-1 w-full p-4 ${panelClass} transition-colors duration-150`}
            >
              {/* Minecraft Screen Header Bar */}
              <div className="flex flex-wrap items-center justify-between gap-3 mb-3">
                <div className="flex items-center gap-3 min-w-0">
                  <h2
                    className="text-base font-bold tracking-tight font-mono"
                    style={{ color: packMeta.inkHex }}
                  >
                    Structure Atlas — {dimMeta.label}
                  </h2>
                  <span
                    className="text-xs font-mono tabular-nums"
                    style={{ color: packMeta.mutedInkHex }}
                  >
                    {visibleStructures.length} structures
                  </span>
                </div>

                <div className="flex items-center gap-2">
                  <div className="relative">
                    <Search
                      className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-[#9AA3B2] pointer-events-none"
                      aria-hidden="true"
                    />
                    <input
                      type="text"
                      value={searchQuery}
                      onChange={(e) => setSearchQuery(e.target.value)}
                      placeholder="Filter structures..."
                      aria-label="Filter structures by name or biome"
                      className={`pl-8 pr-2.5 py-1 text-xs font-mono w-48 focus:outline-none ${inputClass}`}
                    />
                  </div>
                  <button
                    type="button"
                    aria-label="Close Structure Map"
                    onClick={() => setMapOpen(false)}
                    className={`w-7 h-7 flex items-center justify-center ${btnClass}`}
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>

              {/* Category Filter Strip inside Minecraft Screen */}
              <div className="flex flex-wrap items-center justify-between gap-2 mb-3">
                <div className="flex flex-wrap items-center gap-1.5">
                  {CATEGORY_OPTIONS_BY_DIM[dimension].map((opt) => {
                    const active = category === opt.value;
                    return (
                      <button
                        key={opt.value}
                        type="button"
                        onClick={() => setCategory(opt.value)}
                        className={`px-2.5 py-1 text-[11px] font-mono font-medium transition-colors whitespace-nowrap shrink-0 ${btnClass} ${
                          active ? 'ring-2 ring-[#FFFFA0]' : 'opacity-90'
                        }`}
                      >
                        {opt.label}
                      </button>
                    );
                  })}
                </div>

                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    aria-label="Hide looted structures"
                    aria-pressed={hideLooted}
                    onClick={() => setHideLooted((v) => !v)}
                    className={`px-2 py-1 text-[11px] font-mono inline-flex items-center gap-1 ${btnClass} ${
                      hideLooted ? 'ring-2 ring-[#FFFFA0]' : ''
                    }`}
                  >
                    <Check className="w-3 h-3" />
                    {hideLooted ? 'Hiding Looted' : 'Hide Looted'}
                  </button>
                  <button
                    type="button"
                    aria-label="Toggle chunk grid"
                    aria-pressed={showChunkGrid}
                    onClick={() => setShowChunkGrid((v) => !v)}
                    className={`px-2 py-1 text-[11px] font-mono inline-flex items-center gap-1 ${btnClass}`}
                  >
                    <Grid2x2 className="w-3 h-3" />
                    Grid
                  </button>
                  <button
                    type="button"
                    aria-label="Zoom out map"
                    onClick={() => setZoom((z) => Math.max(0.05, Number((z * 0.72).toFixed(3))))}
                    className={`w-7 h-7 flex items-center justify-center ${btnClass}`}
                  >
                    <Minus className="w-3.5 h-3.5" />
                  </button>
                  <button
                    type="button"
                    aria-label="Zoom in map"
                    onClick={() => setZoom((z) => Math.min(1.5, Number((z * 1.38).toFixed(3))))}
                    className={`w-7 h-7 flex items-center justify-center ${btnClass}`}
                  >
                    <Plus className="w-3.5 h-3.5" />
                  </button>
                  <button
                    type="button"
                    aria-label="Recenter map on player"
                    onClick={() => {
                      setPan({ x: 0, z: 0 });
                      setZoom(0.5);
                    }}
                    className={`px-2.5 py-1 text-[11px] font-mono inline-flex items-center gap-1 ${btnClass}`}
                  >
                    <Compass className="w-3 h-3" />
                    Center
                  </button>
                </div>
              </div>

              {/* Split: Map Viewport + Click-to-Act Inspector / Nearby List */}
              <div className="grid grid-cols-1 lg:grid-cols-12 gap-3.5 items-stretch">
                <div className="lg:col-span-8 flex flex-col">
                  <StructureMapCanvas
                    dimension={dimension}
                    theme={theme}
                    player={player}
                    structures={visibleStructures}
                    waypoints={waypoints}
                    selectedId={selectedId}
                    lootedIds={lootedIds}
                    onSelectStructure={handleSelectStructure}
                    showChunkGrid={showChunkGrid}
                    zoom={zoom}
                    pan={pan}
                    onZoomChange={setZoom}
                    onPanChange={setPan}
                    onCursorBlockChange={setCursorBlock}
                  />

                  {/* Bottom coordinate bar */}
                  <div
                    className="mt-2 flex flex-wrap items-center justify-between gap-2 text-[11px] font-mono tabular-nums"
                    style={{ color: packMeta.mutedInkHex }}
                  >
                    <span>
                      Cursor:{' '}
                      {cursorBlock
                        ? `X ${cursorBlock.x}, Z ${cursorBlock.z}`
                        : `Player X ${player.x}, Y ${player.y}, Z ${player.z}`}
                    </span>
                    <span>
                      Drag to pan · Scroll to zoom · Click any pin to act
                    </span>
                  </div>
                </div>

                {/* Right Vanilla Inspector & Nearby Structures */}
                <div className="lg:col-span-4 flex flex-col gap-3">
                  {/* Selected Structure Action Panel */}
                  <div
                    data-testid="structure-action-panel"
                    className={`p-3 ${subSurfaceClass}`}
                  >
                    {selectedStructure ? (
                      <div className="space-y-3">
                        <div className="flex items-start justify-between gap-2">
                          <div className="min-w-0">
                            <div
                              className="text-sm font-bold font-mono leading-tight"
                              style={{ color: packMeta.inkHex }}
                            >
                              {selectedStructure.name}
                            </div>
                            <div
                              className="text-[11px] font-mono mt-0.5 truncate"
                              style={{ color: packMeta.mutedInkHex }}
                              title={selectedStructure.vanillaAsset}
                            >
                              {selectedStructure.vanillaAsset.replace('minecraft:textures/', 'minecraft:')}
                            </div>
                          </div>
                          <span
                            title={`Vanilla ${selectedStructure.vanillaAssetKind === 'map_decoration' ? 'map decoration' : 'item'} sprite`}
                            className={`w-8 h-8 flex items-center justify-center shrink-0 ${slotClass}`}
                          >
                            <VanillaStructureSprite icon={selectedStructure.vanillaIconId} size={20} />
                          </span>
                        </div>

                        <div
                          className="grid grid-cols-2 gap-2 text-xs font-mono tabular-nums py-2 border-y"
                          style={{
                            borderColor:
                              theme === 'vanilla' ? '#8A8A8A' : '#353B45',
                            color: packMeta.inkHex,
                          }}
                        >
                          <div>
                            <div
                              className="text-[10px]"
                              style={{ color: packMeta.mutedInkHex }}
                            >
                              Coordinates
                            </div>
                            <div className="font-semibold">
                              {selectedStructure.x}, {selectedStructure.y},{' '}
                              {selectedStructure.z}
                            </div>
                          </div>
                          <div>
                            <div
                              className="text-[10px]"
                              style={{ color: packMeta.mutedInkHex }}
                            >
                              Distance
                            </div>
                            <div className="font-semibold">
                              {horizontalDistance(player, selectedStructure)} blocks
                            </div>
                          </div>
                        </div>

                        {/* Copy Format selector */}
                        <div className="space-y-1.5">
                          <label
                            htmlFor="copy-format-select"
                            className="block text-[11px] font-mono"
                            style={{ color: packMeta.mutedInkHex }}
                          >
                            Copy format
                          </label>
                          <select
                            id="copy-format-select"
                            value={coordFormat}
                            onChange={(e) =>
                              onCoordFormatChange(e.target.value as CoordFormat)
                            }
                            className={`w-full px-2 py-1 text-xs font-mono ${inputClass}`}
                          >
                            <option value="xyz">Raw X Y Z</option>
                            <option value="tp">/tp @s X Y Z</option>
                            <option value="xaero">Xaero chat share line</option>
                          </select>
                        </div>

                        {/* Xaero Waypoint Color + Temporary Toggle */}
                        <div className="space-y-1.5">
                          <div className="flex items-center justify-between">
                            <span
                              className="text-[11px] font-mono"
                              style={{ color: packMeta.mutedInkHex }}
                            >
                              Xaero waypoint color
                            </span>
                            <label
                              className="inline-flex items-center gap-1.5 text-[11px] font-mono cursor-pointer"
                              style={{ color: packMeta.inkHex }}
                            >
                              <input
                                type="checkbox"
                                checked={wpTemporary}
                                onChange={(e) => setWpTemporary(e.target.checked)}
                                className="accent-[#3B9A62]"
                              />
                              Temporary
                            </label>
                          </div>
                          <div className="flex flex-wrap gap-1">
                            {[10, 11, 6, 14, 12, 13, 5, 9].map((idx) => {
                              const c = XAERO_COLORS.find((x) => x.index === idx)!;
                              return (
                                <button
                                  key={idx}
                                  type="button"
                                  aria-label={`Waypoint color ${c.name}`}
                                  onClick={() => setWpColorOverride(idx)}
                                  style={{ backgroundColor: c.hex }}
                                  className={`w-5 h-5 border border-black ${
                                    activeColorIdx === idx
                                      ? 'ring-2 ring-[#FFFFA0] scale-110'
                                      : 'opacity-85 hover:opacity-100'
                                  }`}
                                />
                              );
                            })}
                          </div>
                        </div>

                        {/* Primary Minecraft Action Buttons */}
                        <div className="flex flex-col gap-2 pt-1">
                          <button
                            type="button"
                            onClick={handleCopyCoords}
                            className={`w-full py-2 px-3 text-xs font-mono font-semibold inline-flex items-center justify-center gap-2 ${btnClass}`}
                          >
                            {copiedText ? (
                              <>
                                <Check className="w-3.5 h-3.5" />
                                Copied: {copiedText}
                              </>
                            ) : (
                              <>
                                <Copy className="w-3.5 h-3.5" />
                                Copy Coordinates
                              </>
                            )}
                          </button>

                          {existingWaypoint ? (
                            <button
                              type="button"
                              onClick={() =>
                                onRemoveWaypointByStructureId(selectedStructure.id)
                              }
                              className={`w-full py-2 px-3 text-xs font-mono font-semibold inline-flex items-center justify-center gap-2 ${btnClass}`}
                            >
                              <Trash2 className="w-3.5 h-3.5" />
                              Remove Xaero Waypoint
                            </button>
                          ) : (
                            <button
                              type="button"
                              onClick={handleCreateWaypoint}
                              className={`w-full py-2 px-3 text-xs font-mono font-semibold inline-flex items-center justify-center gap-2 ${btnClass}`}
                            >
                              <MapPin className="w-3.5 h-3.5" />
                              Set Xaero Waypoint
                            </button>
                          )}

                          <button
                            type="button"
                            onClick={handleToggleLooted}
                            className={`w-full py-2 px-3 text-xs font-mono font-semibold inline-flex items-center justify-center gap-2 ${btnClass}`}
                          >
                            <Check className="w-3.5 h-3.5" />
                            {lootedIds.has(selectedStructure.id)
                              ? 'Unmark Looted (Sync)'
                              : 'Mark as Looted (Sync)'}
                          </button>

                          {lootSyncNotice && (
                            <div
                              className="text-[10px] font-mono leading-snug px-2 py-1 border border-[#22C55E]/40 bg-[#052E16]/40 text-[#86EFAC]"
                            >
                              {lootSyncNotice}
                            </div>
                          )}
                        </div>
                      </div>
                    ) : (
                      <div
                        className="py-6 text-center text-xs font-mono"
                        style={{ color: packMeta.mutedInkHex }}
                      >
                        Click any structure marker on the map or choose one below to copy coordinates or set a Xaero waypoint.
                      </div>
                    )}
                  </div>

                  {/* Nearby Structures Scrollable List */}
                  <div className={`flex-1 p-2.5 flex flex-col min-h-[170px] ${subSurfaceClass}`}>
                    <div
                      className="text-[11px] font-mono font-semibold mb-2"
                      style={{ color: packMeta.inkHex }}
                    >
                      Nearby in {dimMeta.label}
                    </div>
                    <div className="overflow-y-auto max-h-[185px] space-y-1 pr-1">
                      {visibleStructures.length === 0 ? (
                        <div
                          className="py-4 text-center text-xs font-mono"
                          style={{ color: packMeta.mutedInkHex }}
                        >
                          No structures match "{searchQuery}".
                        </div>
                      ) : (
                        visibleStructures.map((s) => {
                          const hasWp = waypoints.some((w) => w.structureId === s.id);
                          const isSel = s.id === selectedId;
                          return (
                            <button
                              key={s.id}
                              type="button"
                              onClick={() => handleSelectStructure(s, true)}
                              className={`w-full flex items-center justify-between gap-2 px-2 py-1.5 text-left text-xs font-mono transition-colors ${
                                isSel
                                  ? theme === 'vanilla'
                                    ? 'bg-[#6B7BA6] text-[#FFFFA0]'
                                    : 'bg-[#36445C] text-[#FFFFA0]'
                                  : theme === 'vanilla'
                                  ? 'hover:bg-[#A1A1A1] text-[#2C2C2C]'
                                  : 'hover:bg-[#2A2F38] text-[#DCE1EA]'
                              }`}
                            >
                              <span className="truncate flex items-center gap-2">
                                <VanillaStructureSprite icon={s.vanillaIconId} size={15} />
                                <span className="truncate">{s.name}</span>
                              </span>
                              <span className="shrink-0 tabular-nums opacity-85">
                                {hasWp ? 'WP · ' : ''}
                                {horizontalDistance(player, s)}m
                              </span>
                            </button>
                          );
                        })
                      )}
                    </div>
                  </div>
                </div>
              </div>
            </div>
          ) : (
            /* Closed state simulating normal Minecraft gameplay HUD waiting for Shift+M */
            <div
              data-testid="hud-closed-state"
              className="flex-1 w-full min-h-[420px] flex flex-col items-center justify-center text-center p-8 border border-[#242932] bg-[#0F1318]/80"
            >
              <div className="font-mono text-sm text-[#DCE1EA] mb-2">
                Structure Atlas overlay is closed
              </div>
              <p className="text-xs text-[#8F98A8] max-w-md mb-5">
                Press <kbd className="px-1.5 py-0.5 bg-[#1E242E] border border-[#323A48] font-mono text-[#E8ECF2]">{keybindLabel}</kbd> anywhere on this page to reopen the vanilla structure map, just like in Minecraft 26.2.
              </p>
              <button
                type="button"
                onClick={() => setMapOpen(true)}
                className={`px-4 py-2 text-xs font-mono font-semibold ${btnClass}`}
              >
                Open Structure Map ({keybindLabel})
              </button>
            </div>
          )}

          {/* Right Corner Xaero's Minimap HUD Sync Preview */}
          <div className="flex xl:flex-col items-start gap-4 shrink-0">
            <XaeroMinimapHud
              dimension={dimension}
              theme={theme}
              player={player}
              waypoints={waypoints}
            />
            <div className="w-[152px] text-xs text-[#9AA3B2] space-y-2">
              <div className="font-medium text-[#E8ECF2]">Live Xaero Sync</div>
              <p className="leading-relaxed">
                Waypoints added in Structure Atlas write directly to Xaero&apos;s active{' '}
                <span className="font-mono text-[#CBD2DE]">WaypointSet</span> and appear immediately on your minimap.
              </p>
              {waypoints.filter((w) => w.dimension === dimension).length > 0 && (
                <div className="pt-1 space-y-1 border-t border-[#252A33]">
                  {waypoints
                    .filter((w) => w.dimension === dimension)
                    .slice(0, 4)
                    .map((wp) => (
                      <div
                        key={wp.id}
                        className="flex items-center gap-1.5 font-mono text-[11px] text-[#DCE1EA] truncate"
                      >
                        <span
                          className="w-2.5 h-2.5 border border-black shrink-0"
                          style={{ backgroundColor: getXaeroColorHex(wp.colorIndex) }}
                        />
                        <span className="truncate">{wp.name}</span>
                      </div>
                    ))}
                </div>
              )}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
