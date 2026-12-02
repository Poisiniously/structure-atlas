export type DimensionId = 'overworld' | 'the_nether' | 'the_end';

export type ResourcePackTheme = 'vanilla' | 'dark_default' | 'dark_tweaks';

export type CoordFormat = 'xyz' | 'tp' | 'xaero';

export type StructureCategory =
  | 'settlement'
  | 'dungeon'
  | 'monument'
  | 'nether'
  | 'end'
  | 'ruin';

export type VanillaAssetKind = 'map_decoration' | 'item';

export interface WorldStructure {
  id: string;
  registryId: string;
  name: string;
  category: StructureCategory;
  dimension: DimensionId;
  x: number;
  y: number;
  z: number;
  biome: string;
  symbol: string;
  colorIndex: number; // Xaero color preset index (0-15)
  pinColor: string;
  discoveredChunk: string;
  vanillaAssetKind: VanillaAssetKind;
  vanillaAsset: string;
  vanillaIconId:
    | 'emerald'
    | 'village_plains'
    | 'trial_chambers'
    | 'echo_shard'
    | 'ender_eye'
    | 'monument'
    | 'crossbow'
    | 'crying_obsidian'
    | 'woodland_mansion'
    | 'chiseled_sandstone'
    | 'brush'
    | 'oak_boat'
    | 'blaze_rod'
    | 'gilded_blackstone'
    | 'bone_block'
    | 'shulker_shell';
}

export interface XaeroWaypoint {
  id: string;
  structureId?: string;
  name: string;
  initials: string;
  x: number;
  y: number;
  z: number;
  dimension: DimensionId;
  colorIndex: number;
  temporary: boolean;
  disabled: boolean;
  createdAt: string;
}

export interface PlayerPosition {
  x: number;
  y: number;
  z: number;
  yawDeg: number;
}

export const XAERO_COLORS: { index: number; name: string; hex: string }[] = [
  { index: 0, name: 'Black', hex: '#262626' },
  { index: 1, name: 'Dark Blue', hex: '#2D4FBF' },
  { index: 2, name: 'Dark Green', hex: '#2F8B45' },
  { index: 3, name: 'Dark Aqua', hex: '#1E8B8B' },
  { index: 4, name: 'Dark Red', hex: '#B43232' },
  { index: 5, name: 'Dark Purple', hex: '#8932B8' },
  { index: 6, name: 'Gold', hex: '#D99324' },
  { index: 7, name: 'Gray', hex: '#A5A8AE' },
  { index: 8, name: 'Dark Gray', hex: '#5C616B' },
  { index: 9, name: 'Blue', hex: '#557DF5' },
  { index: 10, name: 'Green', hex: '#55D162' },
  { index: 11, name: 'Aqua', hex: '#4AD7D7' },
  { index: 12, name: 'Red', hex: '#EB5757' },
  { index: 13, name: 'Light Purple', hex: '#DA6BFF' },
  { index: 14, name: 'Yellow', hex: '#F2DC5D' },
  { index: 15, name: 'White', hex: '#F4F6F8' },
];

export const DIMENSION_META: Record<
  DimensionId,
  { label: string; registryKey: string; defaultPlayer: PlayerPosition; xaeroFolder: string }
> = {
  overworld: {
    label: 'Overworld',
    registryKey: 'minecraft:overworld',
    defaultPlayer: { x: 128, y: 71, z: -64, yawDeg: -32 },
    xaeroFolder: 'dim%0',
  },
  the_nether: {
    label: 'The Nether',
    registryKey: 'minecraft:the_nether',
    defaultPlayer: { x: 16, y: 68, z: -8, yawDeg: 48 },
    xaeroFolder: 'dim%-1',
  },
  the_end: {
    label: 'The End',
    registryKey: 'minecraft:the_end',
    defaultPlayer: { x: 48, y: 64, z: 32, yawDeg: 115 },
    xaeroFolder: 'dim%1',
  },
};

export const RESOURCE_PACK_META: Record<
  ResourcePackTheme,
  {
    label: string;
    shortLabel: string;
    panelSprite: string;
    detectedLuma: number;
    isDark: boolean;
    inkHex: string;
    mutedInkHex: string;
    accentHex: string;
  }
