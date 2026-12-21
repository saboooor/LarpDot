import { defineConfig, type UserConfig } from 'vite-plus';
import { qwikVite } from '@qwik.dev/core/optimizer';
import { qwikRouter } from '@qwik.dev/router/vite';
import tailwindcss from '@tailwindcss/vite';
import pkg from './package.json';
import { fmt, lint } from './vite.lint';

type PkgDep = Record<string, string>;
const { dependencies = {}, devDependencies = {} } = pkg as unknown as {
  dependencies: PkgDep;
  devDependencies: PkgDep;
};
errorOnDuplicatesPkgDeps(devDependencies, dependencies);

export default defineConfig(async ({ command, mode }): Promise<UserConfig> => {
  let platform = {};
  // The dev/start scripts use SSR mode; tooling must not start Wrangler.
  if (command === 'serve' && mode === 'ssr') {
    const { getPlatformProxy } = await import('wrangler');
    platform = await getPlatformProxy();
  }

  return {
    lint,
    fmt,
    resolve: {
      tsconfigPaths: true,
      noExternal: ['@auth/qwik'],
    },
    plugins: [
      qwikRouter({
        platform,
      }),
      qwikVite(),
      tailwindcss(),
    ],
    optimizeDeps: {
      exclude: [],
    },
    ssr: {
      noExternal: [
        '@auth/qwik',
        'lucide-icons-qwik',
        'simple-icons-qwik',
        '@luminescent/ui-qwik',
        '@luminescent/icons-qwik',
      ],
    },
    server: {
      headers: {
        'Cache-Control': 'public, max-age=0',
      },
    },
    preview: {
      headers: {
        'Cache-Control': 'public, max-age=600',
      },
    },
  };
});

function errorOnDuplicatesPkgDeps(
  devDependencies: PkgDep,
  dependencies: PkgDep
) {
  const duplicateDeps = Object.keys(devDependencies).filter(
    (dep) => dependencies[dep]
  );

  const qwikPkg = Object.keys(dependencies).filter((value) =>
    /qwik/i.test(value)
  );

  if (qwikPkg.length > 0) {
    throw new Error(
      `Move qwik packages ${qwikPkg.join(', ')} to devDependencies`
    );
  }

  if (duplicateDeps.length > 0) {
    throw new Error(`
      Warning: The dependency "${duplicateDeps.join(', ')}" is listed in both "devDependencies" and "dependencies".
      Please move the duplicated dependencies to "devDependencies" only and remove it from "dependencies"
    `);
  }
}
