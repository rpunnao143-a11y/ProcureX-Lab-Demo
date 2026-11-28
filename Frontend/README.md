# ProcureX frontend

ProcureX uses React 19 and Vite. From this directory:

```powershell
npm ci
npm run dev
```

For local development, the API defaults to `http://localhost:8080/api`.

## Production build

Set `VITE_API_BASE_URL` in the build environment to the absolute HTTP(S) API root, including `/api` when that is the server prefix, then run:

```powershell
npm ci
npm run lint
npm run build
```

The generated static site is in `dist/`. `VITE_` values are embedded in browser assets; never put passwords, tokens, or other secrets in them. ProcureX currently has no frontend automated test script.
