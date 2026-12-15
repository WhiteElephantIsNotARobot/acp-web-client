# ACP Web Client

A full-featured web application implementing the **Agent Client Protocol (ACP) Client** for both **ACP v1** and **ACP v2**, built with **Kotlin + Official ACP Kotlin SDK + Ktor** on **JDK 25**, and a **Material Design 3** frontend powered by **Material Web** (`@material/web`) with an extensible bilingual (**English / 简体中文**) i18n system.

## Highlights

- **Dual-Version ACP Client (`v1` & `v2`)**: Uses the official `ClientNegotiator` to auto-negotiate ACP v2 or v1 (or pin per agent), plus custom `AcpMethod` bindings for v2 methods not yet wrapped by the SDK (`session/set_title`, `tool_call/cancel`, `terminal/cancel`, `auth/status_update`).
- **Complete ACP v2 Client Implementation**:
  - `session/update` (user/agent messages & chunks, thoughts, state transitions, tool calls & unified diffs, agent-owned terminals & Base64 output streaming, plans, available slash commands, config options, session info, usage/cost, notices, compactions)
  - `session/request_permission` (both `command` and `tool_call` subjects)
  - `elicitation/create` (`form` dynamic JSON Schema dialogs & `url` external authorization)
  - `elicitation/complete` (auto-dismissal of completed URL elicitations)
  - `auth/status_update` (live auth state updates over WebSocket)
- **Strict ACP v1 Policy**: Intentionally **does not** implement or advertise v1 `fs/*` (`FileSystemOperations`) or `terminal/*` (`TerminalOperations`) client methods.
- **Broad ACP Agent Method Coverage**:
  - Lifecycle & Auth: `initialize`, `authenticate` (v1) / `auth/login` (v2), `logout` / `auth/logout`, `auth/status`
  - Providers: `providers/list`, `providers/set`, `providers/disable`
  - Sessions: `session/new`, `session/load` (v1), `session/resume` (v1 & v2 with `replayFrom`), `session/fork`, `session/list`, `session/delete`, `session/close`, `session/set_title`
  - Configuration & Prompting: `session/set_config_option` (select & boolean), `session/set_mode` (v1), `session/set_model` (v1), `session/prompt` (text, images, embedded resources, resource links), `session/cancel`, `tool_call/cancel` (v2), `terminal/cancel` (v2)
- **Built-in Loopback Demo Agents**: Includes in-process **ACP v2 Demo Agent** and **ACP v1 Demo Agent** so you can test permissions, form/URL elicitations, plans, diffs, agent-owned terminals, and v1/v2 negotiation out of the box.
- **Material Design 3 WebUI**: Built with `@material/web` and `@material/material-color-utilities` (dynamic Material You seed color palettes, tonal surface containers, adaptive Navigation Rail, Light/Dark/System modes).
- **Full Management Suite**: Conversations, Session Manager, Agent Config & Capability Inspector, MCP Server Manager (Stdio / HTTP / SSE), Workspace Manager (`cwd`, `additionalDirectories`, default agent, MCP bindings), and Application Settings.

## Tech Stack (Latest Versions)

| Layer | Technology | Version |
| --- | --- | --- |
| Runtime | OpenJDK / Temurin | **JDK 25 LTS** |
| Build Tool | Gradle Wrapper | **9.9.4** |
| Backend | Kotlin / Ktor / ACP Kotlin SDK | **2.5.0** / **3.6.2** / **0.36.0** |
| Serialization & Async | kotlinx.serialization / kotlinx.coroutines | **1.13.0** / **1.11.0** |
| Frontend UI | `@material/web` / `@material/material-color-utilities` | **2.5.0** / **0.4.0** |
| Frontend Tooling | Vite / TypeScript | **8.4.3** / **7.0.2** |
| Rich Rendering | Marked / DOMPurify / highlight.js | **18.4.1** / **3.5.1** / **11.12.0** |

## Quick Start

### Prerequisites
- **JDK 25**
- **Node.js 22+** (tested on Node.js 26 LTS)

### 1. Build Frontend
```bash
cd frontend
npm install
npm run build
```
Vite outputs the production bundle directly into `backend/src/main/resources/static`.

### 2. Run Backend
```bash
./gradlew :backend:run
```
Open `http://localhost:8080` in your browser.

### Development Mode (Hot Reload)
Run the Ktor backend on port `8080` (`./gradlew :backend:run`) and Vite dev server on port `5173` (`cd frontend && npm run dev`). Vite proxies `/api` and `/ws` automatically to `localhost:8080`.

### Run Tests
```bash
./gradlew :backend:check
```

## Extending i18n

The i18n engine (`frontend/src/i18n/index.ts`) is registry-based. To add a new language:

1. Create a file such as `frontend/src/i18n/ja.ts`:
```ts
import { i18n } from './index';

i18n.registerLocale(
  { code: 'ja', label: 'Japanese', nativeName: '日本語', dir: 'ltr' },
  {
    'app.title': 'ACP Web クライアント',
    // ...override any keys; missing keys automatically fall back to 'en'
  },
);
```
2. Import it in `frontend/src/main.ts` (or call `i18n.registerLocale(...)` dynamically at runtime). The language selector in Settings and the Navigation Rail quick switcher update automatically.

## Configuration Persistence

Application settings, configured agents, MCP servers, and workspaces are persisted as JSON in `~/.acp-web-client/config.json` (override via `ACP_CLIENT_DATA_DIR`).

## License

This project is licensed under the **GNU General Public License v3.0** — see [LICENSE](LICENSE) for details.

## CI & Installable Release Packages

GitHub Actions workflows are configured under `.github/workflows/`:

- **CI (`.github/workflows/ci.yml`)**: Automatically builds the Material Web frontend (Node.js 26) and runs `./gradlew :backend:check` (JDK 25) on every push to `main` and pull request.
- **Release Packages (`.github/workflows/release.yml`)**: Triggered by pushing a version tag (`git tag v1.0.0 && git push --tags`) or manually via **Actions → Release Packages → Run workflow**. Uses JDK 25 `jlink` + `jpackage` to produce self-contained native installers (bundled minimal JDK 25 runtime, no local Java installation required):
  - **Linux (x64)**: `.deb` (`sudo apt install ./acp-web-client_<ver>_amd64.deb`) & `.rpm` (`sudo dnf install ./acp-web-client-<ver>.x86_64.rpm`)
  - **macOS (arm64)**: `.dmg` (`acp-web-client-<ver>-macos-arm64.dmg`)
  - **Windows (x64)**: `.msi` (`acp-web-client-<ver>-windows-x64.msi`)
  - **Portable**: `.zip` / `.tar` distributions + `SHA256SUMS.txt`
