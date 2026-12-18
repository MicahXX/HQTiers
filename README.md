A client-side mod for Fabric, Quilt and NeoForge that brings [PvPHQ](https://pvphq.com/) stats directly into Minecraft, displaying player rankings in nametags, the tab list, chat and leaderboards. Fully customizable through the **SCL** button on the title and pause screens, **Mod Menu** (Fabric/Quilt, optional) or the **Mods** screen (NeoForge).

## Features

### Stats & Nametags
- PvPHQ stats displayed on player nametags, in chat and in the tablist
- Optional stats beside chat names, using your configured display mode and layout
- Global, Highest Tier, Current PvPHQ Kit and per-ladder display modes
- Choose which stats appear, their order and whether each element sits left or right of your name
- Customize icons, labels, colors, icon spacing and separators
- Live preview of your nametag (**HQTiers settings → Nametag layout**)
- Refresh stats manually with a Keybind (**Options → Controls → HQTiers**)

### Leaderboards & Profiles
- Global and Per-ladder leaderboards with tiers and TR
- Scroll to load more players, switch ladders or refresh the leaderboard
- Search by name and click a player to open their profile
- View ladder stats, wins/losses, win rate, leaderboard positions and rating history
- You can also look up players with `/hqtiers stats <ign>`
- `/hqtiers today` and your own stats screen show the TR you gained today, `/hqtiers today <ign>` works for other players. Chat can also show it after each ranked duel, turn it on in the settings
- An optional **opponent card** when a duel starts on PvPHQ: their tier, record and your results against them. Turn it on in the settings, or see any player's card with `/hqtiers card <ign>`
- `/hqtiers leaderboard` and `/hqtiers settings` open those screens right from chat

## Keybinds

| Key | Action | Key | Action |
|-----|--------|-----|--------|
| `L` | Open leaderboard | `↑` | Toggle nametag stats |
| `K` | Open player stats | `↓` | Toggle tablist stats |
| `←` / `→` | Switch ladders | `U` | Toggle chat stats |

Customize all keybinds under **Options → Controls → HQTiers**.

The default leaderboard keybind conflicts with the advancements screen. Rebind either action to use both.

## Requirements

**Fabric and Quilt**

<a href="https://modrinth.com/mod/fabric-api"><img src="https://img.shields.io/badge/Fabric_API-242424?style=for-the-badge&logo=modrinth&logoColor=E5B95C" alt="Fabric API"></a>
<a href="https://github.com/MicahXX/SoloConfigLib"><img src="https://img.shields.io/badge/SCL-242424?style=for-the-badge&logo=github&logoColor=E5B95C" alt="SCL"></a>

Optional: <a href="https://modrinth.com/mod/modmenu"><img src="https://img.shields.io/badge/Mod_Menu-242424?style=for-the-badge&logo=modrinth&logoColor=E5B95C" alt="Mod Menu"></a> adds a settings button to the mod list. Without it, use the SCL button on the title and pause screens.

**NeoForge**

<a href="https://github.com/MicahXX/SoloConfigLib"><img src="https://img.shields.io/badge/SCL-242424?style=for-the-badge&logo=github&logoColor=E5B95C" alt="SCL"></a>

## Links & Credits

<a href="https://pvphq.com/"><img src="https://img.shields.io/badge/PvPHQ-242424?style=for-the-badge" alt="PvPHQ"></a>
<a href="https://discord.gg/pvphq"><img src="https://img.shields.io/badge/Discord-242424?style=for-the-badge&logo=discord&logoColor=E5B95C" alt="Discord"></a>
<a href="https://github.com/MicahXX"><img src="https://img.shields.io/badge/GitHub-242424?style=for-the-badge&logo=github&logoColor=E5B95C" alt="GitHub"></a>

Developed by [micahcode](https://github.com/MicahXX). Originally developed as [FlowTiers](https://modrinth.com/mod/FlowTiers) alongside [fecl](https://github.com/ykk4ga), who started the project.

You are free to include this mod in any modpack published on Modrinth, CurseForge or any other platform.
