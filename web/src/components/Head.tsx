import { component$ } from '@qwik.dev/core';
import { useDocumentHead, useLocation } from '@qwik.dev/router';

export const RouterHead = component$(() => {
  const head = useDocumentHead();
  const loc = useLocation();

  return (
    <>
      <title>{head.title || 'LarpDot'}</title>
      <meta content={head.title || 'LarpDot'} property="og:title" />
      <meta content="#0c0e14" name="theme-color" />
      <link rel="canonical" href={loc.url.href} />
      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
      <link rel="icon" type="image/svg+xml" href="/favicon.svg" />
      <link rel="preconnect" href="https://fonts.googleapis.com" />
      <link
        rel="preconnect"
        href="https://fonts.gstatic.com"
        crossOrigin="anonymous"
      />
      <link
        rel="stylesheet"
        href="https://fonts.googleapis.com/css2?family=Figtree:ital,wght@0,300..900;1,300..900&display=swap"
      />

      {head.meta.map((m, idx) => (
        <meta key={idx} {...m} />
      ))}

      {head.links.map((l, idx) => (
        <link key={idx} {...l} />
      ))}

      {head.styles.map((s, idx) => (
        <style key={idx} {...s.props} dangerouslySetInnerHTML={s.style} />
      ))}
    </>
  );
});
