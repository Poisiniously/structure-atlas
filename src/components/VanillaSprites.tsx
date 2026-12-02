import React from 'react';
import type { WorldStructure } from '../data/worldStructures';

interface VanillaSpriteProps {
  icon: WorldStructure['vanillaIconId'];
  size?: number;
  className?: string;
}

/**
 * Crisp 16x16 pixel-art renditions of official Vanilla Minecraft Explorer Map decorations
 * (textures/map/decorations/*.png) and Vanilla item icons (Items.*).
 */
export const VanillaStructureSprite: React.FC<VanillaSpriteProps> = ({
  icon,
  size = 18,
  className = '',
}) => {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 16 16"
      shapeRendering="crispEdges"
      aria-hidden="true"
      className={`shrink-0 ${className}`}
    >
      {(icon === 'emerald' || icon === 'village_plains') && (
        <>
          {/* Vanilla item/emerald.png */}
          <rect x="6" y="1" width="4" height="1" fill="#063B14" />
          <rect x="5" y="2" width="6" height="1" fill="#063B14" />
          <rect x="4" y="3" width="8" height="2" fill="#063B14" />
          <rect x="3" y="5" width="10" height="6" fill="#063B14" />
          <rect x="4" y="11" width="8" height="2" fill="#063B14" />
          <rect x="5" y="13" width="6" height="1" fill="#063B14" />
          <rect x="6" y="14" width="4" height="1" fill="#063B14" />

          <rect x="6" y="2" width="4" height="12" fill="#00AA2C" />
          <rect x="5" y="3" width="6" height="10" fill="#17DD62" />
          <rect x="4" y="5" width="8" height="6" fill="#17DD62" />
          <rect x="6" y="4" width="4" height="8" fill="#41F384" />
          <rect x="5" y="5" width="2" height="4" fill="#A6FFCA" />
          <rect x="6" y="3" width="2" height="2" fill="#D9FFEB" />
          <rect x="9" y="8" width="2" height="4" fill="#007B18" />
          <rect x="7" y="11" width="3" height="2" fill="#007B18" />
        </>
      )}

      {icon === 'trial_chambers' && (
        <>
          {/* Vanilla map/decorations/trial_chambers.png (oxidized copper + copper grate) */}
          <rect x="2" y="2" width="12" height="12" fill="#1B1310" />
          <rect x="3" y="3" width="10" height="10" fill="#C86D44" />
          <rect x="4" y="4" width="8" height="8" fill="#4FA38A" />
          <rect x="5" y="5" width="6" height="6" fill="#2A3E3A" />
          <rect x="6" y="6" width="4" height="4" fill="#E38B57" />
          <rect x="7" y="7" width="2" height="2" fill="#7DF0C4" />
          <rect x="3" y="3" width="2" height="2" fill="#59B89A" />
          <rect x="11" y="3" width="2" height="2" fill="#59B89A" />
          <rect x="3" y="11" width="2" height="2" fill="#59B89A" />
          <rect x="11" y="11" width="2" height="2" fill="#59B89A" />
        </>
      )}

      {icon === 'monument' && (
        <>
          {/* Vanilla map/decorations/monument.png (prismarine pyramid) */}
          <rect x="2" y="10" width="12" height="4" fill="#173836" />
          <rect x="3" y="7" width="10" height="4" fill="#3D8A82" />
          <rect x="5" y="4" width="6" height="4" fill="#57B5AA" />
          <rect x="7" y="2" width="2" height="3" fill="#8EE3D5" />
          <rect x="6" y="9" width="4" height="4" fill="#1D4C48" />
          <rect x="7" y="10" width="2" height="3" fill="#9AF0E4" />
        </>
      )}

      {icon === 'woodland_mansion' && (
        <>
          {/* Vanilla map/decorations/woodland_mansion.png */}
          <rect x="2" y="4" width="12" height="10" fill="#1C1410" />
          <rect x="3" y="3" width="10" height="3" fill="#4B2F1D" />
          <rect x="2" y="5" width="12" height="2" fill="#6A442A" />
          <rect x="3" y="7" width="10" height="6" fill="#8A6040" />
          <rect x="4" y="8" width="2" height="2" fill="#E8D89C" />
          <rect x="10" y="8" width="2" height="2" fill="#E8D89C" />
          <rect x="7" y="9" width="2" height="4" fill="#382214" />
        </>
      )}

      {icon === 'echo_shard' && (
        <>
          {/* Vanilla item/echo_shard.png */}
          <rect x="8" y="2" width="3" height="2" fill="#0B2E36" />
          <rect x="6" y="4" width="5" height="3" fill="#115463" />
          <rect x="5" y="7" width="6" height="4" fill="#187D8C" />
          <rect x="4" y="11" width="5" height="3" fill="#0D4350" />
          <rect x="8" y="4" width="2" height="2" fill="#34D1DF" />
          <rect x="7" y="7" width="2" height="3" fill="#5EF2FA" />
          <rect x="6" y="10" width="2" height="2" fill="#2BB8C8" />
        </>
      )}

      {icon === 'ender_eye' && (
        <>
          {/* Vanilla item/ender_eye.png */}
          <rect x="4" y="2" width="8" height="12" fill="#113B32" />
          <rect x="2" y="4" width="12" height="8" fill="#113B32" />
          <rect x="4" y="3" width="8" height="10" fill="#237D63" />
          <rect x="3" y="4" width="10" height="8" fill="#38A87E" />
          <rect x="5" y="5" width="6" height="6" fill="#7BF0A8" />
          <rect x="7" y="5" width="2" height="6" fill="#0F171A" />
          <rect x="5" y="4" width="2" height="2" fill="#D5FFE4" />
        </>
      )}

      {icon === 'crossbow' && (
        <>
          {/* Vanilla item/crossbow_standby.png */}
          <rect x="3" y="3" width="8" height="2" fill="#6E4A2C" />
          <rect x="2" y="5" width="2" height="4" fill="#8C8C8C" />
          <rect x="10" y="5" width="2" height="4" fill="#8C8C8C" />
          <rect x="4" y="7" width="6" height="1" fill="#D9D9D9" />
          <rect x="6" y="4" width="3" height="9" fill="#7C5230" />
          <rect x="7" y="2" width="2" height="4" fill="#C4C4C4" />
          <rect x="6" y="12" width="4" height="2" fill="#52351E" />
        </>
      )}

      {icon === 'crying_obsidian' && (
        <>
          {/* Vanilla block/crying_obsidian.png */}
          <rect x="2" y="2" width="12" height="12" fill="#120B1C" />
          <rect x="3" y="3" width="10" height="10" fill="#221436" />
          <rect x="4" y="4" width="3" height="3" fill="#46266E" />
          <rect x="9" y="5" width="3" height="4" fill="#8B3DF5" />
          <rect x="5" y="9" width="4" height="3" fill="#A65BFF" />
          <rect x="10" y="6" width="1" height="2" fill="#E3C7FF" />
          <rect x="6" y="10" width="2" height="1" fill="#E3C7FF" />
        </>
      )}

      {icon === 'chiseled_sandstone' && (
        <>
          {/* Vanilla block/chiseled_sandstone.png */}
          <rect x="2" y="2" width="12" height="12" fill="#9E8B56" />
          <rect x="3" y="3" width="10" height="10" fill="#E2D39F" />
          <rect x="4" y="4" width="8" height="2" fill="#C6B47B" />
          <rect x="4" y="10" width="8" height="2" fill="#C6B47B" />
          <rect x="5" y="6" width="2" height="2" fill="#8E7B48" />
          <rect x="9" y="6" width="2" height="2" fill="#8E7B48" />
          <rect x="7" y="7" width="2" height="3" fill="#8E7B48" />
        </>
      )}

      {icon === 'brush' && (
        <>
          {/* Vanilla item/brush.png */}
          <rect x="10" y="2" width="4" height="4" fill="#D9B779" />
          <rect x="11" y="3" width="2" height="2" fill="#F0D8A8" />
          <rect x="8" y="5" width="3" height="3" fill="#C76D45" />
          <rect x="6" y="8" width="3" height="3" fill="#8B5A2B" />
          <rect x="4" y="10" width="3" height="3" fill="#6F4520" />
          <rect x="3" y="12" width="2" height="2" fill="#4F3015" />
        </>
      )}

      {icon === 'oak_boat' && (
        <>
          {/* Vanilla item/oak_boat.png */}
          <rect x="2" y="8" width="12" height="4" fill="#6E4A26" />
          <rect x="3" y="7" width="10" height="3" fill="#B5894C" />
          <rect x="4" y="8" width="8" height="2" fill="#8C6635" />
          <rect x="4" y="11" width="8" height="2" fill="#52351A" />
          <rect x="5" y="5" width="2" height="3" fill="#C9A060" />
        </>
      )}

      {icon === 'blaze_rod' && (
        <>
          {/* Vanilla item/blaze_rod.png */}
          <rect x="11" y="2" width="3" height="3" fill="#FFF394" />
          <rect x="9" y="4" width="3" height="3" fill="#FFCA28" />
          <rect x="7" y="6" width="3" height="3" fill="#F59B1A" />
          <rect x="5" y="8" width="3" height="3" fill="#E66C14" />
          <rect x="3" y="10" width="3" height="3" fill="#B8440E" />
          <rect x="10" y="4" width="1" height="1" fill="#FFFFFF" />
        </>
      )}

      {icon === 'gilded_blackstone' && (
        <>
          {/* Vanilla block/gilded_blackstone.png */}
          <rect x="2" y="2" width="12" height="12" fill="#18161C" />
          <rect x="3" y="3" width="10" height="10" fill="#2A2630" />
          <rect x="4" y="4" width="3" height="2" fill="#EBB434" />
          <rect x="9" y="6" width="3" height="3" fill="#F5D142" />
          <rect x="5" y="9" width="3" height="3" fill="#D99624" />
          <rect x="10" y="7" width="1" height="1" fill="#FFF2A6" />
        </>
      )}

      {icon === 'bone_block' && (
        <>
          {/* Vanilla block/bone_block_side.png */}
          <rect x="2" y="2" width="12" height="12" fill="#A6A08E" />
          <rect x="3" y="3" width="10" height="10" fill="#E8E3CE" />
          <rect x="4" y="5" width="8" height="2" fill="#CFC9B2" />
          <rect x="4" y="9" width="8" height="2" fill="#CFC9B2" />
          <rect x="6" y="3" width="4" height="10" fill="#F4F1E2" />
        </>
      )}

      {icon === 'shulker_shell' && (
        <>
          {/* Vanilla item/shulker_shell.png */}
          <rect x="3" y="4" width="10" height="8" fill="#5A2F63" />
          <rect x="4" y="3" width="8" height="8" fill="#8C5396" />
          <rect x="5" y="4" width="6" height="4" fill="#B37AC0" />
          <rect x="4" y="10" width="8" height="3" fill="#3E1E45" />
          <rect x="6" y="11" width="4" height="2" fill="#28122E" />
        </>
      )}
    </svg>
  );
};