> = {
  vanilla: {
    label: 'Vanilla UI',
    shortLabel: 'Vanilla',
    panelSprite: 'popup/background',
    detectedLuma: 0.78,
    isDark: false,
    inkHex: '#3F3F3F',
    mutedInkHex: '#5A5A5A',
    accentHex: '#2E6B3E',
  },
  dark_default: {
    label: 'Default Dark Mode',
    shortLabel: 'Default Dark',
    panelSprite: 'popup/background (pack)',
    detectedLuma: 0.17,
    isDark: true,
    inkHex: '#E0E0E0',
    mutedInkHex: '#A6A6A6',
    accentHex: '#55D162',
  },
  dark_tweaks: {
    label: 'Vanilla Tweaks Dark UI',
    shortLabel: 'Tweaks Dark',
    panelSprite: 'popup/background (pack)',
    detectedLuma: 0.13,
    isDark: true,
    inkHex: '#E4E7EC',
    mutedInkHex: '#9BA3B0',
    accentHex: '#5AD68B',
  },
};

export const WORLD_STRUCTURES: WorldStructure[] = [
  // Overworld
  {
    id: 'ov-village-plains',
    registryId: 'minecraft:village_plains',
    name: 'Plains Village',
    category: 'settlement',
    dimension: 'overworld',
    x: 248,
    y: 68,
    z: -144,
    biome: 'minecraft:plains',
    symbol: 'V',
    colorIndex: 10,
    pinColor: '#55D162',
    discoveredChunk: '15, -9',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/emerald',
    vanillaIconId: 'emerald',
  },
  {
    id: 'ov-trial-chambers',
    registryId: 'minecraft:trial_chambers',
    name: 'Trial Chambers',
    category: 'dungeon',
    dimension: 'overworld',
    x: -112,
    y: -18,
    z: 96,
    biome: 'minecraft:meadow',
    symbol: 'TC',
    colorIndex: 6,
    pinColor: '#E0823D',
    discoveredChunk: '-7, 6',
    vanillaAssetKind: 'map_decoration',
    vanillaAsset: 'minecraft:textures/map/decorations/trial_chambers.png',
    vanillaIconId: 'trial_chambers',
  },
  {
    id: 'ov-ancient-city',
    registryId: 'minecraft:ancient_city',
    name: 'Ancient City',
    category: 'dungeon',
    dimension: 'overworld',
    x: -368,
    y: -51,
    z: -288,
    biome: 'minecraft:deep_dark',
    symbol: 'AC',
    colorIndex: 3,
    pinColor: '#25B6B6',
    discoveredChunk: '-23, -18',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/echo_shard',
    vanillaIconId: 'echo_shard',
  },
  {
    id: 'ov-stronghold',
    registryId: 'minecraft:stronghold',
    name: 'Stronghold',
    category: 'dungeon',
    dimension: 'overworld',
    x: 612,
    y: 26,
    z: 344,
    biome: 'minecraft:forest',
    symbol: 'SH',
    colorIndex: 5,
    pinColor: '#B56BF5',
    discoveredChunk: '38, 21',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/ender_eye',
    vanillaIconId: 'ender_eye',
  },
  {
    id: 'ov-ocean-monument',
    registryId: 'minecraft:monument',
    name: 'Ocean Monument',
    category: 'monument',
    dimension: 'overworld',
    x: 520,
    y: 52,
    z: -416,
    biome: 'minecraft:deep_ocean',
    symbol: 'OM',
    colorIndex: 11,
    pinColor: '#4AD7D7',
    discoveredChunk: '32, -26',
    vanillaAssetKind: 'map_decoration',
    vanillaAsset: 'minecraft:textures/map/decorations/monument.png',
    vanillaIconId: 'monument',
  },
  {
    id: 'ov-pillager-outpost',
    registryId: 'minecraft:pillager_outpost',
    name: 'Pillager Outpost',
    category: 'settlement',
    dimension: 'overworld',
    x: -224,
    y: 78,
    z: 272,
    biome: 'minecraft:taiga',
    symbol: 'PO',
    colorIndex: 12,
    pinColor: '#EB5757',
    discoveredChunk: '-14, 17',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/crossbow',
    vanillaIconId: 'crossbow',
  },
  {
    id: 'ov-ruined-portal',
    registryId: 'minecraft:ruined_portal',
    name: 'Ruined Portal',
    category: 'ruin',
    dimension: 'overworld',
    x: 40,
    y: 66,
    z: 184,
    biome: 'minecraft:birch_forest',
    symbol: 'RP',
    colorIndex: 13,
    pinColor: '#DA6BFF',
    discoveredChunk: '2, 11',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/crying_obsidian',
    vanillaIconId: 'crying_obsidian',
  },
  {
    id: 'ov-woodland-mansion',
    registryId: 'minecraft:mansion',
    name: 'Woodland Mansion',
    category: 'monument',
    dimension: 'overworld',
    x: -608,
    y: 82,
    z: 128,
    biome: 'minecraft:dark_forest',
    symbol: 'WM',
    colorIndex: 4,
    pinColor: '#C84B4B',
    discoveredChunk: '-38, 8',
    vanillaAssetKind: 'map_decoration',
    vanillaAsset: 'minecraft:textures/map/decorations/woodland_mansion.png',
    vanillaIconId: 'woodland_mansion',
  },
  {
    id: 'ov-desert-pyramid',
    registryId: 'minecraft:desert_pyramid',
    name: 'Desert Pyramid',
    category: 'ruin',
    dimension: 'overworld',
    x: 368,
    y: 67,
    z: 88,
    biome: 'minecraft:desert',
    symbol: 'DP',
    colorIndex: 14,
    pinColor: '#F2DC5D',
    discoveredChunk: '23, 5',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:block/chiseled_sandstone',
    vanillaIconId: 'chiseled_sandstone',
  },
  {
    id: 'ov-trail-ruins',
    registryId: 'minecraft:trail_ruins',
    name: 'Trail Ruins',
    category: 'ruin',
    dimension: 'overworld',
    x: -64,
    y: 63,
    z: -336,
    biome: 'minecraft:old_growth_birch_forest',
    symbol: 'TR',
    colorIndex: 6,
    pinColor: '#D99324',
    discoveredChunk: '-4, -21',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/brush',
    vanillaIconId: 'brush',
  },
  {
    id: 'ov-shipwreck',
    registryId: 'minecraft:shipwreck',
    name: 'Shipwreck',
    category: 'ruin',
    dimension: 'overworld',
    x: 428,
    y: 44,
    z: -212,
    biome: 'minecraft:ocean',
    symbol: 'SW',
    colorIndex: 9,
    pinColor: '#557DF5',
    discoveredChunk: '26, -14',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/oak_boat',
    vanillaIconId: 'oak_boat',
  },
  // Nether
  {
    id: 'ne-fortress-north',
    registryId: 'minecraft:fortress',
    name: 'Nether Fortress',
    category: 'nether',
    dimension: 'the_nether',
    x: 192,
    y: 64,
    z: -160,
    biome: 'minecraft:nether_wastes',
    symbol: 'NF',
    colorIndex: 4,
    pinColor: '#D94343',
    discoveredChunk: '12, -10',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/blaze_rod',
    vanillaIconId: 'blaze_rod',
  },
  {
    id: 'ne-bastion-treasure',
    registryId: 'minecraft:bastion_remnant',
    name: 'Bastion Remnant',
    category: 'nether',
    dimension: 'the_nether',
    x: -240,
    y: 58,
    z: 144,
    biome: 'minecraft:crimson_forest',
    symbol: 'BR',
    colorIndex: 6,
    pinColor: '#E8A838',
    discoveredChunk: '-15, 9',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:block/gilded_blackstone',
    vanillaIconId: 'gilded_blackstone',
  },
  {
    id: 'ne-fossil',
    registryId: 'minecraft:nether_fossil',
    name: 'Nether Fossil',
    category: 'ruin',
    dimension: 'the_nether',
    x: -112,
    y: 72,
    z: -224,
    biome: 'minecraft:soul_sand_valley',
    symbol: 'FO',
    colorIndex: 15,
    pinColor: '#E5E7EB',
    discoveredChunk: '-7, -14',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:block/bone_block',
    vanillaIconId: 'bone_block',
  },
  {
    id: 'ne-ruined-portal',
    registryId: 'minecraft:ruined_portal_nether',
    name: 'Ruined Portal',
    category: 'ruin',
    dimension: 'the_nether',
    x: 320,
    y: 52,
    z: 208,
    biome: 'minecraft:warped_forest',
    symbol: 'RP',
    colorIndex: 13,
    pinColor: '#DA6BFF',
    discoveredChunk: '20, 13',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/crying_obsidian',
    vanillaIconId: 'crying_obsidian',
  },
  // The End
  {
    id: 'en-end-city-ship',
    registryId: 'minecraft:end_city',
    name: 'End City (with Ship)',
    category: 'end',
    dimension: 'the_end',
    x: 416,
    y: 74,
    z: -288,
    biome: 'minecraft:end_highlands',
    symbol: 'EC',
    colorIndex: 13,
    pinColor: '#DA6BFF',
    discoveredChunk: '26, -18',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/shulker_shell',
    vanillaIconId: 'shulker_shell',
  },
  {
    id: 'en-end-city-west',
    registryId: 'minecraft:end_city',
    name: 'End City',
    category: 'end',
    dimension: 'the_end',
    x: -352,
    y: 66,
    z: 224,
    biome: 'minecraft:end_midlands',
    symbol: 'EC',
    colorIndex: 5,
    pinColor: '#B56BF5',
    discoveredChunk: '-22, 14',
    vanillaAssetKind: 'item',
    vanillaAsset: 'minecraft:item/shulker_shell',
    vanillaIconId: 'shulker_shell',
  },
];

