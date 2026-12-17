// What each release ships, named the way .github/workflows/release.yml names its files.
import data from './releases.json' with { type: 'json' };

export const { repository, releases } = data;
export const github = `https://github.com/${repository}`;
// Releases up to 0.3.x were published under the project's old name, so their files keep it.
const legacy = (version) => /^0\.[23]\./.test(version);
export const cliName = (version) => (legacy(version) ? 'kotlingo' : 'kodok');
export const appFile = (version) => `${legacy(version) ? 'kotlin-go' : 'kodok'}-${version}.apk`;
export const asset = (version, file) => `${github}/releases/download/v${version}/${file}`;
export const releasePage = (version) => `${github}/releases/tag/v${version}`;

/** The CLI for each kind of computer: an installer with its own Java, so nothing else is needed. */
export const cliDownloads = (version) => [
  { os: 'windows', name: 'Windows', detail: 'Installer · 64-bit', file: `${cliName(version)}-${version}-windows-x64-setup.exe` },
  { os: 'mac-arm', name: 'macOS · Apple silicon', detail: 'Installer · M1 and newer', file: `${cliName(version)}-${version}-macos-arm64.pkg` },
  { os: 'mac-intel', name: 'macOS · Intel', detail: 'Installer', file: `${cliName(version)}-${version}-macos-x64.pkg` },
  { os: 'linux', name: 'Linux', detail: '64-bit · .tar.gz', file: `${cliName(version)}-${version}-linux-x64.tar.gz` },
];

/** The rest of a release: plain archives (no installer), Linux on ARM, the install scripts and checksums. */
export const otherDownloads = (version) => [
  { name: 'Windows · .zip', detail: 'Unzip anywhere; the command is bin\\kodok.bat', file: `${cliName(version)}-${version}-windows-x64.zip` },
  { name: 'macOS · Apple silicon · .tar.gz', detail: 'What the one-line install uses', file: `${cliName(version)}-${version}-macos-arm64.tar.gz` },
  { name: 'macOS · Intel · .tar.gz', detail: 'What the one-line install uses', file: `${cliName(version)}-${version}-macos-x64.tar.gz` },
  { name: 'Linux · ARM 64-bit · .tar.gz', detail: 'Raspberry Pi 4/5, ARM servers', file: `${cliName(version)}-${version}-linux-arm64.tar.gz` },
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
