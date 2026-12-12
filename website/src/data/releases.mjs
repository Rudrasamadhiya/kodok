// Where each release's files live on GitHub Releases. Shared by scripts/generate.mjs and src/pages/go.astro.
import data from './releases.json' with { type: 'json' };

export const { repository, releases } = data;
export const github = `https://github.com/${repository}`;
export const appFile = (version) => `kotlin-go-${version}.apk`;
export const cliFile = (version) => `kotlingo-${version}.zip`;
export const asset = (version, file) => `${github}/releases/download/v${version}/${file}`;
