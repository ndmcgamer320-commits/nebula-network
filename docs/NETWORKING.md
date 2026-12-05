# Nebula Network: hosting and route notes

Last checked: 2026-12-05

## Can GitHub Actions place this server in Singapore with a YAML setting?

No. Standard GitHub-hosted runner labels such as `ubuntu-latest`, `ubuntu-24.04`, and `ubuntu-24.04-arm` select the runner image/architecture, not a geographic region. There is no supported `runs-on: singapore`, `runs-on: asia`, or `runs-on: southeastasia` label for standard public-repository runners.

Do not add a made-up runner label: the job will fail with an unavailable-runner error rather than move to Asia.

Official references:
- https://docs.github.com/en/actions/reference/runners/github-hosted-runners
- https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax

## What GitHub does offer

GitHub documents Azure private networking for GitHub-hosted runners. The runner is deployed in the Azure region containing the connected VNet subnet. Supported regions include `SoutheastAsia` and `SouthIndia`.

However, this is not a free switch in a workflow:
- It requires a GitHub Team organization.
- It is for larger GitHub-hosted runners; standard runners are not supported.
- It requires an Azure VNet and Azure resources in that region.

Official reference:
- https://docs.github.com/en/organizations/managing-organization-settings/about-azure-private-networking-for-github-hosted-runners-in-your-organization

A GitHub self-hosted runner can run in any country, but the owner must supply and maintain the machine. The runner software itself is free; the machine/network is not automatically provided by GitHub.

Official reference:
- https://docs.github.com/en/actions/concepts/runners/self-hosted-runners

## What Playit can and cannot do

Playit says free tunnels use Global Anycast. Its fixed Regional Tunnels are a Premium feature. The agent's physical connection location and the player-facing regional tunnel location are separate.

Selecting a Singapore/Asia relay can change the network entry point, but it does not move the Paper server process out of the GitHub runner's location. Packets still have to travel between the relay and the machine running Paper.

Playit's latency guide recommends checking the player's actual route at https://ping.gl.ply.gg; the `tunnel_name` field indicates the datacenter used for that player. It also lists regional diagnostic endpoints:
- `ping.gl.ply.gg` — Global Anycast
- `ping.as.ply.gg` — Asia
- `ping.in.ply.gg` — India
- `ping.eu.ply.gg` — Europe
- `ping.na.ply.gg` — North America
- `ping.sa.ply.gg` — South America

Official references:
- https://playit.gg/support/playit-premium/
- https://playit.gg/support/how-to-lower-ping/

## Safe options for this project

1. Keep the existing GitHub Actions host and use the manual **Network route diagnostics (no server start)** workflow to compare the GitHub runner's latency to Playit endpoints. This is diagnostic only; it cannot measure the Dialog-to-server path.
2. On the Dialog connection, use Playit's route test and record the actual `tunnel_name`. Compare that with the latency shown in Minecraft.
3. Keep the current free Global Anycast tunnel unless a measured alternative is demonstrably better. Do not change the Java address or delete existing tunnels during testing.
4. Reduce Paper view distance/simulation distance only to reduce server workload and bandwidth. These settings do not remove geographic round-trip delay.
5. To actually run the Minecraft game process in Asia, the server process must run on a machine in Asia. A proxy or a YAML label cannot relocate it.

Cloudflare Spectrum is not a free replacement for this setup: Cloudflare's current plan matrix does not include TCP/Minecraft Spectrum on the Free plan.
Reference: https://developers.cloudflare.com/spectrum/protocols-per-plan/

## Important limitation of the diagnostic workflow

The workflow runs from a GitHub-hosted runner. Its ping results show the runner-to-Playit path, not the player's Dialog-to-Playit-to-server round trip. ICMP may also be blocked by a network endpoint. Use the values as supporting evidence, not as the Minecraft ping itself.

The diagnostic workflow is manual-only and does not launch Paper, connect a Playit agent, modify worlds, or change server data.
