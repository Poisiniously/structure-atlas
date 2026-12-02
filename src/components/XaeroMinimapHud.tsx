import React from 'react';
import {
  DimensionId,
  PlayerPosition,
  ResourcePackTheme,
  XaeroWaypoint,
  getXaeroColorHex,
} from '../data/worldStructures';

interface XaeroMinimapHudProps {
  dimension: DimensionId;
  theme: ResourcePackTheme;
  player: PlayerPosition;
  waypoints: XaeroWaypoint[];
}

export const XaeroMinimapHud: React.FC<XaeroMinimapHudProps> = ({
  dimension,
  theme,
  player,
  waypoints,
}) => {
  const dimWaypoints = waypoints.filter(
    (w) => w.dimension === dimension && !w.disabled
  );
  const bg =
    dimension === 'overworld'
      ? '#4A6E44'
      : dimension === 'the_nether'
      ? '#5C2C2C'
      : '#262034';
  const frameBorder =
    theme === 'vanilla' ? 'border-[#555555]' : 'border-[#2E3440]';

  return (
    <div
      data-testid="xaero-minimap-hud"
      className="w-[152px] shrink-0 select-none"
    >
      <div
        className={`relative w-[152px] h-[152px] border-2 ${frameBorder} shadow-[0_0_0_2px_#000] overflow-hidden`}
        style={{ backgroundColor: bg }}
      >
        {/* Subtle terrain bands inside minimap preview */}
        <div
          className="absolute inset-0 opacity-30"
          style={{
            backgroundImage:
              'linear-gradient(135deg, rgba(255,255,255,0.14) 25%, transparent 25%, transparent 50%, rgba(0,0,0,0.18) 50%, rgba(0,0,0,0.18) 75%, transparent 75%)',
            backgroundSize: '24px 24px',
          }}
        />

        {/* Minimap crosshairs */}
        <div className="absolute inset-x-0 top-1/2 h-px bg-black/25" />
        <div className="absolute inset-y-0 left-1/2 w-px bg-black/25" />

        {/* Player dot */}
        <div className="absolute left-1/2 top-1/2 -translate-x-1/2 -translate-y-1/2 w-2.5 h-2.5 bg-white border border-black rotate-45" />

        {/* Clamped Xaero waypoint badges */}
        {dimWaypoints.map((wp) => {
          const scale = 0.095;
          const rawDx = (wp.x - player.x) * scale;
          const rawDz = (wp.z - player.z) * scale;
          const maxOffset = 62;
          const dx = Math.max(-maxOffset, Math.min(maxOffset, rawDx));
          const dz = Math.max(-maxOffset, Math.min(maxOffset, rawDz));

          return (
            <div
              key={wp.id}
              title={`${wp.name} (${wp.x}, ${wp.y}, ${wp.z})`}
              style={{
                left: `${76 + dx}px`,
                top: `${76 + dz}px`,
                backgroundColor: getXaeroColorHex(wp.colorIndex),
              }}
              className="absolute -translate-x-1/2 -translate-y-1/2 px-1 py-px text-[9px] leading-none font-mono font-bold text-black border border-black"
            >
              {wp.initials}
            </div>
          );
        })}

        <span className="absolute top-1 left-1/2 -translate-x-1/2 font-mono text-[10px] font-bold text-white drop-shadow-[0_1px_1px_#000]">
          N
        </span>
      </div>

      {/* Xaero-style coords & waypoint count readout underneath minimap */}
      <div className="mt-1 bg-black/75 border border-black px-2 py-1 text-center font-mono text-[11px] leading-tight text-white tabular-nums">
        <div>
          {player.x}, {player.y}, {player.z}
        </div>
        <div className="text-[10px] text-[#A8B3C2]">
          Xaero HUD · {dimWaypoints.length} active
        </div>
      </div>
    </div>
  );
};
