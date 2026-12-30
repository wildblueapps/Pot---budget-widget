import JSZip from 'jszip';

// Import root Gradle & CI files explicitly (including dotfile .github workflow)
import settingsGradle from '../../settings.gradle.kts?raw';
import rootBuildGradle from '../../build.gradle.kts?raw';
import gradleProps from '../../gradle.properties?raw';
import wrapperProps from '../../gradle/wrapper/gradle-wrapper.properties?raw';
import githubWorkflow from '../../.github/workflows/android-release.yml?raw';

// Glob all files under /app/
const appFilesRaw = import.meta.glob('/app/**/*', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>;

export interface ProjectFile {
  path: string;
  content: string;
  language: 'kotlin' | 'xml' | 'gradle' | 'yaml' | 'properties';
  group: string;
}

function detectLanguage(path: string): ProjectFile['language'] {
  if (path.endsWith('.kt')) return 'kotlin';
  if (path.endsWith('.kts')) return 'gradle';
  if (path.endsWith('.xml')) return 'xml';
  if (path.endsWith('.yml') || path.endsWith('.yaml')) return 'yaml';
  return 'properties';
}

function detectGroup(path: string): string {
  if (path.startsWith('.github/')) return 'GitHub Actions CI';
  if (!path.startsWith('app/') || path === 'app/build.gradle.kts' || path === 'app/proguard-rules.pro') {
    return 'Gradle & Build';
  }
  if (path.includes('/res/') || path.endsWith('AndroidManifest.xml')) return 'Manifest & Resources';
  if (path.includes('/data/')) return 'data/';
  if (path.includes('/widget/')) return 'widget/';
  if (path.includes('/overlay/')) return 'overlay/';
  if (path.includes('/service/')) return 'service/';
  if (path.includes('/updater/')) return 'updater/';
  if (path.includes('/logging/')) return 'logging/';
  if (path.includes('/ui/')) return 'ui/';
  return 'Application';
}

export function getAndroidProjectFiles(): ProjectFile[] {
  const entries: Record<string, string> = {
    'settings.gradle.kts': settingsGradle,
    'build.gradle.kts': rootBuildGradle,
    'gradle.properties': gradleProps,
    'gradle/wrapper/gradle-wrapper.properties': wrapperProps,
    '.github/workflows/android-release.yml': githubWorkflow,
  };

  for (const [rawPath, content] of Object.entries(appFilesRaw)) {
    const cleanPath = rawPath.replace(/^\/+/, '');
    entries[cleanPath] = content;
  }

  return Object.entries(entries)
    .map(([path, content]) => ({
      path,
      content,
      language: detectLanguage(path),
      group: detectGroup(path),
    }))
    .sort((a, b) => a.path.localeCompare(b.path));
}

export async function downloadAndroidProjectZip(): Promise<void> {
  const files = getAndroidProjectFiles();
  const zip = new JSZip();

  for (const file of files) {
    zip.file(file.path, file.content);
  }

  const blob = await zip.generateAsync({ type: 'blob' });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = 'budget-tracker-android.zip';
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
}
