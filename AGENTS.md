# Uncapped Burn

These instructions apply to this repository, including when it is opened without the parent mod workspace.
The workspace `AGENTS.md` one folder up still governs releases, packaging, Git identity and communication.

## Venolio

Tasks, history and test lists: the **Uncapped Burn board** in the author's Venolio app (space Local files,
page Starsector mods), database `0b7a0a82-715d-4f03-a1cd-8c69e2a946e2`. Ticket ids start with UCB. The
first ticket, "Uncapped Burn 0.1.0: burn past 20, full fuel per distance, burn bar laps", holds the
author's request and decisions. Update the board during the work. Venolio shows no ticket numbers, so find
a ticket by its title. The Venolio tools (`mcp__venolio__*`) are deferred: load them with ToolSearch first.

## What it is

Fleets can go past burn 20. id `uncapped_burn`, package `uncappedburn`, staging folder `UncappedBurn`, no
dependencies, plain Java 17, utility mod (nothing is saved).

Decisions (author, 2026-12-10, on the first ticket):

- Every fleet goes faster, not only the player's. Changed 2026-12-12 (1.2.0, ticket "Uncapped Burn costs 9%
  of every campaign frame"): other fleets only when the player switches "Other fleets" on; off by default,
  and while off the mod does no work for them ("make enemy fleets never count ... if you have the toggle
  off. And make it off by default").
- Fuel is paid per distance at any speed ("agnostic to burn speed").
- Bar laps: 21-40 light blue, 41-60 red, 61-80 crimson, 81-100 deep purple; the bar stops at 100.

## Build

`./gradlew releaseZip` compiles against the game (`starsectorPath` in gradle.properties), runs the checks
and writes `UncappedBurn.zip`. `checkNoForbiddenApis` fails the build on java.io, java.nio.file,
java.lang.reflect, or any named game class outside `api` (none is allowed). `checkBurn` runs
`test/src/.../BurnCheck` (burn, fuel and bar math).

## How it works (read from the decompiled 0.98.5a-RC10 game, 2026-12-10)

The decompiled game is in the workspace at `tools/decompiler/out/starsector-core/starfarer_obf`.

- The cap: `FleetData.getBurnLevel()` = slowest ship's burn through `getFleetwideMaxBurnMod()`, rounded,
  then `if (burn > 20) burn = 20`. Hard-coded, not a setting.
- `FleetData.getTravelSpeed()` = burn x `speedPerBurnLevel` + `baseTravelSpeed`, then
  `commander.getStats().getTravelSpeedBonus().computeEffective(...)`. That bonus (on `CharacterStats`, not in
  the API) is applied after the cap and nothing in the game changes it. `BurnUncapper` sets it to
  (uncapped burn speed / burn-20 speed) on every fleet's commander above 20, through a method handle
  (`Reflect.travelSpeedBonus`). Movement, acceleration (scaled from travel speed), the burn number and the
  bar's top level all follow.
- Fuel: `LogisticsModule.advance` charges per distance times `fuel_use_not_shown_on_map_mult`, but above
  burn-20 speed multiplies the charge by (burn-20 speed / speed). The HUD fuel-per-day line does the same
  with the same stat. `BurnUncapper` multiplies that stat on the player fleet by (speed / burn-20 speed), so
  both follow distance. Only the player fleet pays fuel in the game (`!isAIMode()`).
- Saves: both changes sit on saved objects, so `beforeGameSave` takes them all off; the next frame puts
  them back. The script and the bar listener are transient.
- Cost (1.1.2): a Flight Recorder profile of the author's 260-mod game (2026-12-12) put 1.1.1 at 9% of the
  main thread: every frame it walked every location's `getFleets()` (a class-keyed lookup in the game's
  repository, slow) and every fleet's `getMinBurnLevel()` (walks all ships). Now the player fleet is
  updated every frame and the others once per `BurnMath.REFRESH_SECONDS` (0.25 s of game time): one
  round collects every fleet, then `BurnMath.sliceSize` fleets are updated per frame; a fleet keeps its
  last multiplier between updates. `dropStale` runs once per round. After `clear()` (save) the next
  running frame updates every fleet at once. Keep anything new out of the per-frame path.
- Bar drawing (1.1.1): the colors are drawn by a `Painter` (a 0 x 0 `CustomPanelAPI` with a
  `BaseCustomUIPanelPlugin`) added inside the game's fuel and burn display, so they draw right after the
  bar, with the display's fade. The listener only finds the bar and keeps the painter in place. Do NOT
  draw from `renderInUICoordsAboveUIBelowTooltips` itself: `interfacenew.bringToTop` climbs every parent,
  so the fleet screen's ship drag (`coreui.f`) and the cargo drag (`campaign.ui.trade`) call it every frame
  and move `CampaignState.core` above the `belowTooltips` layer for the rest of the session (only a reload
  or a core rebuild puts the layer back on top). 1.1.0 drew there and the colors went yellow mid-game.
- Bar finding: `BurnBarOverlay` (a `CampaignUIRenderingListener`, above UI and below tooltips) uses `BarFinder` to
  find the fuel and burn display in `CampaignState.getCore()` (no-argument methods `getCurrBurnLabel` +
  `getFuelUse`), its bar (methods named `setMaxLevel` + `addIndicator` + `setBonus`, any arguments) and the
  20 segments (no-argument `isShowBonus` + `getBaseColor`), and repaints segments in the game's own slanted
  shape and lit / within-reach style. `Reflect.has`/`hasNoArg` only see methods WITHOUT arguments (0.1.0
  looked for `setShowBonus` that way and never found the bar); use `Reflect.hasNamed` for any others.
  `checkBurn` loads the real RC10 classes (with the game's `-XX:-BytecodeVerification*` flags, which its
  scrambled field names need) and fails if a game update renames them. The log says once whether the bar
  was found (`Uncapped Burn: burn bar found` / `not found yet`) and where the first segment was drawn. The shown burn is read from the box label. Lap logic is
  in `BarLaps`. The game draws its HUD before this hook, so text set there would never show; that is why
  fuel is fixed through the stat and not the label.
- Storms still push only up to burn 30 (`maxStormStrikeBurn`, unchanged).
- Settings (1.1.0, LunaLib optional, author's request 2026-12-10, "All three" multipliers): `Settings`
  reads `data/config/LunaSettings.csv` through `LunaBridge` (the only class that names LunaLib; build check)
  at application load, game load and on every change. `ucb_player` / `ucb_otherFleets` switch fleets on (off: the
  game's own speed; the player's fuel rule follows `ucb_player`). `ucb_otherFleets` (1.2.0, was `ucb_others`,
  renamed because LunaLib saves every value once any setting is changed, so the old "on" default sat in
  players' saved settings) is off by default; while off, `BurnUncapper.leaveOthersAlone` takes the bonus off
  other commanders once and then the mod collects no fleet lists and does no burn math for them. For fleets switched on,
  `BurnMath.movingBurn`: real burn x `ucb_burnMult`, then at most `ucb_maxBurn` (0 = no limit), then each
  level above 20 worth `ucb_speedPast20`. The commander bonus = that speed / the game's capped speed, so it
  can be below 1 too. The HUD burn number is measured from speed and `speedPerBurnLevel` is cached at game
  load (`StarfarerSettings`, `setFloat` does not reach it), so "speed" and "burn" cannot be shown apart: the
  number always shows the moving burn. No `%` in LunaSettings.csv (build check).
