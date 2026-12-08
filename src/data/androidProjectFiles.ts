import JSZip from 'jszip';

export interface ProjectFile {
  path: string;
  name: string;
  language: 'kotlin' | 'xml' | 'toml' | 'gradle' | 'properties';
  category: 'Networking & Audio' | 'Service & State' | 'Compose UI' | 'Manifest & Gradle';
  content: string;
}

const rawFiles = import.meta.glob(
  [
    '/gradle/libs.versions.toml',
    '/gradle.properties',
    '/settings.gradle.kts',
    '/build.gradle.kts',
    '/app/build.gradle.kts',
    '/app/proguard-rules.pro',
    '/app/src/main/AndroidManifest.xml',
    '/app/src/main/res/values/*.xml',
    '/app/src/main/java/**/*.kt',
  ],
  { query: '?raw', import: 'default', eager: true }
) as Record<string, string>;

function detectLanguage(path: string): ProjectFile['language'] {
  if (path.endsWith('.kt')) return 'kotlin';
  if (path.endsWith('.xml')) return 'xml';
  if (path.endsWith('.toml')) return 'toml';
  if (path.endsWith('.kts')) return 'gradle';
  return 'properties';
}

function detectCategory(path: string): ProjectFile['category'] {
  if (path.includes('/network/')) return 'Networking & Audio';
  if (path.includes('/service/') || path.includes('/model/') || path.includes('/data/')) {
    return 'Service & State';
  }
  if (path.includes('/ui/') || path.endsWith('MainActivity.kt')) return 'Compose UI';
  return 'Manifest & Gradle';
}

const CATEGORY_ORDER: Record<ProjectFile['category'], number> = {
  'Networking & Audio': 0,
  'Service & State': 1,
  'Compose UI': 2,
  'Manifest & Gradle': 3,
};

export const ANDROID_PROJECT_FILES: ProjectFile[] = Object.entries(rawFiles)
  .map(([rawPath, content]) => {
    const normalizedPath = rawPath.startsWith('/') ? rawPath.slice(1) : rawPath;
    const parts = normalizedPath.split('/');
    return {
      path: normalizedPath,
      name: parts[parts.length - 1],
      language: detectLanguage(normalizedPath),
      category: detectCategory(normalizedPath),
      content,
    };
  })
  .sort((a, b) => {
    const catDiff = CATEGORY_ORDER[a.category] - CATEGORY_ORDER[b.category];
    if (catDiff !== 0) return catDiff;
    return a.path.localeCompare(b.path);
  });

export async function downloadAndroidProjectZip(): Promise<void> {
  const zip = new JSZip();
  for (const file of ANDROID_PROJECT_FILES) {
    zip.file(file.path, file.content);
  }
  const blob = await zip.generateAsync({ type: 'blob' });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = 'LocalComms-Android-Kotlin.zip';
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  URL.revokeObjectURL(url);
}
