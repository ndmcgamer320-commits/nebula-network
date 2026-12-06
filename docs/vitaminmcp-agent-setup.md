# VitaminMCP diagnostics bridge

Nebula Network installs the official VitaminMCP Paper plugin from Modrinth during the server workflow. The `plugins/` directory is already part of the workflow's cache, so the JAR and its generated configuration are retained with the existing plugin cache. No world folders or arena data are changed by this integration.

## Current safe defaults

- Paper 1.21.11 is supported by VitaminMCP.
- The plugin's default endpoint is loopback-only: `127.0.0.1:25585`.
- The plugin generates an authentication token in `plugins/VitaminMCP/config.yml` on first start.
- `read-only: true` is deliberately retained. This allows diagnostics but does not expose state-changing tools or bot controls.
- Do not publish the MCP token in workflow logs, chat, repository files, or public artifacts.

## Important: remote AI connection is not enabled yet

The Minecraft server runs on a GitHub-hosted Actions runner. A local AI client on your PC cannot reach the runner's `127.0.0.1` endpoint. To connect an external MCP client, a separate secure route to port `25585` is required. If using Playit, create a second TCP tunnel to local port `25585`; the existing Minecraft tunnel to `25565` must remain unchanged.

VitaminMCP requires TLS whenever its bind address is changed from loopback. Do not expose port `25585` over plain HTTP. Configure a TLS certificate and a strong private token before enabling remote access. Keep the endpoint restricted to the intended client.

## Approval policy for the future game-testing agent

The requested agent must:
1. Begin with read-only inspection: server version, TPS, plugins, logs, exceptions, permissions and player-visible state.
2. Before any action that changes server or player state, explain the exact proposed action and its expected effect in Minecraft chat.
3. Wait for an explicit approval from the server owner in Minecraft chat before proceeding. Silence, ambiguous replies, or approval from another player are not approval.
4. Make one approved change at a time, verify the result, and report it.
5. Never reset/regenerate worlds or arenas, delete files, change ranks/permissions, stop/restart the server, or alter backups without separate explicit approval.

**This policy is an agent instruction, not a technical enforcement mechanism.** VitaminMCP's `read-only: true` is the actual safety boundary in the current setup. Do not change it to `false` until a separate approval-enforcing MCP wrapper has been implemented and tested. Merely telling an AI to ask first is not a reliable security control.

## Client requirements

The MCP client runs separately from the Minecraft server, on a computer where you control the AI agent. VitaminMCP's documented launcher is `npx -y vitaminmcp` (Node.js 18.17+ and Java 21 are required). The client still needs the remote TLS endpoint details and token; those are not committed to this repository.
