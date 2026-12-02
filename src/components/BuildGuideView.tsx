import React from 'react';
import { Download } from 'lucide-react';

interface BuildGuideViewProps {
  modId: string;
  modVersion: string;
  keybindLabel: string;
  onDownloadZip: () => void;
}

export const BuildGuideView: React.FC<BuildGuideViewProps> = ({
  modId,
  modVersion,
  keybindLabel,
  onDownloadZip,
}) => {
  return (
    <div className="max-w-4xl space-y-8">
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-[#252A33] pb-5">
        <div>
          <h1 className="text-2xl font-semibold text-white tracking-tight">
            Building &amp; Installing for Minecraft 26.2 Fabric
          </h1>
          <p className="text-sm text-[#9AA3B2] mt-1.5">
            Minecraft 26.2 uses unobfuscated Mojang mappings natively, Fabric Loom 1.17, Gradle 9.5.1, and Java 25.
          </p>
        </div>
        <button
          type="button"
          onClick={onDownloadZip}
          className="px-4 py-2 text-xs font-medium rounded-lg bg-[#3B9A62] text-white hover:bg-[#338755] transition-colors inline-flex items-center gap-2 whitespace-nowrap shrink-0"
        >
          <Download className="w-3.5 h-3.5" />
          Download Mod (.zip)
        </button>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        <section className="rounded-xl border border-[#252A33] bg-[#16191F] p-5 space-y-3">
          <h2 className="text-base font-semibold text-white">01. Toolchain Requirements</h2>
          <dl className="space-y-2 text-sm">
            <div className="flex justify-between gap-4 py-1.5 border-b border-[#232832]">
              <dt className="text-[#9AA3B2]">Minecraft</dt>
              <dd className="font-mono text-[#E8ECF2] tabular-nums">26.2 (unobfuscated)</dd>
            </div>
            <div className="flex justify-between gap-4 py-1.5 border-b border-[#232832]">
              <dt className="text-[#9AA3B2]">JDK</dt>
              <dd className="font-mono text-[#E8ECF2] tabular-nums">Java 25 (Temurin 25)</dd>
            </div>
            <div className="flex justify-between gap-4 py-1.5 border-b border-[#232832]">
              <dt className="text-[#9AA3B2]">Fabric Loader</dt>
              <dd className="font-mono text-[#E8ECF2] tabular-nums">0.19.3+</dd>
            </div>
            <div className="flex justify-between gap-4 py-1.5 border-b border-[#232832]">
              <dt className="text-[#9AA3B2]">Fabric API</dt>
              <dd className="font-mono text-[#E8ECF2] tabular-nums">0.155.2+26.2</dd>
            </div>
            <div className="flex justify-between gap-4 py-1.5 border-b border-[#232832]">
              <dt className="text-[#9AA3B2]">Side</dt>
              <dd className="font-mono text-[#E8ECF2]">100% Client-Side (Seed Input)</dd>
            </div>
            <div className="flex justify-between gap-4 py-1.5">
              <dt className="text-[#9AA3B2]">Xaero&apos;s Minimap</dt>
              <dd className="font-mono text-[#E8ECF2]">Optional (soft bridge)</dd>
            </div>
          </dl>
        </section>

        <section className="rounded-xl border border-[#252A33] bg-[#16191F] p-5 space-y-3">
          <h2 className="text-base font-semibold text-white">02. Compile the Mod JAR</h2>
          <p className="text-sm text-[#9AA3B2] leading-relaxed">
            Unzip the downloaded project, initialize the Gradle 9.5.1 wrapper if needed, and build the JAR with Java 25:
          </p>
          <pre className="p-3.5 rounded-lg bg-[#0F1217] border border-[#242933] font-mono text-xs text-[#DCE1EA] overflow-x-auto leading-relaxed">
{`unzip ${modId}-26.2-fabric.zip -d ${modId}
cd ${modId}
gradle wrapper --gradle-version 9.5.1
./gradlew build`}
          </pre>
          <p className="text-xs text-[#9AA3B2]">
            Output artifact:{' '}
            <code className="text-[#E8ECF2]">
              build/libs/{modId}-{modVersion}.jar
            </code>
          </p>
        </section>
      </div>

      <section className="rounded-xl border border-[#252A33] bg-[#16191F] p-5 space-y-4">
        <h2 className="text-base font-semibold text-white">
          03. 100% Vanilla Assets &amp; Automatic Dark Mode Pack Support (Zero Custom PNGs)
        </h2>
        <div className="grid grid-cols-1 md:grid-cols-3 gap-5 text-sm text-[#9AA3B2] leading-relaxed">
          <div>
            <div className="font-medium text-[#E8ECF2] mb-1">Vanilla GUI Sprites &amp; Widgets</div>
            <p>
              Renders purely with built-in <code className="font-mono text-xs text-[#CBD2DE]">minecraft:popup/background</code>, <code className="font-mono text-xs text-[#CBD2DE]">widget/slot_frame</code>, <code className="font-mono text-xs text-[#CBD2DE]">menu_list_background.png</code>, <code className="font-mono text-xs text-[#CBD2DE]">header_separator.png</code>, <code className="font-mono text-xs text-[#CBD2DE]">icon/search</code>, and native <code className="font-mono text-xs text-[#CBD2DE]">Button</code>/<code className="font-mono text-xs text-[#CBD2DE]">Checkbox</code> widgets.
            </p>
          </div>
          <div>
            <div className="font-medium text-[#E8ECF2] mb-1">Vanilla Explorer Map &amp; Item Icons</div>
            <p>
              <code className="font-mono text-xs text-[#CBD2DE]">VanillaStructureIcons</code> uses official <code className="font-mono text-xs text-[#CBD2DE]">textures/map/decorations/*.png</code> (<code className="font-mono text-xs text-[#CBD2DE]">village_plains</code>, <code className="font-mono text-xs text-[#CBD2DE]">trial_chambers</code>, <code className="font-mono text-xs text-[#CBD2DE]">monument</code>, <code className="font-mono text-xs text-[#CBD2DE]">woodland_mansion</code>, <code className="font-mono text-xs text-[#CBD2DE]">player</code>, <code className="font-mono text-xs text-[#CBD2DE]">target_x</code>) and native <code className="font-mono text-xs text-[#CBD2DE]">ItemStack</code> sprites plus vanilla <code className="font-mono text-xs text-[#CBD2DE]">SoundEvents</code>.
            </p>
          </div>
          <div>
            <div className="font-medium text-[#E8ECF2] mb-1">Automatic Luminance Ink Shift</div>
            <p>
              On every resource reload, <code className="font-mono text-xs text-[#CBD2DE]">VanillaUiTheme</code> probes the active pack&apos;s <code className="font-mono text-xs text-[#CBD2DE]">popup/background.png</code> luminance (&lt; 0.42 switches text from <code className="font-mono text-xs text-[#CBD2DE]">#404040</code> to <code className="font-mono text-xs text-[#CBD2DE]">#E4E7EC</code>), and binds cleanly to <span className="font-mono text-[#E8ECF2]">{keybindLabel}</span>.
            </p>
          </div>
        </div>
      </section>
    </div>
  );
};
