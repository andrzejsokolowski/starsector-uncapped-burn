# Uncapped Burn

A Starsector mod. Fleets can go faster than burn 20.

- Your fleet moves at its real burn level. Burn 13 with Sustained Burn is burn 26, not 20.
- Other fleets stop at burn 20 as in vanilla, unless you switch "Other fleets" on in the settings.
- Fuel costs the same per light-year at any speed.
- Past burn 20 the burn bar fills again: light blue to 40, red to 60, crimson to 80, deep purple to 100.

With LunaLib (optional) it has settings: on or off for your fleet and for other fleets (off by default), a burn level
multiplier, what each burn level above 20 is worth, and a top burn level.

Needs Starsector 0.98.5a. No other mods needed. Can be added to or removed from a running campaign.

## Building

`./gradlew releaseZip` builds against the game set in `gradle.properties` (`starsectorPath`), runs the
checks and writes `UncappedBurn.zip`.

## License

CC0 1.0 Universal, see `LICENSE`.
