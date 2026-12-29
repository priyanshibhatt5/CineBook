# CineBook Frontend

React + Vite (JavaScript) + Tailwind CSS + React Router + Axios client for CineBook.

## Structure (`src/`)

```text
src/
├── api/                 # Reusable Axios client & domain API wrappers
├── app/                 # Router & app-level shell
├── components/          # Shared reusable UI components
├── features/            # Feature modules (placeholders for Phases 2–6)
│   ├── auth/
│   ├── movies/
│   ├── booking/
│   ├── tickets/
│   ├── theatre-owner/
│   ├── staff/
│   └── admin/
└── utils/               # Pure helper utilities
```

## Prerequisites

- Node.js 20+ (LTS) and npm

## Configuration

Copy `.env.example` to `.env` to override the backend API URL:

| Variable | Default | Purpose |
| --- | --- | --- |
| `VITE_API_BASE_URL` | `http://localhost:8080/api/v1` | Backend REST API base URL |

## Run & Build

```powershell
Copy-Item .env.example .env
npm.cmd install
npm.cmd run dev        # http://localhost:5173
npm.cmd run build      # Production build in dist/
```

*(On PowerShell with restricted script execution policy, use `npm.cmd` instead of `npm`.)*
