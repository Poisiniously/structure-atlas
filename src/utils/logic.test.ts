import test from 'node:test';
import assert from 'node:assert/strict';
import { buildZipArchive, crc32 } from './zipBuilder';
import {
  WORLD_STRUCTURES,
  filterStructures,
  formatCoordinates,
  formatXaeroWaypointFile,
  horizontalDistance,
} from '../data/worldStructures';
import {
  DEFAULT_MOD_CONFIG,
  generateFabric262ModFiles,
} from '../data/fabricModGenerator';

test('crc32 matches standard IEEE 802.3 checksum for "123456789"', () => {
  const bytes = new TextEncoder().encode('123456789');
  assert.equal(crc32(bytes), 0xcbf43926);
});

test('buildZipArchive produces valid PKZIP local header and EOCD markers', () => {
  const zip = buildZipArchive([
    { path: 'README.md', content: '# Hello 26.2' },
    { path: 'src/Test.java', content: 'class Test {}' },
  ]);
  const view = new DataView(zip.buffer, zip.byteOffset, zip.byteLength);
  // Local file header signature PK\x03\x04
  assert.equal(view.getUint32(0, true), 0x04034b50);
  // End of central directory signature PK\x05\x06 at tail - 22
  assert.equal(view.getUint32(zip.byteLength - 22, true), 0x06054b50);
  // Entry count = 2
  assert.equal(view.getUint16(zip.byteLength - 12, true), 2);
});

test('horizontalDistance and coordinate formatters compute expected output', () => {
  assert.equal(horizontalDistance({ x: 0, z: 0 }, { x: 300, z: 400 }), 500);

  const village = WORLD_STRUCTURES[0];
  assert.equal(
    formatCoordinates(village, 'xyz'),
    `${village.x} ${village.y} ${village.z}`
  );
  assert.equal(
    formatCoordinates(village, 'tp'),
    `/tp @s ${village.x} ${village.y} ${village.z}`
  );
  assert.ok(
    formatCoordinates(village, 'xaero').startsWith(`xaero-waypoint:${village.name}:`)
  );
});

test('filterStructures filters accurately by dimension, category, and search text', () => {
  const netherOnly = filterStructures(WORLD_STRUCTURES, 'the_nether', '', 'all');
  assert.ok(netherOnly.length >= 3);
  assert.ok(netherOnly.every((s) => s.dimension === 'the_nether'));

  const ancientSearch = filterStructures(WORLD_STRUCTURES, 'overworld', 'ancient', 'all');
  assert.equal(ancientSearch.length, 1);
  assert.equal(ancientSearch[0].id, 'ov-ancient-city');
});

test('formatXaeroWaypointFile outputs valid Xaero waypoint lines', () => {
  const txt = formatXaeroWaypointFile([
    {
      id: 'wp-1',
      name: 'Ancient City',
      initials: 'AC',
      x: -368,
      y: -51,
      z: -288,
      dimension: 'overworld',
      colorIndex: 3,
      temporary: false,
      disabled: false,
      createdAt: '2026-11-30T10:00:00Z',
    },
  ]);
  assert.ok(txt.includes('waypoint:Ancient City:AC:-368:-51:-288:3:false:0:gui.xaero_default'));
});