export function horizontalDistance(
  a: { x: number; z: number },
  b: { x: number; z: number }
): number {
  const dx = a.x - b.x;
  const dz = a.z - b.z;
  return Math.round(Math.hypot(dx, dz));
}

export function formatCoordinates(
  structure: Pick<WorldStructure, 'name' | 'symbol' | 'x' | 'y' | 'z' | 'colorIndex' | 'dimension'>,
  format: CoordFormat
): string {
  switch (format) {
    case 'tp':
      return `/tp @s ${structure.x} ${structure.y} ${structure.z}`;
    case 'xaero': {
      const dimTag =
        structure.dimension === 'the_nether'
          ? 'Internal-the-nether-waypoints'
          : structure.dimension === 'the_end'
          ? 'Internal-the-end-waypoints'
          : 'Internal-overworld-waypoints';
      return `xaero-waypoint:${structure.name}:${structure.symbol}:${structure.x}:${structure.y}:${structure.z}:${structure.colorIndex}:false:0:${dimTag}`;
    }
    case 'xyz':
    default:
      return `${structure.x} ${structure.y} ${structure.z}`;
  }
}

export function filterStructures(
  structures: WorldStructure[],
  dimension: DimensionId,
  query: string,
  category: StructureCategory | 'all'
): WorldStructure[] {
  const q = query.trim().toLowerCase();
  return structures.filter((s) => {
    if (s.dimension !== dimension) return false;
    if (category !== 'all' && s.category !== category) return false;
    if (!q) return true;
    return (
      s.name.toLowerCase().includes(q) ||
      s.registryId.toLowerCase().includes(q) ||
      s.biome.toLowerCase().includes(q)
    );
  });
}

export function formatXaeroWaypointFile(waypoints: XaeroWaypoint[]): string {
  const header = [
    '#',
    '#waypoint:name:initials:x:y:z:color:disabled:type:set:rotate_on_tp:tp_yaw:visibility_type:destination',
    '#',
  ];
  const rows = waypoints.map(
    (wp) =>
      `waypoint:${wp.name.replace(/:/g, '-')}:${wp.initials}:${wp.x}:${wp.y}:${wp.z}:${wp.colorIndex}:${wp.disabled}:${wp.temporary ? 1 : 0}:gui.xaero_default:false:0:0:false`
  );
  return [...header, ...rows].join('\n');
}

export function getXaeroColorHex(colorIndex: number): string {
  const found = XAERO_COLORS.find((c) => c.index === colorIndex);
  return found ? found.hex : '#55D162';
}
