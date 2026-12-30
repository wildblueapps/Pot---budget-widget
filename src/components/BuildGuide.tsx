import { useState } from 'react';
import { Check, Copy, Download, KeyRound, ShieldAlert, Smartphone, Terminal } from 'lucide-react';
import { downloadAndroidProjectZip } from '../lib/androidProjectFiles';

export function BuildGuide() {
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const copySnippet = async (id: string, text: string) => {
    await navigator.clipboard.writeText(text);
    setCopiedKey(id);
    setTimeout(() => setCopiedKey(null), 1600);
  };

  const keytoolCmd = `keytool -genkey -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias budgetwidget
base64 -w 0 release.jks > keystore_base64.txt`;

  const releaseTagCmd = `git tag v1.0.0
git push origin v1.0.0`;

  return (
    <div className="max-w-4xl mx-auto space-y-6">
      <div className="border border-[#232634] bg-[#12131A] rounded-2xl p-6 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold text-white">Ready to Compile via GitHub Actions</h2>
          <p className="text-sm text-slate-400 mt-1">
            All Gradle Kotlin DSL scripts, KSP Room entities, RemoteViews widget layouts, and signing CI live at the repository root.
          </p>
        </div>
        <button
          onClick={() => downloadAndroidProjectZip()}
          className="px-4 py-2.5 rounded-xl bg-emerald-500 text-slate-950 text-xs font-semibold hover:bg-emerald-400 transition-colors inline-flex items-center gap-2 whitespace-nowrap shrink-0"
        >
          <Download className="w-4 h-4" />
          Download Android ZIP
        </button>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        {/* Step 1: Keystore */}
        <section className="border border-[#232634] bg-[#12131A] rounded-2xl p-6 space-y-4">
          <div className="flex items-center gap-2.5">
            <KeyRound className="w-4 h-4 text-emerald-400" />
            <h3 className="text-sm font-semibold text-white">01. Generate Release Keystore</h3>
          </div>
          <p className="text-xs text-slate-400 leading-relaxed">
            Create a single upload keystore once so every sideloaded update keeps the exact same signature and upgrades cleanly without uninstalling.
          </p>
          <div className="relative bg-[#0A0B0F] border border-[#232634] rounded-xl p-3.5">
            <pre className="font-mono text-[11.5px] text-slate-200 overflow-x-auto">{keytoolCmd}</pre>
            <button
              onClick={() => copySnippet('keytool', keytoolCmd)}
              className="mt-3 text-xs text-slate-400 hover:text-white inline-flex items-center gap-1.5"
            >
              {copiedKey === 'keytool' ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
              {copiedKey === 'keytool' ? 'Copied command' : 'Copy command'}
            </button>
          </div>
        </section>

        {/* Step 2: Secrets */}
        <section className="border border-[#232634] bg-[#12131A] rounded-2xl p-6 space-y-4">
          <div className="flex items-center gap-2.5">
            <Terminal className="w-4 h-4 text-emerald-400" />
            <h3 className="text-sm font-semibold text-white">02. Add GitHub Repository Secrets</h3>
          </div>
          <p className="text-xs text-slate-400 leading-relaxed">
            In GitHub under Settings → Secrets and variables → Actions, add these four repository secrets used by <code className="text-slate-200">.github/workflows/android-release.yml</code>:
          </p>
          <div className="divide-y divide-[#232634] border border-[#232634] rounded-xl overflow-hidden text-xs">
            {[
              ['KEYSTORE_BASE64', 'Contents of keystore_base64.txt'],
              ['KEYSTORE_PASSWORD', 'Keystore password chosen in keytool'],
              ['KEY_ALIAS', 'budgetwidget (or your chosen alias)'],
              ['KEY_PASSWORD', 'Key password chosen in keytool'],
            ].map(([name, desc]) => (
              <div key={name} className="px-3.5 py-2.5 flex items-center justify-between gap-4 bg-[#0A0B0F]">
                <code className="font-mono text-emerald-300 text-[11.5px]">{name}</code>
                <span className="text-slate-400 text-right">{desc}</span>
              </div>
            ))}
          </div>
        </section>

        {/* Step 3: Tag Release */}
        <section className="border border-[#232634] bg-[#12131A] rounded-2xl p-6 space-y-4">
          <div className="flex items-center gap-2.5">
            <Smartphone className="w-4 h-4 text-emerald-400" />
            <h3 className="text-sm font-semibold text-white">03. Tag & Auto-Publish Signed APK</h3>
          </div>
          <p className="text-xs text-slate-400 leading-relaxed">
            Pushing any semantic tag triggers the release workflow, sets <code className="text-slate-200">versionCode</code> from <code className="text-slate-200">github.run_number</code>, and publishes the signed APK asset for the in-app auto-updater.
          </p>
          <div className="bg-[#0A0B0F] border border-[#232634] rounded-xl p-3.5">
            <pre className="font-mono text-[11.5px] text-slate-200">{releaseTagCmd}</pre>
            <button
              onClick={() => copySnippet('tag', releaseTagCmd)}
              className="mt-3 text-xs text-slate-400 hover:text-white inline-flex items-center gap-1.5"
            >
              {copiedKey === 'tag' ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
              {copiedKey === 'tag' ? 'Copied git commands' : 'Copy git commands'}
            </button>
          </div>
        </section>

        {/* Step 4: Android 13+ Restricted Settings */}
        <section className="border border-[#232634] bg-[#12131A] rounded-2xl p-6 space-y-4">
          <div className="flex items-center gap-2.5">
            <ShieldAlert className="w-4 h-4 text-amber-400" />
            <h3 className="text-sm font-semibold text-white">04. Android 13+ Notification Access</h3>
          </div>
          <p className="text-xs text-slate-400 leading-relaxed">
            Android restricts Notification Listener permission for sideloaded APKs by default. After installing the APK on Samsung One UI or Pixel:
          </p>
          <ol className="text-xs text-slate-300 space-y-2 list-decimal list-inside">
            <li>Open Budget Tracker → Settings → tap <strong>App Info</strong> in the Restricted Settings card.</li>
            <li>Tap the top-right menu (⋮) and choose <strong>Allow restricted settings</strong>.</li>
            <li>Return to Settings → tap <strong>Notif Access</strong> and enable Budget Tracker Bank Capture.</li>
          </ol>
        </section>
      </div>
    </div>
  );
}
