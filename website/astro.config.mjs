// The Kotlin Go documentation site: https://rudrasamadhiya.github.io/kotlin-go/
import { defineConfig } from 'astro/config';
import starlight from '@astrojs/starlight';
import starlightLlmsTxt from 'starlight-llms-txt';

const repository = 'https://github.com/Rudrasamadhiya/kotlin-go';

export default defineConfig({
  site: 'https://rudrasamadhiya.github.io',
  base: '/kotlin-go',
  integrations: [
    starlight({
      title: 'Kotlin Go',
      description: 'Run your Android Compose app on your phone from your PC and see every save live, the way Expo Go runs React Native apps.',
      logo: { src: './src/assets/logo.svg' },
      favicon: '/favicon.svg',
      social: [{ icon: 'github', label: 'GitHub', href: repository }],
      editLink: { baseUrl: `${repository}/edit/main/website/` },
      lastUpdated: true,
      customCss: ['./src/styles/theme.css'],
      plugins: [
        // llms.txt, llms-full.txt and llms-small.txt: the whole site as plain text for AI tools.
        starlightLlmsTxt({
          projectName: 'Kotlin Go',
          description: 'Kotlin Go runs native Android Kotlin/Compose apps live on a phone from a PC, like Expo Go for React Native: a CLI (kotlingo), a phone app, development/preview/production builds, and an MCP server for AI agents.',
        }),
      ],
      sidebar: [
        { label: 'Get started', items: [{ autogenerate: { directory: 'get-started' } }] },
        { label: 'Develop', items: [{ autogenerate: { directory: 'develop' } }] },
        { label: 'Build your app', items: [{ autogenerate: { directory: 'build' } }] },
        { label: 'AI agents', items: [{ autogenerate: { directory: 'ai' } }] },
        {
          label: 'Reference',
          items: [
            { label: 'CLI', link: '/reference/cli/' },
            { label: 'Kotlin Go app', link: '/reference/app/' },
            { label: 'kotlingo.json', link: '/reference/kotlingo-json/' },
            { label: 'SDK versions', link: '/reference/sdk/' },
            { label: 'SDK 1', collapsed: true, items: [{ autogenerate: { directory: 'reference/sdk/1' } }] },
          ],
        },
        { label: 'Download', items: [{ autogenerate: { directory: 'download' } }] },
        { label: 'More', items: [{ autogenerate: { directory: 'more' } }] },
      ],
    }),
  ],
});
