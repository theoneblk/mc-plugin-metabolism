# mc-plugin-metabolism

> [!WARNING]
> **AI-generated content.** This repository is comprised of AI-generated content, including its code,
> tests, documentation and configuration. Review it yourself before relying on it.

A Paper plugin that expands vanilla hunger into a nutrition system: every
food has a configurable nutritional profile across five categories (protein,
carbohydrates, fats, vitamins, minerals), and each player has a rolling,
decaying dietary balance built from what they've actually eaten.

## Features

Everything acts on players and the food they carry; the plugin never changes
blocks or mobs. Nutrients, hydration, and energy stand still in Creative,
Spectator, and Peaceful: they neither drain nor fill, and give no bonus or
penalty. Each system can be configured or disabled in `config.yml`.

- **Nutrients** decay only while playing, and pause while the hunger bar is
  full. Running low builds up a penalty;
  eating plenty gives a bonus: protein (melee damage), carbohydrates (speed),
  fats (max health), vitamins (attack speed), minerals (mining speed).
- **Variety**: repeating a food gives less nutrition, hunger, and saturation.
  Each slice of cake counts as a meal.
- **Hydration and energy** drain with activity: sprinting and fighting, and for
  energy also mining and jumping. Thirst causes slowness, exhaustion causes
  weakness. Sleeping through a night restores some energy, and respawning after
  a death tops both up to a configurable minimum. Sneak and
  right-click water with an empty hand to drink from it, at a small risk of
  illness; aim where there is a block within reach behind the water.
- **Regeneration** scales with diet and hydration.
- **Spoilage**: most food goes bad after 4 to 24 hours, and then cannot be
  cooked or crafted. In a barrel, chest, or shulker box it ages only while a
  player is near; touching ice or in a snowy biome, it does not age at all.
  Food in a carried shulker box ages like any other carried food. The action bar
  warns when held food is going bad.
- **Preservation**: craft meat, fish, fruit, or vegetables with dried kelp to make
  them keep three times as long, for a fifth fewer nutrients.

The developer API for custom foods and preservation containers (plan section
8) is not implemented yet.

## WorldCore (required)

WorldCore is required: without it the server refuses to load Metabolism, and if WorldCore fails to
start, Metabolism disables itself. The action-bar readout goes through WorldCore, so it does not
overwrite other plugins' messages.

While a plugin provides WorldCore's shared temperature (`worldcore:temperature`), thirst and cold storage
follow it. If that temperature is seasonal, food in a chest can keep longer in winter and spoil faster in
summer. Otherwise Metabolism uses the biome temperature.

## Install

1. Build or download `Metabolism-<version>-<paper target>.jar`.
2. Put it in `plugins/`, next to WorldCore, and start the server.
3. Edit `plugins/Metabolism/config.yml`; every option is documented there. An unknown
   material name is an error: the plugin does not start, and a reload keeps the previous settings.
   Misspelled or misplaced options are reported at startup and on reload. A
   value of the wrong type, or a number that is not finite (`.nan` or `.inf` in
   YAML), is rejected like any other invalid value. If the file is invalid
   or not readable as YAML, a reload keeps the previous settings, and a server
   start leaves the plugin disabled.

## Commands and permissions

- `/metabolism balance [player]` — show a player's current dietary balance.
- `/metabolism status [player]` — show hydration, energy, and the bonus
  or penalty each nutrient currently gives.
  Viewing another player needs `metabolism.balance.others` (operators only by
  default).
- `/metabolism food` — show the held food's nutrients, water, and freshness,
  how many more hours it keeps, and how much less it gives if you ate it recently.
- `/metabolism display` — show or hide your action-bar readout.
- `/metabolism reset <player>` — put a player back to a new player's starting
  values (`metabolism.admin`).
- `/metabolism reload` — reload `config.yml` (`metabolism.admin`).

## Data and backups

Data lives in `plugins/Metabolism/data/metabolism.mv.db`. `/worldcore backup`
includes it while the server runs, and WorldCore's README says how to restore. Stop
the server before copying the file yourself.

## Upgrading

These settings no longer exist, and only give a warning: `evaluation-interval-seconds`,
`display.update-seconds`, `energy.sleep-recovery-multiplier` and `regeneration.healthy-targets`. They now
always have what was their default. `threshold`, `onset-seconds`, `recovery-seconds`, `bonus-threshold` and
`bonus-full` moved from each nutrient to `deficiency`, and apply to all of them.

From `config-version: 1`: nutrient effects now use `attribute`, `max-penalty`, and `max-bonus` instead of
`effect` and `max-amplifier`, and most default rates changed. Move your old
`config.yml` aside and restart to generate a new one, then reapply your edits.

A database made by a version with other tables is refused, and the plugin does not start. Use the
version that made it, or move the file away to start without data.

## Building

```
make test        # run the test suite
make build       # test and build a jar for the default Paper target
make build-all   # test and build a jar for every supported Paper target into dist/<target>/
make clean       # remove all build output
```

`make build-all` builds the targets in parallel; limit how many run at once with
`make build-all JOBS=2`. The supported Paper targets and their Java releases are
listed in the `PAPER_TARGETS` variable in the `Makefile`.

The build downloads `worldcore-api` and `worldcore-testing` 1.0.0-SNAPSHOT for each Paper
version from the Forgejo package registry set in `gradle.properties`. Reading it
needs no token.

`.forgejo/workflows/ci.yml` builds and tests every Paper version on each push to
`master`, pull request and `v*` tag. Pushes to `master` and pull requests that
change no source or Gradle files are skipped; the `paths` lists in the workflow
say which files count. As each one passes, a push to `master` publishes
snapshots of the installable jar as `dev.example:metabolism`, with versions
ending in `-26.1-SNAPSHOT` and so on. A tag such as `v1.0.0` publishes
`1.0.0-26.1` and so on, then creates a release without attached files.
Publishing needs the Actions secret `PACKAGES_TOKEN`: an access token with the
`write:package` scope.

The test suite also runs the plugin on a simulated server (MockBukkit), for the
Paper targets that have one.
