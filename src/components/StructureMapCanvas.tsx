import React, { useEffect, useRef, useState } from 'react';
import {
  DimensionId,
  PlayerPosition,
  ResourcePackTheme,
  WorldStructure,
  XaeroWaypoint,
} from '../data/worldStructures';
import { VanillaStructureSprite } from './VanillaSprites';

interface StructureMapCanvasProps {
  dimension: DimensionId;
  theme: ResourcePackTheme;
  player: PlayerPosition;
  structures: WorldStructure[];
  waypoints: XaeroWaypoint[];
  selectedId: string | null;
  lootedIds?: Set<string>;
  onSelectStructure: (structure: WorldStructure | null) => void;
  showChunkGrid: boolean;
  zoom: number;
  pan: { x: number; z: number };
  onZoomChange: (nextZoom: number) => void;
  onPanChange: (nextPan: { x: number; z: number }) => void;
  onCursorBlockChange: (coords: { x: number; z: number } | null) => void;
}

// Fast deterministic 2D value noise for authentic Xaero-style top-down block terrain
function hash2D(ix: number, iz: number, seed: number): number {
  let n = Math.imul(ix, 374761393) + Math.imul(iz, 668265263) + Math.imul(seed, 1442695041);
  n = (n ^ (n >>> 13)) * 1274126177;
  return ((n ^ (n >>> 16)) >>> 0) / 4294967295;
}

function smoothNoise(x: number, z: number, seed: number): number {
  const ix = Math.floor(x);
  const iz = Math.floor(z);
  const fx = x - ix;
  const fz = z - iz;
  const ux = fx * fx * (3 - 2 * fx);
  const uz = fz * fz * (3 - 2 * fz);

  const a = hash2D(ix, iz, seed);
  const b = hash2D(ix + 1, iz, seed);
  const c = hash2D(ix, iz + 1, seed);
  const d = hash2D(ix + 1, iz + 1, seed);

  return a + (b - a) * ux + (c - a) * uz + (a - b - c + d) * ux * uz;
}

function fbm(x: number, z: number, seed: number): number {
  return (
    smoothNoise(x * 0.0045, z * 0.0045, seed) * 0.58 +
    smoothNoise(x * 0.011, z * 0.011, seed + 17) * 0.28 +
    smoothNoise(x * 0.025, z * 0.025, seed + 53) * 0.14
  );
}

function sampleTerrainColor(
  wx: number,
  wz: number,
  dimension: DimensionId,
  darkPack: boolean
): [number, number, number] {
  const h = fbm(wx, wz, dimension === 'overworld' ? 101 : dimension === 'the_nether' ? 307 : 709);
  const hNorth = fbm(wx, wz - 6, dimension === 'overworld' ? 101 : dimension === 'the_nether' ? 307 : 709);
  const slope = h > hNorth + 0.012 ? 1.09 : h < hNorth - 0.012 ? 0.89 : 1.0;
  const temp = fbm(wx + 900, wz - 600, 911);
  const damp = darkPack ? 0.9 : 1.0;

  let r = 80;
  let g = 120;
  let b = 60;

  if (dimension === 'overworld') {
    const river = Math.abs(fbm(wx + 2400, wz - 1700, 521) - 0.5);
    if (h < 0.34) {
      // Deep & shallow ocean
      const depth = h < 0.25 ? 0.78 : 1.0;
      r = 36 * depth;
      g = 88 * depth;
      b = 152 * depth;
    } else if (river < 0.015 && h < 0.68) {
      // Winding rivers
      r = 44;
      g = 112;
      b = 168;
    } else if (h < 0.385) {
      // Sandy coast / river bank
      r = 206;
      g = 192;
      b = 136;
    } else if (h > 0.72) {
      // Stony peaks & snow caps
      if (h > 0.8) {
        r = 230;
        g = 236;
        b = 242;
      } else {
        r = 130;
        g = 136;
        b = 142;
      }
    } else if (temp > 0.62) {
      // Desert & savanna
      r = 212;
      g = 191;
      b = 122;
    } else if (temp < 0.36) {
      // Taiga / spruce forest
      r = 68;
      g = 106;
      b = 78;
    } else {
      // Plains & oak forest
      const forestPatch = smoothNoise(wx * 0.04, wz * 0.04, 43);
      r = forestPatch > 0.56 ? 74 : 112;
      g = forestPatch > 0.56 ? 126 : 158;
      b = forestPatch > 0.56 ? 62 : 76;
    }
  } else if (dimension === 'the_nether') {
    if (h < 0.37) {
      // Lava ocean
      r = 204;
      g = 84;
      b = 26;
    } else if (temp > 0.63) {
      // Warped forest nylium
      r = 36;
      g = 122;
      b = 114;
    } else if (temp < 0.35) {
      // Soul sand valley
      r = 84;
      g = 67;
      b = 58;
    } else if (h > 0.65) {
      // Crimson forest
      r = 132;
      g = 40;
      b = 46;
    } else {
      // Netherrack wastes
      r = 106;
      g = 48;
      b = 48;
    }
  } else {
    // The End islands over void
    if (h < 0.45) {
      r = 18;
      g = 14;
      b = 27;
    } else if (h < 0.51) {
      r = 168;
      g = 165;
      b = 116;
    } else {
      r = 211;
      g = 206;
      b = 148;
    }
  }

  return [
    Math.min(255, Math.max(0, Math.round(r * slope * damp))),
    Math.min(255, Math.max(0, Math.round(g * slope * damp))),
    Math.min(255, Math.max(0, Math.round(b * slope * damp))),
  ];
}

