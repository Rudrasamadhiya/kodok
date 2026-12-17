// What each release ships, named the way .github/workflows/release.yml names its files.
import data from './releases.json' with { type: 'json' };

export const { repository, releases } = data;
export const github = `https://github.com/${repository}`;
/** Whether version [a] is newer than [b], comparing numeric parts (0.3.10 > 0.3.9). */
const newer = (a, b) => {
  const [x, y] = [a, b].map((v) => v.split('.').map(Number));
  for (let i = 0; i < Math.max(x.length, y.length); i++) if ((x[i] ?? 0) !== (y[i] ?? 0)) return (x[i] ?? 0) > (y[i] ?? 0);
  return false;
};
/** The last release published before the project was named Kodok: its files keep the names they were published with. */
const LAST_BEFORE_RENAME = '0.3.1';
const appPrefix = (version) => (newer(version, LAST_BEFORE_RENAME) ? 'kodok' : ['kotlin', 'go'].join('-'));
export const cliPrefix = (version) => (newer(version, LAST_BEFORE_RENAME) ? 'kodok' : ['kotlin', 'go'].join(''));
export const appFile = (version) => `${appPrefix(version)}-${version}.apk`;
export const asset = (version, file) => `${github}/releases/download/v${version}/${file}`;
export const releasePage = (version) => `${github}/releases/tag/v${version}`;

/** The CLI for each kind of computer: an installer with its own Java, so nothing else is needed. */
export const cliDownloads = (version) => [
  { os: 'windows', name: 'Windows', detail: 'Installer · 64-bit', file: `${cliPrefix(version)}-${version}-windows-x64-setup.exe` },
  { os: 'mac-arm', name: 'macOS · Apple silicon', detail: 'Installer · M1 and newer', file: `${cliPrefix(version)}-${version}-macos-arm64.pkg` },
  { os: 'mac-intel', name: 'macOS · Intel', detail: 'Installer', file: `${cliPrefix(version)}-${version}-macos-x64.pkg` },
  { os: 'linux', name: 'Linux', detail: '64-bit · .tar.gz', file: `${cliPrefix(version)}-${version}-linux-x64.tar.gz` },
];

/** The rest of a release: plain archives (no installer), Linux on ARM, the install scripts and checksums. */
export const otherDownloads = (version) => [
  { name: 'Windows · .zip', detail: 'Unzip anywhere; the command is bin\\kodok.bat', file: `${cliPrefix(version)}-${version}-windows-x64.zip` },
  { name: 'macOS · Apple silicon · .tar.gz', detail: 'What the one-line install uses', file: `${cliPrefix(version)}-${version}-macos-arm64.tar.gz` },
  { name: 'macOS · Intel · .tar.gz', detail: 'What the one-line install uses', file: `${cliPrefix(version)}-${version}-macos-x64.tar.gz` },
  { name: 'Linux · ARM 64-bit · .tar.gz', detail: 'Raspberry Pi 4/5, ARM servers', file: `${cliPrefix(version)}-${version}-linux-arm64.tar.gz` },
  { name: 'install.sh', detail: 'The macOS and Linux one-line installer', file: 'install.sh' },
  { name: 'install.ps1', detail: 'The Windows one-line installer', file: 'install.ps1' },
  { name: 'SHA256SUMS.txt', detail: 'Checksums of every file', file: 'SHA256SUMS.txt' },
];

const script = (file) => `${github}/releases/latest/download/${file}`;

/** One-line installs for people who prefer a terminal. They fetch the latest release, or the version given. */
export const installCommands = {
  unix: `curl -fsSL ${script('install.sh')} | sh`,
  powershell: `irm ${script('install.ps1')} | iex`,
  cmd: `powershell -c "irm ${script('install.ps1')} | iex"`,
};
export const pinnedInstallCommands = (version) => ({
  unix: `curl -fsSL ${script('install.sh')} | KODOK_VERSION=${version} sh`,
  powershell: `$env:KODOK_VERSION = '${version}'; irm ${script('install.ps1')} | iex`,
});
