import { useMemo, useState } from 'react';
import { Check, Copy, Download, FileCode2, FolderOpen, Search } from 'lucide-react';
import {
  downloadAndroidProjectZip,
  getAndroidProjectFiles,
  type ProjectFile,
} from '../lib/androidProjectFiles';

const GROUP_ORDER = [
  'Gradle & Build',
  'GitHub Actions CI',
  'Manifest & Resources',
  'Application',
  'data/',
  'widget/',
  'overlay/',
  'service/',
  'updater/',
  'logging/',
  'ui/',
];

export function SourceExplorer() {
  const files = useMemo(() => getAndroidProjectFiles(), []);
  const [selectedPath, setSelectedPath] = useState<string>(
    () => files.find((f) => f.path.endsWith('BudgetWidgetUpdater.kt'))?.path ?? files[0]?.path ?? ''
  );
  const [query, setQuery] = useState('');
  const [copied, setCopied] = useState(false);

  const filteredFiles = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return files;
    return files.filter(
      (f) => f.path.toLowerCase().includes(q) || f.group.toLowerCase().includes(q)
    );
  }, [files, query]);

  const grouped = useMemo(() => {
    const map = new Map<string, ProjectFile[]>();
    for (const file of filteredFiles) {
      const list = map.get(file.group) ?? [];
      list.push(file);
      map.set(file.group, list);
    }
    return GROUP_ORDER.filter((g) => map.has(g)).map((g) => ({
      group: g,
      items: map.get(g)!,
    }));
  }, [filteredFiles]);

  const activeFile = files.find((f) => f.path === selectedPath) ?? filteredFiles[0];

  const handleCopy = async () => {
    if (!activeFile) return;
    await navigator.clipboard.writeText(activeFile.content);
    setCopied(true);
    setTimeout(() => setCopied(false), 1600);
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 min-h-[700px]">
      {/* Left File Tree */}
      <aside className="lg:col-span-4 xl:col-span-3 border border-[#232634] bg-[#12131A] rounded-2xl flex flex-col overflow-hidden">
        <div className="p-4 border-b border-[#232634] space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-semibold text-white">Android Project Tree</h2>
            <span className="text-xs text-slate-400 tabular-nums">{files.length} files</span>
          </div>
          <div className="relative">
            <Search className="w-3.5 h-3.5 text-slate-500 absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Filter Kotlin, XML, Gradle..."
              className="w-full bg-[#0A0B0F] border border-[#262938] rounded-lg pl-8 pr-3 py-2 text-xs text-slate-200 placeholder:text-slate-500 focus:outline-none focus:border-emerald-500/60"
            />
          </div>
        </div>

        <div className="flex-1 overflow-y-auto p-3 space-y-4 max-h-[640px]">
          {grouped.map(({ group, items }) => (
            <div key={group}>
              <div className="flex items-center gap-1.5 px-2 pb-1.5 text-xs font-semibold text-slate-400">
                <FolderOpen className="w-3.5 h-3.5 text-slate-500 shrink-0" />
                <span>{group}</span>
              </div>
              <div className="space-y-0.5">
                {items.map((file) => {
                  const fileName = file.path.split('/').pop() ?? file.path;
                  const isActive = activeFile?.path === file.path;
                  return (
                    <button
                      key={file.path}
                      onClick={() => setSelectedPath(file.path)}
                      className={`w-full text-left px-2.5 py-2 rounded-lg text-xs flex items-center gap-2 transition-colors ${
                        isActive
                          ? 'bg-emerald-500/15 text-emerald-300 font-medium'
                          : 'text-slate-300 hover:bg-white/[0.04] hover:text-white'
                      }`}
                      title={file.path}
                    >
                      <FileCode2 className="w-3.5 h-3.5 shrink-0 opacity-70" />
                      <span className="truncate font-mono text-[11.5px]">{fileName}</span>
                    </button>
                  );
                })}
              </div>
            </div>
          ))}
        </div>
      </aside>

      {/* Right Code Viewer */}
      <section className="lg:col-span-8 xl:col-span-9 border border-[#232634] bg-[#12131A] rounded-2xl flex flex-col overflow-hidden">
        {activeFile && (
          <>
            <div className="px-4 py-3 border-b border-[#232634] flex items-center justify-between gap-4 bg-[#0F1016]">
              <div className="min-w-0">
                <p className="font-mono text-xs text-slate-200 truncate">{activeFile.path}</p>
                <p className="text-[11px] text-slate-400 mt-0.5 tabular-nums">
                  {activeFile.content.split('\n').length} lines · {activeFile.language}
                </p>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                <button
                  onClick={handleCopy}
                  className="px-3 py-1.5 text-xs font-medium rounded-lg border border-[#2B2E3D] text-slate-200 hover:bg-white/[0.05] transition-colors inline-flex items-center gap-1.5 whitespace-nowrap"
                >
                  {copied ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
                  {copied ? 'Copied' : 'Copy File'}
                </button>
                <button
                  onClick={() => downloadAndroidProjectZip()}
                  className="px-3 py-1.5 text-xs font-medium rounded-lg bg-emerald-500 text-slate-950 hover:bg-emerald-400 transition-colors inline-flex items-center gap-1.5 whitespace-nowrap"
                >
                  <Download className="w-3.5 h-3.5" />
                  Export ZIP
                </button>
              </div>
            </div>

            <div className="flex-1 overflow-auto p-4 bg-[#0B0C10] max-h-[650px]">
              <pre className="text-[12px] leading-relaxed font-mono text-slate-200">
                <code>{activeFile.content}</code>
              </pre>
            </div>
          </>
        )}
      </section>
    </div>
  );
}