export const StructureMapCanvas: React.FC<StructureMapCanvasProps> = ({
  dimension,
  theme,
  player,
  structures,
  waypoints,
  selectedId,
  lootedIds,
  onSelectStructure,
  showChunkGrid,
  zoom,
  pan,
  onZoomChange,
  onPanChange,
  onCursorBlockChange,
}) => {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [size, setSize] = useState({ width: 760, height: 470 });
  const dragRef = useRef<{ active: boolean; startX: number; startY: number; origPanX: number; origPanZ: number }>({
    active: false,
    startX: 0,
    startY: 0,
    origPanX: 0,
    origPanZ: 0,
  });

  useEffect(() => {
    const el = containerRef.current;
    if (!el) return;
    const updateSize = () => {
      const rect = el.getBoundingClientRect();
      if (rect.width > 0 && rect.height > 0) {
        setSize({ width: Math.floor(rect.width), height: Math.floor(rect.height) });
      }
    };
    updateSize();
    const observer = new ResizeObserver(updateSize);
    observer.observe(el);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const w = size.width;
    const h = size.height;
    canvas.width = w;
    canvas.height = h;

    const darkPack = theme !== 'vanilla';
    const tilePx = 2; // Crisp high-detail 2px cartographic terrain tiles
    const img = ctx.createImageData(w, h);
    const data = img.data;

    const centerX = w / 2;
    const centerY = h / 2;

    for (let py = 0; py < h; py += tilePx) {
      const wz = player.z + (py - centerY - pan.z) / zoom;
      for (let px = 0; px < w; px += tilePx) {
        const wx = player.x + (px - centerX - pan.x) / zoom;
        const [r, g, b] = sampleTerrainColor(wx, wz, dimension, darkPack);
        for (let dy = 0; dy < tilePx && py + dy < h; dy++) {
          for (let dx = 0; dx < tilePx && px + dx < w; dx++) {
            const idx = ((py + dy) * w + (px + dx)) * 4;
            data[idx] = r;
            data[idx + 1] = g;
            data[idx + 2] = b;
            data[idx + 3] = 255;
          }
        }
      }
    }
    ctx.putImageData(img, 0, 0);

    // Subtle adaptive coordinate grid (scales cleanly even when zoomed far out)
    if (showChunkGrid) {
      const gridBlocks = zoom >= 0.65 ? 16 : zoom >= 0.25 ? 64 : zoom >= 0.11 ? 256 : 512;
      const startWx = Math.floor((player.x + (-centerX - pan.x) / zoom) / gridBlocks) * gridBlocks;
      const endWx = player.x + (centerX - pan.x) / zoom;
      const startWz = Math.floor((player.z + (-centerY - pan.z) / zoom) / gridBlocks) * gridBlocks;
      const endWz = player.z + (centerY - pan.z) / zoom;

      ctx.strokeStyle = darkPack ? 'rgba(255, 255, 255, 0.08)' : 'rgba(0, 0, 0, 0.14)';
      ctx.lineWidth = 1;
      ctx.beginPath();
      for (let gx = startWx; gx <= endWx; gx += gridBlocks) {
        const sx = Math.round(centerX + pan.x + (gx - player.x) * zoom) + 0.5;
        ctx.moveTo(sx, 0);
        ctx.lineTo(sx, h);
      }
      for (let gz = startWz; gz <= endWz; gz += gridBlocks) {
        const sy = Math.round(centerY + pan.z + (gz - player.z) * zoom) + 0.5;
        ctx.moveTo(0, sy);
        ctx.lineTo(w, sy);
      }
      ctx.stroke();
    }

    // Draw player directional arrow
    const playerSx = centerX + pan.x;
    const playerSy = centerY + pan.z;
    ctx.save();
    ctx.translate(playerSx, playerSy);
    ctx.rotate((player.yawDeg * Math.PI) / 180);
    ctx.fillStyle = '#000000';
    ctx.beginPath();
    ctx.moveTo(0, -10);
    ctx.lineTo(8, 8);
    ctx.lineTo(0, 4);
    ctx.lineTo(-8, 8);
    ctx.closePath();
    ctx.fill();

    ctx.fillStyle = '#FFFFFF';
    ctx.beginPath();
    ctx.moveTo(0, -8);
    ctx.lineTo(6, 6);
    ctx.lineTo(0, 2.5);
    ctx.lineTo(-6, 6);
    ctx.closePath();
    ctx.fill();
    ctx.restore();
  }, [dimension, theme, player, showChunkGrid, zoom, pan, size]);

  const toScreenPos = (wx: number, wz: number) => ({
    sx: size.width / 2 + pan.x + (wx - player.x) * zoom,
    sy: size.height / 2 + pan.z + (wz - player.z) * zoom,
  });

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if ((e.target as HTMLElement).closest('button')) return;
    dragRef.current = {
      active: true,
      startX: e.clientX,
      startY: e.clientY,
      origPanX: pan.x,
      origPanZ: pan.z,
    };
    e.currentTarget.setPointerCapture(e.pointerId);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const rect = containerRef.current?.getBoundingClientRect();
    if (rect) {
      const mx = e.clientX - rect.left;
      const my = e.clientY - rect.top;
      const wx = Math.round(player.x + (mx - size.width / 2 - pan.x) / zoom);
      const wz = Math.round(player.z + (my - size.height / 2 - pan.z) / zoom);
      onCursorBlockChange({ x: wx, z: wz });
    }

    if (!dragRef.current.active) return;
    const dx = e.clientX - dragRef.current.startX;
    const dy = e.clientY - dragRef.current.startY;
    onPanChange({
      x: dragRef.current.origPanX + dx,
      z: dragRef.current.origPanZ + dy,
    });
  };

  const handlePointerUp = () => {
    dragRef.current.active = false;
  };

  const handleWheel = (e: React.WheelEvent<HTMLDivElement>) => {
    e.preventDefault();
    const factor = e.deltaY < 0 ? 1.18 : 0.84;
    const next = Math.min(1.5, Math.max(0.05, Number((zoom * factor).toFixed(3))));
    onZoomChange(next);
  };

  const waypointByStructureId = new Map(
    waypoints.filter((w) => w.structureId).map((w) => [w.structureId!, w])
  );

  const slotBorderClass =
    theme === 'vanilla'
      ? 'mc-slot-vanilla'
      : theme === 'dark_default'
      ? 'mc-slot-dark-default'
      : 'mc-slot-dark-tweaks';

  return (
    <div
      ref={containerRef}
      data-testid="structure-map-viewport"
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerLeave={() => {
        dragRef.current.active = false;
        onCursorBlockChange(null);
      }}
      onWheel={handleWheel}
      className={`relative w-full h-[460px] overflow-hidden select-none cursor-grab active:cursor-grabbing p-[2px] ${slotBorderClass}`}
    >
      <canvas
        ref={canvasRef}
        data-testid="structure-map-canvas"
        className="block w-full h-full"
      />

      {/* Accessible interactive structure pin buttons aligned directly to world coordinates */}
      <div className="absolute inset-0 pointer-events-none overflow-hidden">
        {structures.map((structure) => {
          const { sx, sy } = toScreenPos(structure.x, structure.z);
          if (sx < 14 || sx > size.width - 14 || sy < 14 || sy > size.height - 14) {
            return null;
          }
          const isSelected = structure.id === selectedId;
          const isLooted = lootedIds?.has(structure.id) ?? false;
          const activeWp = waypointByStructureId.get(structure.id);

          return (
            <button
              key={structure.id}
              type="button"
              aria-label={`Select structure ${structure.name} at ${structure.x}, ${structure.y}, ${structure.z}${isLooted ? ' (Looted)' : ''}`}
              aria-pressed={isSelected}
              onClick={(e) => {
                e.stopPropagation();
                onSelectStructure(isSelected ? null : structure);
              }}
              style={{
                left: `${sx}px`,
                top: `${sy}px`,
              }}
              className="pointer-events-auto absolute -translate-x-1/2 -translate-y-1/2 group focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#FFFFA0]"
            >
              <span
                className={`relative flex items-center justify-center rounded-[2px] border transition-transform duration-150 ${
                  zoom < 0.16 ? 'w-[18px] h-[18px]' : 'w-[22px] h-[22px]'
                } ${
                  isSelected
                    ? 'scale-115 bg-[#1E2633] border-[#FACC15] ring-1 ring-[#FACC15] shadow-[0_0_0_2px_rgba(0,0,0,0.85)]'
                    : isLooted
                    ? 'bg-[#0D1812]/85 border-[#22C55E] hover:scale-115 shadow-[0_1px_2px_rgba(0,0,0,0.8)]'
                    : 'bg-[#11161D]/85 border-[#475569] hover:border-[#E5C158] hover:scale-115 shadow-[0_1px_2px_rgba(0,0,0,0.8)]'
                }`}
              >
                <span className={isLooted ? 'opacity-50' : ''}>
                  <VanillaStructureSprite icon={structure.vanillaIconId} size={zoom < 0.16 ? 12 : 15} />
                </span>
                {isLooted && (
                  <span
                    title="Marked as looted (shared with mod users on server)"
                    className="absolute -top-1 -left-1 w-3 h-3 flex items-center justify-center bg-[#22C55E] text-white font-mono text-[8px] font-bold leading-none border border-[#052E16]"
                  >
                    ✓
                  </span>
                )}
                {activeWp && (
                  <span
                    title="Xaero Waypoint Active"
                    className="absolute -top-1 -right-1 w-3 h-3 flex items-center justify-center bg-[#D93838] text-white font-mono text-[8px] font-bold leading-none border border-black"
                  >
                    ×
                  </span>
                )}
              </span>

              <span className="pointer-events-none opacity-0 group-hover:opacity-100 group-focus-visible:opacity-100 transition-opacity duration-150 absolute left-1/2 -translate-x-1/2 bottom-[calc(100%+6px)] whitespace-nowrap px-2 py-1 text-[11px] font-mono text-white mc-tooltip z-20">
                {structure.name} ({structure.x}, {structure.z}){isLooted ? ' [LOOTED]' : ''}
              </span>
            </button>
          );
        })}
      </div>

      {/* Compass cardinal markers */}
      <div className="pointer-events-none absolute top-2 left-1/2 -translate-x-1/2 font-mono text-[11px] font-bold text-white/90 bg-black/55 px-1.5 py-0.5">
        N
      </div>
      <div className="pointer-events-none absolute bottom-2 left-1/2 -translate-x-1/2 font-mono text-[11px] font-bold text-white/75 bg-black/45 px-1.5 py-0.5">
        S
      </div>
      <div className="pointer-events-none absolute left-2 top-1/2 -translate-y-1/2 font-mono text-[11px] font-bold text-white/75 bg-black/45 px-1.5 py-0.5">
        W
      </div>
      <div className="pointer-events-none absolute right-2 top-1/2 -translate-y-1/2 font-mono text-[11px] font-bold text-white/75 bg-black/45 px-1.5 py-0.5">
        E
      </div>
    </div>
  );
};