test('generateFabric262ModFiles targets Minecraft 26.2, Java 25, GuiGraphicsExtractor, and Shift+M', () => {
  const files = generateFabric262ModFiles({
    ...DEFAULT_MOD_CONFIG,
    scanRadiusChunks: 128,
    defaultCoordFormat: 'tp',
  });

  const byPath = new Map(files.map((f) => [f.path, f.content]));
  assert.ok(byPath.get('gradle.properties')?.includes('minecraft_version=26.2'));
  assert.ok(byPath.get('gradle.properties')?.includes('fabric_loom_version=1.17-SNAPSHOT'));
  assert.ok(byPath.get('build.gradle')?.includes('JavaLanguageVersion.of(25)'));
  assert.ok(byPath.get('build.gradle')?.includes("id 'net.fabricmc.fabric-loom'"));
  assert.ok(byPath.get('build.gradle')?.includes('implementation "net.fabricmc:fabric-loader:'));
  assert.ok(!byPath.get('build.gradle')?.includes('modImplementation "'));

  const locator = byPath.get('src/main/java/com/structureatlas/client/world/ClientSeedStructureLocator.java');
  assert.ok(locator?.includes('XoroshiroRandomSource'));
  assert.ok(locator?.includes('NormalNoise.create'));
  assert.ok(locator?.includes('10387312')); // Village salt
  assert.ok(locator?.includes('94251327')); // Trial chambers salt
  assert.ok(locator?.includes('scanStrongholds'));
  assert.ok(locator?.includes('sampleBiomeMapColor'));
  assert.ok(locator?.includes('fillBiomeTileBuffer'));
  assert.ok(locator?.includes('minecraft:ridge'));
  assert.ok(locator?.includes('Math.clamp(chunkRadius, 16, 1024)'));

  const screen = byPath.get('src/main/java/com/structureatlas/client/ui/StructureMapScreen.java');
  assert.ok(screen?.includes('GuiGraphicsExtractor'));
  assert.ok(screen?.includes('extractBackground'));
  assert.ok(screen?.includes('extractRenderState'));
  assert.ok(screen?.includes('renderBiomeTerrainBackground'));
  assert.ok(screen?.includes('graphics.text('));
  assert.ok(!screen?.includes('graphics.drawString('));
  assert.ok(screen?.includes('MouseButtonEvent'));
  assert.ok(screen?.includes('KeyEvent'));
  assert.ok(screen?.includes('seedBox'));
  assert.ok(screen?.includes('applySeedInput'));
  assert.ok(screen?.includes('renderFilterPanel'));
  assert.ok(screen?.includes('handleFilterPanelClick'));
  assert.ok(screen?.includes('VanillaUiTheme.SLOT_FRAME_SPRITE'));
  assert.ok(screen?.includes('VanillaUiTheme.mapBackdropColor()'));
  assert.ok(screen?.includes('drawPlayerMarker'));
  assert.ok(screen?.includes('drawLootedBadge'));
  assert.ok(screen?.includes('drawScaledItem'));
  assert.ok(screen?.includes('drawHoverTooltipCard'));
  assert.ok(screen?.includes('drawMapHudOverlays'));
  assert.ok(screen?.includes('MIN_ZOOM = 0.008'));
  assert.ok(screen?.includes('MAX_DYNAMIC_SCAN_CHUNKS = 1024'));
  assert.ok(screen?.includes('ensureStructuresCoverViewport'));
  assert.ok(screen?.includes('toggleSelectedLooted'));
  assert.ok(screen?.includes('broadcastAllLootedToServer'));

  const lootSync = byPath.get('src/main/java/com/structureatlas/client/sync/LootSyncManager.java');
  assert.ok(lootSync?.includes('ClientReceiveMessageEvents.CHAT'));
  assert.ok(lootSync?.includes('ClientReceiveMessageEvents.GAME'));
  assert.ok(lootSync?.includes('broadcastLootChange'));
  assert.ok(lootSync?.includes('broadcastAllLooted'));
  assert.ok(lootSync?.includes('sendChat('));

  const icons = byPath.get('src/main/java/com/structureatlas/client/ui/VanillaStructureIcons.java');
  assert.ok(!icons?.includes('textures/map/decorations/'));
  assert.ok(icons?.includes('new ItemStack(Items.EMERALD)'));
  assert.ok(icons?.includes('new ItemStack(Items.PRISMARINE_CRYSTALS)'));
  assert.ok(icons?.includes('new ItemStack(Items.TRIAL_KEY)'));
  assert.ok(icons?.includes('new ItemStack(Items.TOTEM_OF_UNDYING)'));
  assert.ok(icons?.includes('Items.ECHO_SHARD'));
  assert.ok(icons?.includes('Items.ENDER_EYE'));

  const client = byPath.get('src/main/java/com/structureatlas/client/StructureAtlasClient.java');
  assert.ok(client?.includes('KeyMappingHelper.registerKeyMapping'));
  assert.ok(client?.includes('GLFW.GLFW_KEY_M'));
  assert.ok(client?.includes('client.hasShiftDown()'));
  assert.ok(client?.includes('client.gui.setScreen('));
  assert.ok(client?.includes('SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT'));
  assert.ok(client?.includes('ClientTickEvents.START_CLIENT_TICK'));
  assert.ok(client?.includes('ScreenEvents.AFTER_INIT'));
  assert.ok(client?.includes('LootSyncManager.register()'));
  assert.ok(client?.includes('isXaeroScreen'));
  assert.ok(client?.includes('suppressConflictingKeyMappings'));
  assert.ok(!client?.includes('ClientPlayNetworking'));

  const modJson = byPath.get('src/main/resources/fabric.mod.json');
  assert.ok(!modJson?.includes('icon.png'));
  assert.ok(modJson?.includes('"environment": "client"'));

  const config = byPath.get('src/main/java/com/structureatlas/config/StructureAtlasConfig.java');
  assert.ok(config?.includes('scanRadiusChunks = 128;'));
  assert.ok(config?.includes('copyFormat = "tp";'));
  assert.ok(config?.includes('worldSeeds'));
  assert.ok(config?.includes('hiddenStructureTypes'));
  assert.ok(config?.includes('lootedStructures'));
  assert.ok(config?.includes('hideLootedStructures'));

  const readme = byPath.get('README.md');
  assert.ok(readme?.includes('# Structure Atlas'));
  assert.ok(readme?.includes('## Map generation'));
  assert.ok(readme?.includes('## Structure location'));
  assert.ok(readme?.includes('## FAQ'));
  assert.ok(readme?.includes('GPL-3.0'));

  assert.ok(modJson?.includes('"license": "GPL-3.0"'));
  const license = byPath.get('LICENSE');
  assert.ok(license?.includes('GNU GENERAL PUBLIC LICENSE'));
  assert.ok(license?.includes('Version 3, 29 June 2007'));
});
