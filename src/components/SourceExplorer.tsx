import React, { useMemo, useState } from 'react';
import { Check, Copy, FileCode2 } from 'lucide-react';
import { ANDROID_PROJECT_FILES, type ProjectFile } from '../data/androidProjectFiles';

const CATEGORIES: ProjectFile['category'][] = [
  'Networking & Audio',
  'Service & State',
  'Compose UI',
  'Manifest & Gradle',
];

export const SourceExplorer: React.FC = () => {
  const [selectedPath, setSelectedPath] = useState<string>(
    () =>
      ANDROID_PROJECT_FILES.find((f) => f.name === 'UdpAudioEngine.kt')?.path ??
      ANDROID_PROJECT_FILES[0]?.path ??
      ''
  );
  const [copied, setCopied] = useState(false);

  const selectedFile = useMemo(
    () => ANDROID_PROJECT_FILES.find((f) => f.path === selectedPath) ?? ANDROID_PROJECT_FILES[0],
    [selectedPath]
  );

  const handleCopy = () => {
    if (!selectedFile) return;
    void navigator.clipboard?.writeText(selectedFile.content);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1800);
  };

  return (
    <div className="grid gap-6 lg:grid-cols-[300px_minmax(0,1fr)]">
      {/* File Tree Sidebar */}
      <aside className="rounded-2xl border border-[#2B3A4D] bg-[#151E28] p-4">
        <div className="mb-3 flex items-center justify-between border-b border-[#263445] pb-2.5">
          <span className="text-xs font-semibold tracking-wide text-slate-300">
            Android Project Files
          </span>
          <span className="font-mono text-xs tabular-nums text-slate-400">
            {ANDROID_PROJECT_FILES.length}
          </span>
        </div>

        <div className="space-y-4">
          {CATEGORIES.map((category) => {
            const files = ANDROID_PROJECT_FILES.filter((f) => f.category === category);
            if (files.length === 0) return null;
            return (
              <div key={category}>
                <div className="mb-1.5 px-2 text-[11px] font-semibold text-slate-500">
                  {category}
                </div>
                <div className="space-y-0.5">
                  {files.map((file) => {
                    const active = selectedFile?.path === file.path;
                    return (
                      <button
                        key={file.path}
                        type="button"
                        onClick={() => setSelectedPath(file.path)}
                        className={`flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-xs transition-colors ${
                          active
                            ? 'bg-emerald-500/15 font-semibold text-emerald-400'
                            : 'text-slate-300 hover:bg-[#1C2836] hover:text-slate-100'
                        }`}
                      >
                        <FileCode2 className="h-3.5 w-3.5 shrink-0 opacity-75" />
                        <span className="truncate font-mono">{file.name}</span>
                      </button>
                    );
                  })}
                </div>
              </div>
            );
          })}
        </div>
      </aside>

      {/* Code Viewer */}
      <section className="flex min-w-0 flex-col overflow-hidden rounded-2xl border border-[#2B3A4D] bg-[#151E28]">
        {selectedFile ? (
          <>
            <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#2B3A4D] px-5 py-3.5">
              <div className="min-w-0">
                <div className="truncate font-mono text-sm font-semibold text-slate-100">
                  {selectedFile.path}
                </div>
                <div className="mt-0.5 text-xs text-slate-400">
                  {selectedFile.category} · {selectedFile.content.split('\n').length} lines
                </div>
              </div>
              <button
                type="button"
                onClick={handleCopy}
                className="inline-flex shrink-0 items-center gap-1.5 rounded-lg border border-[#2B3A4D] bg-[#1C2836] px-3 py-1.5 text-xs font-medium text-slate-200 transition-colors hover:border-slate-500"
              >
                {copied ? (
                  <Check className="h-3.5 w-3.5 text-emerald-400" />
                ) : (
                  <Copy className="h-3.5 w-3.5" />
                )}
                {copied ? 'Copied' : 'Copy File'}
              </button>
            </div>

            <div className="max-h-[680px] overflow-auto bg-[#0D141C] p-5">
              <pre className="font-mono text-xs leading-6 text-slate-200">
                <code>{selectedFile.content}</code>
              </pre>
            </div>
          </>
        ) : null}
      </section>
    </div>
  );
};
