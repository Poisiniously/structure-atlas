import React, { useState } from 'react';
import { Check, Copy, Download, Eye, EyeOff, Trash2 } from 'lucide-react';
import {
  DIMENSION_META,
  XaeroWaypoint,
  formatXaeroWaypointFile,
  getXaeroColorHex,
} from '../data/worldStructures';

interface WaypointsViewProps {
  waypoints: XaeroWaypoint[];
  onToggleWaypoint: (id: string) => void;
  onDeleteWaypoint: (id: string) => void;
  onGoToMap: () => void;
}

export const WaypointsView: React.FC<WaypointsViewProps> = ({
  waypoints,
  onToggleWaypoint,
  onDeleteWaypoint,
  onGoToMap,
}) => {
  const [copied, setCopied] = useState(false);

  const xaeroTxt = formatXaeroWaypointFile(waypoints);

  const handleCopyTxt = async () => {
    try {
      await navigator.clipboard.writeText(xaeroTxt);
    } catch {
      // Clipboard fallback in restricted sandboxes
    }
    setCopied(true);
    setTimeout(() => setCopied(false), 1800);
  };

  const handleDownloadTxt = () => {
    const blob = new Blob([xaeroTxt], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'mw$default_1.txt';
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-[#252A33] pb-4">
        <div>
          <h1 className="text-xl font-semibold text-white tracking-tight">
            Xaero&apos;s Minimap Waypoints
          </h1>
          <p className="text-sm text-[#9AA3B2] mt-1">
            Waypoints created from the Structure Map preview sync directly into Xaero&apos;s standard waypoint set format.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <button
            type="button"
            disabled={waypoints.length === 0}
            onClick={handleCopyTxt}
            className="px-3.5 py-2 text-xs font-medium rounded-lg border border-[#2F3643] bg-[#181C23] text-[#E8ECF2] hover:bg-[#222833] disabled:opacity-40 transition-colors inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
          >
            {copied ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
            {copied ? 'Copied Xaero Format' : 'Copy Xaero .txt'}
          </button>
          <button
            type="button"
            disabled={waypoints.length === 0}
            onClick={handleDownloadTxt}
            className="px-3.5 py-2 text-xs font-medium rounded-lg bg-[#3B9A62] text-white hover:bg-[#338755] disabled:opacity-40 transition-colors inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
          >
            <Download className="w-3.5 h-3.5" />
            Export Waypoints
          </button>
        </div>
      </div>

      {waypoints.length === 0 ? (
        <div className="rounded-xl border border-[#252A33] bg-[#16191F] p-12 text-center">
          <h2 className="text-base font-semibold text-white">No Xaero waypoints set yet</h2>
          <p className="text-sm text-[#9AA3B2] mt-1.5 max-w-md mx-auto">
            Open the Structure Map preview, click any structure marker, and select Set Xaero Waypoint to populate your active waypoint list.
          </p>
          <button
            type="button"
            onClick={onGoToMap}
            className="mt-5 px-4 py-2 text-xs font-medium rounded-lg bg-[#3B9A62] text-white hover:bg-[#338755] transition-colors"
          >
            Open Map Preview
          </button>
        </div>
      ) : (
        <div className="rounded-xl border border-[#252A33] bg-[#16191F] overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-[#252A33] text-xs font-medium text-[#8F98A8] bg-[#13161B]">
                  <th className="py-3 px-4">Waypoint</th>
                  <th className="py-3 px-4">Dimension</th>
                  <th className="py-3 px-4 text-right">X</th>
                  <th className="py-3 px-4 text-right">Y</th>
                  <th className="py-3 px-4 text-right">Z</th>
                  <th className="py-3 px-4">Type</th>
                  <th className="py-3 px-4 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#222730] text-sm">
                {waypoints.map((wp) => (
                  <tr
                    key={wp.id}
                    className={`hover:bg-[#1B2028] transition-colors ${
                      wp.disabled ? 'opacity-55' : ''
                    }`}
                  >
                    <td className="py-3 px-4">
                      <div className="flex items-center gap-2.5">
                        <span
                          className="inline-flex items-center justify-center w-6 h-6 text-[11px] font-mono font-bold text-black border border-black shrink-0"
                          style={{ backgroundColor: getXaeroColorHex(wp.colorIndex) }}
                        >
                          {wp.initials}
                        </span>
                        <span className="font-medium text-[#E8ECF2]">{wp.name}</span>
                      </div>
                    </td>
                    <td className="py-3 px-4 text-xs text-[#9AA3B2]">
                      {DIMENSION_META[wp.dimension].label}
                    </td>
                    <td className="py-3 px-4 text-right font-mono text-xs text-[#DCE1EA] tabular-nums">
                      {wp.x}
                    </td>
                    <td className="py-3 px-4 text-right font-mono text-xs text-[#DCE1EA] tabular-nums">
                      {wp.y}
                    </td>
                    <td className="py-3 px-4 text-right font-mono text-xs text-[#DCE1EA] tabular-nums">
                      {wp.z}
                    </td>
                    <td className="py-3 px-4 text-xs text-[#9AA3B2]">
                      {wp.temporary ? 'Temporary' : 'Permanent'}
                      {wp.disabled ? ' · Hidden' : ''}
                    </td>
                    <td className="py-3 px-4 text-right">
                      <div className="inline-flex items-center gap-1.5">
                        <button
                          type="button"
                          aria-label={`${wp.disabled ? 'Show' : 'Hide'} waypoint ${wp.name}`}
                          onClick={() => onToggleWaypoint(wp.id)}
                          className="p-1.5 rounded-md border border-[#2D3440] text-[#CBD2DE] hover:bg-[#252B36] transition-colors"
                        >
                          {wp.disabled ? (
                            <EyeOff className="w-3.5 h-3.5" />
                          ) : (
                            <Eye className="w-3.5 h-3.5" />
                          )}
                        </button>
                        <button
                          type="button"
                          aria-label={`Delete waypoint ${wp.name}`}
                          onClick={() => onDeleteWaypoint(wp.id)}
                          className="p-1.5 rounded-md border border-[#2D3440] text-[#E57373] hover:bg-[#2A1D20] transition-colors"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
};
