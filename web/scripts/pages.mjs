import { cp, copyFile } from 'node:fs/promises';

const built = new URL('../dist/', import.meta.url);
const pages = new URL('../../docs/', import.meta.url);
// Preserve the Android landing page, legal documents and previously cached asset URLs.
await cp(built, pages, { recursive: true });
await copyFile(new URL('index.html', built), new URL('library.html', pages));

