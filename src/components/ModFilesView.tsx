import React, { useMemo, useState } from 'react';
import { Check, Copy, FileCode2, RotateCcw } from 'lucide-react';
import {
  DEFAULT_MOD_CONFIG,
  GeneratedModFile,
  ModConfigOptions,
} from '../data/fabricModGenerator';
import type { CoordFormat } from '../data/worldStructures';

interface ModFilesViewProps {
  config: ModConfigOptions;
  onConfigChange: (next: ModConfigOptions) => void;
  files: GeneratedModFile[];
}

export const ModFilesView: React.FC<ModFilesViewProps> = ({
  config,
  onConfigChange,
  files,
}) => {
  const [selectedPath, setSelectedPath] = useState<string>(
    files[0]?.path ?? 'gradle.properties'
  );
  const [copiedPath, setCopiedPath] = useState<string | null>(null);

  const activeFile = useMemo(
    () => files.find((f) => f.path === selectedPath) ?? files[0],
    [files, selectedPath]
  );

  const handleCopyFile = async () => {
    if (!activeFile) return;
    try {
      await navigator.clipboard.writeText(activeFile.content);
    } catch {
      // Clipboard fallback
    }
    setCopiedPath(activeFile.path);
    setTimeout(() => setCopiedPath(null), 1800);
  };

  return (
    <div className="space-y-6">
      {/* Live Mod Configuration Strip */}
      <div className="rounded-xl border border-[#252A33] bg-[#16191F] p-5">
        <div className="flex flex-wrap items-center justify-between gap-4 mb-4">
          <div>
            <h1 className="text-lg font-semibold text-white tracking-tight">
              Fabric 26.2 Mod Project &amp; Configuration
            </h1>
            <p className="text-xs text-[#9AA3B2] mt-0.5">
              Changes below regenerate the Java sources, keybind registration, and downloadable Gradle project immediately.
            </p>
          </div>
          <button
            type="button"
            onClick={() => onConfigChange(DEFAULT_MOD_CONFIG)}
            className="px-3.5 py-2 text-xs font-medium rounded-lg border border-[#2F3643] bg-[#1C212B] text-[#E8ECF2] hover:bg-[#252C38] transition-colors inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            Reset Defaults
          </button>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-4 pt-3 border-t border-[#232832]">
          <div>
            <label
              htmlFor="cfg-key"
              className="block text-xs font-medium text-[#9AA3B2] mb-1.5"
            >
              Default Keybind
            </label>
            <div className="flex items-center gap-2">
              <label className="inline-flex items-center gap-1.5 text-xs text-[#E8ECF2] cursor-pointer whitespace-nowrap">
                <input
                  type="checkbox"
                  checked={config.requireShift}
                  onChange={(e) =>
                    onConfigChange({ ...config, requireShift: e.target.checked })
                  }
                  className="accent-[#3B9A62]"
                />
                Shift +
              </label>
              <input
                id="cfg-key"
                type="text"
                maxLength={1}
                value={config.defaultKey}
                onChange={(e) =>
                  onConfigChange({
                    ...config,
                    defaultKey: e.target.value.toUpperCase() || 'M',
                  })
                }
                className="w-12 px-2 py-1.5 text-xs font-mono text-center rounded-md bg-[#101318] border border-[#2D3440] text-white focus:border-[#3B9A62] focus:outline-none"
              />
            </div>
          </div>

          <div>
            <label
              htmlFor="cfg-radius"
              className="block text-xs font-medium text-[#9AA3B2] mb-1.5"
            >
              Scan Radius (chunks)
            </label>
            <input
              id="cfg-radius"
              type="number"
              min={16}
              max={160}
              step={8}
              value={config.scanRadiusChunks}
              onChange={(e) =>
                onConfigChange({
                  ...config,
                  scanRadiusChunks: Math.max(
                    16,
                    Math.min(160, Number(e.target.value) || 96)
                  ),
                })
              }
              className="w-full px-2.5 py-1.5 text-xs font-mono tabular-nums rounded-md bg-[#101318] border border-[#2D3440] text-white focus:border-[#3B9A62] focus:outline-none"
            />
          </div>

          <div>
            <label
              htmlFor="cfg-coord-format"
              className="block text-xs font-medium text-[#9AA3B2] mb-1.5"
            >
              Default Copy Format
            </label>
            <select
              id="cfg-coord-format"
              value={config.defaultCoordFormat}
              onChange={(e) =>
                onConfigChange({
                  ...config,
                  defaultCoordFormat: e.target.value as CoordFormat,
                })
              }
              className="w-full px-2.5 py-1.5 text-xs font-mono rounded-md bg-[#101318] border border-[#2D3440] text-white focus:border-[#3B9A62] focus:outline-none"
            >
              <option value="xyz">Raw X Y Z</option>
              <option value="tp">/tp @s X Y Z</option>
              <option value="xaero">Xaero Share Line</option>
            </select>
          </div>

          <div className="flex flex-col justify-end pb-1">
            <label className="inline-flex items-center gap-2 text-xs text-[#E8ECF2] cursor-pointer">
              <input
                type="checkbox"
                checked={config.autoDetectDarkModePack}
                onChange={(e) =>
                  onConfigChange({
                    ...config,
                    autoDetectDarkModePack: e.target.checked,
                  })
                }
                className="accent-[#3B9A62]"
              />
              Auto-detect dark packs
            </label>
          </div>

          <div className="flex flex-col justify-end pb-1">
            <label className="inline-flex items-center gap-2 text-xs text-[#E8ECF2] cursor-pointer">
              <input
                type="checkbox"
                checked={config.xaeroTemporaryByDefault}
                onChange={(e) =>
                  onConfigChange({
                    ...config,
                    xaeroTemporaryByDefault: e.target.checked,
                  })
                }
                className="accent-[#3B9A62]"
              />
              Temporary waypoints
            </label>
          </div>
        </div>
      </div>

      {/* Two-Pane Project File Explorer */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        <nav
          aria-label="Mod source files"
          className="lg:col-span-4 rounded-xl border border-[#252A33] bg-[#16191F] overflow-hidden"
        >
          <div className="px-4 py-3 border-b border-[#252A33] text-xs font-medium text-[#9AA3B2] flex items-center justify-between">
            <span>Project Tree</span>
            <span className="font-mono tabular-nums">{files.length} files</span>
          </div>
          <div className="divide-y divide-[#20252E] max-h-[560px] overflow-y-auto">
            {files.map((file) => {
              const isSelected = activeFile?.path === file.path;
              const shortName = file.path.split('/').pop() ?? file.path;
              const dirPrefix = file.path.includes('/')
                ? file.path.slice(0, file.path.lastIndexOf('/'))
                : '';
              return (
                <button
                  key={file.path}
                  type="button"
                  onClick={() => setSelectedPath(file.path)}
                  className={`w-full text-left px-3.5 py-2.5 transition-colors flex items-start gap-2.5 ${
                    isSelected
                      ? 'bg-[#212834] text-white'
                      : 'text-[#B5BDCB] hover:bg-[#1C212A] hover:text-white'
                  }`}
                >
                  <FileCode2
                    className={`w-4 h-4 mt-0.5 shrink-0 ${
                      isSelected ? 'text-[#55D162]' : 'text-[#6E7787]'
                    }`}
                  />
                  <div className="min-w-0">
                    <div className="font-mono text-xs font-medium truncate">
                      {shortName}
                    </div>
                    {dirPrefix && (
                      <div className="font-mono text-[11px] text-[#7D8696] truncate">
                        {dirPrefix}
                      </div>
                    )}
                  </div>
                </button>
              );
            })}
          </div>
        </nav>

        <div className="lg:col-span-8 rounded-xl border border-[#252A33] bg-[#12151B] overflow-hidden">
          {activeFile && (
            <>
              <div className="px-4 py-3 border-b border-[#252A33] bg-[#16191F] flex flex-wrap items-center justify-between gap-3">
                <div className="min-w-0">
                  <div className="font-mono text-xs font-semibold text-white truncate">
                    {activeFile.path}
                  </div>
                  <div className="text-xs text-[#9AA3B2] mt-0.5">
                    {activeFile.summary}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={handleCopyFile}
                  className="px-3 py-1.5 text-xs font-medium rounded-md border border-[#2F3643] bg-[#1C212B] text-[#E8ECF2] hover:bg-[#252C38] transition-colors inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
                >
                  {copiedPath === activeFile.path ? (
                    <>
                      <Check className="w-3.5 h-3.5 text-[#55D162]" />
                      Copied
                    </>
                  ) : (
                    <>
                      <Copy className="w-3.5 h-3.5" />
                      Copy File
                    </>
                  )}
                </button>
              </div>
              <pre className="p-4 overflow-x-auto max-h-[560px] text-xs leading-relaxed font-mono text-[#D5DCE6] tabular-nums">
                <code>{activeFile.content}</code>
              </pre>
            </>
          )}
        </div>
      </div>
    </div>
  );
};
