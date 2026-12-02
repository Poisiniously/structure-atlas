import { useMemo, useState } from 'react';
import { Download } from 'lucide-react';
import {
  CoordFormat,
  DimensionId,
  ResourcePackTheme,
  WorldStructure,
  XaeroWaypoint,
} from './data/worldStructures';
import {
  DEFAULT_MOD_CONFIG,
  ModConfigOptions,
  generateFabric262ModFiles,
} from './data/fabricModGenerator';
import { buildZipArchive } from './utils/zipBuilder';
import { MapPreviewView } from './components/MapPreviewView';
import { WaypointsView } from './components/WaypointsView';
import { ModFilesView } from './components/ModFilesView';
import { BuildGuideView } from './components/BuildGuideView';

type ActiveTab = 'preview' | 'waypoints' | 'files' | 'guide';

const INITIAL_WAYPOINTS: XaeroWaypoint[] = [
  {
    id: 'wp-seed-village',
    structureId: 'ov-village-plains',
    name: 'Plains Village',
    initials: 'V',
    x: 248,
    y: 68,
    z: -144,
    dimension: 'overworld',
    colorIndex: 10,
    temporary: false,
    disabled: false,
    createdAt: '2026-11-30T10:00:00Z',
  },
];

export default function App() {
  const [activeTab, setActiveTab] = useState<ActiveTab>('preview');
  const [dimension, setDimension] = useState<DimensionId>('overworld');
  const [theme, setTheme] = useState<ResourcePackTheme>('vanilla');
  const [modConfig, setModConfig] = useState<ModConfigOptions>(DEFAULT_MOD_CONFIG);
  const [waypoints, setWaypoints] = useState<XaeroWaypoint[]>(INITIAL_WAYPOINTS);
  const [downloadNotice, setDownloadNotice] = useState<string | null>(null);

  const generatedFiles = useMemo(
    () => generateFabric262ModFiles(modConfig),
    [modConfig]
  );

  const keybindLabel = `${modConfig.requireShift ? 'Shift + ' : ''}${modConfig.defaultKey.toUpperCase()}`;

  const handleCoordFormatChange = (fmt: CoordFormat) => {
    setModConfig((prev) => ({ ...prev, defaultCoordFormat: fmt }));
  };

  const handleAddWaypoint = (
    structure: WorldStructure,
    colorIndex: number,
    temporary: boolean
  ) => {
    setWaypoints((prev) => {
      const existing = prev.find((w) => w.structureId === structure.id);
      if (existing) {
        return prev.map((w) =>
          w.structureId === structure.id
            ? { ...w, colorIndex, temporary, disabled: false }
            : w
        );
      }
      return [
        {
          id: `wp-${structure.id}-${Date.now()}`,
          structureId: structure.id,
          name: structure.name,
          initials: structure.symbol,
          x: structure.x,
          y: structure.y,
          z: structure.z,
          dimension: structure.dimension,
          colorIndex,
          temporary,
          disabled: false,
          createdAt: new Date().toISOString(),
        },
        ...prev,
      ];
    });
  };

  const handleRemoveWaypointByStructureId = (structureId: string) => {
    setWaypoints((prev) => prev.filter((w) => w.structureId !== structureId));
  };

  const handleToggleWaypoint = (id: string) => {
    setWaypoints((prev) =>
      prev.map((w) => (w.id === id ? { ...w, disabled: !w.disabled } : w))
    );
  };

  const handleDeleteWaypoint = (id: string) => {
    setWaypoints((prev) => prev.filter((w) => w.id !== id));
  };

  const handleDownloadZip = () => {
    const zipBytes = buildZipArchive(
      generatedFiles.map((f) => ({ path: f.path, content: f.content }))
    );
    const blob = new Blob([zipBytes.slice().buffer], { type: 'application/zip' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${modConfig.modId}-26.2-fabric.zip`;
    a.click();
    URL.revokeObjectURL(url);
    setDownloadNotice(`Downloaded ${modConfig.modId}-26.2-fabric.zip (${generatedFiles.length} files)`);
    setTimeout(() => setDownloadNotice(null), 3500);
  };

  return (
    <div className="min-h-screen bg-[#111317] text-[#E8ECF2] flex flex-col">
      {/* Strict 3-Zone Top Bar Contract */}
      <header className="sticky top-0 z-30 border-b border-[#222730] bg-[#111317]/95 backdrop-blur-sm">
        <div className="max-w-[1400px] mx-auto px-6 h-16 flex items-center justify-between gap-8">
          {/* Zone 1: Single-element brand wordmark */}
          <button
            type="button"
            onClick={() => setActiveTab('preview')}
            className="font-display text-lg font-bold tracking-tight text-white whitespace-nowrap shrink-0 focus-visible:outline-2 focus-visible:outline-[#3B9A62]"
          >
            Structure Atlas
          </button>

          {/* Zone 2: Clean single-line navigation links */}
          <nav
            aria-label="Primary workspace sections"
            className="flex items-center gap-6 overflow-x-auto"
          >
            {(
              [
                { id: 'preview', label: 'Map Preview' },
                { id: 'waypoints', label: `Waypoints (${waypoints.length})` },
                { id: 'files', label: 'Mod Files' },
                { id: 'guide', label: 'Build Guide' },
              ] as { id: ActiveTab; label: string }[]
            ).map((tab) => {
              const active = activeTab === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setActiveTab(tab.id)}
                  className={`py-5 text-sm font-medium border-b-2 transition-colors whitespace-nowrap shrink-0 ${
                    active
                      ? 'border-[#3B9A62] text-white'
                      : 'border-transparent text-[#9AA3B2] hover:text-white'
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </nav>

          {/* Zone 3: Single Primary Action */}
          <div className="shrink-0">
            <button
              type="button"
              onClick={handleDownloadZip}
              className="px-4 py-2 text-xs font-semibold rounded-lg bg-[#3B9A62] text-white hover:bg-[#338755] transition-colors inline-flex items-center gap-2 whitespace-nowrap shrink-0"
            >
              <Download className="w-3.5 h-3.5" />
              Download Mod (.zip)
            </button>
          </div>
        </div>
      </header>

      {/* Main Workspace */}
      <main className="flex-1 max-w-[1400px] w-full mx-auto px-6 py-6 space-y-6">
        {/* Compact Unboxed Metadata Header */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-2 text-xs text-[#8F98A8] font-mono tabular-nums">
            <span className="text-[#CBD2DE]">Minecraft 26.2</span>
            <span aria-hidden="true">·</span>
            <span>Fabric Loader 0.19.3</span>
            <span aria-hidden="true">·</span>
            <span>Java 25</span>
            <span aria-hidden="true">·</span>
            <span>Keybind: {keybindLabel}</span>
            <span aria-hidden="true">·</span>
            <span>Xaero&apos;s Minimap Bridge</span>
          </div>

          {downloadNotice && (
            <div
              role="status"
              className="text-xs font-mono text-[#5AD68B]"
            >
              {downloadNotice}
            </div>
          )}
        </div>

        {activeTab === 'preview' && (
          <MapPreviewView
            dimension={dimension}
            onDimensionChange={setDimension}
            theme={theme}
            onThemeChange={setTheme}
            coordFormat={modConfig.defaultCoordFormat}
            onCoordFormatChange={handleCoordFormatChange}
            waypoints={waypoints}
            onAddWaypoint={handleAddWaypoint}
            onRemoveWaypointByStructureId={handleRemoveWaypointByStructureId}
            defaultKey={modConfig.defaultKey}
            requireShift={modConfig.requireShift}
            keybindLabel={keybindLabel}
          />
        )}

        {activeTab === 'waypoints' && (
          <WaypointsView
            waypoints={waypoints}
            onToggleWaypoint={handleToggleWaypoint}
            onDeleteWaypoint={handleDeleteWaypoint}
            onGoToMap={() => setActiveTab('preview')}
          />
        )}

        {activeTab === 'files' && (
          <ModFilesView
            config={modConfig}
            onConfigChange={setModConfig}
            files={generatedFiles}
          />
        )}

        {activeTab === 'guide' && (
          <BuildGuideView
            modId={modConfig.modId}
            modVersion={modConfig.modVersion}
            keybindLabel={keybindLabel}
            onDownloadZip={handleDownloadZip}
          />
        )}
      </main>
    </div>
  );
}
