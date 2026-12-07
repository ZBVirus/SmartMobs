# Configuration

Smart Mobs is configured in one JSON file. Every mechanic has an on/off option, and every number a mechanic depends on is an option with a default. This document is the reference for every option: what it means, its range and its default.

## The file

The file is `config/smartmobs.json` in the server directory, next to `server.properties`. In development it is `run/config/smartmobs.json`.

- When the server starts and the file does not exist, it is created with the default values.
- The file is read when the server has started. A value that is used in the file is not valid, the mod uses a safe value instead, logs a warning and keeps starting. A problem in the file never stops the server.
- A valid file is never rewritten by the mod. Values the mod corrected are used in memory only, so the file stays as it was written.
- An option that is missing from the file gets its default, without a warning. After an update adds options, copy them from this document to use something other than the default.

The file as it is created:

```json
{
  "general": {
    "schemaVersion": 1,
    "tickIntervalTicks": 10,
    "worldStageDays": [8, 24, 48]
  },
  "revenge": {
    "enabled": true
  },
  "reinforcements": {
    "enabled": true
  },
  "retreat": {
    "enabled": true
  },
  "flee": {
    "enabled": true
  }
}
```

Each mechanic has its own object, named after the mechanic. `enabled` switches the mechanic off as a whole; its other options are listed in the same object and arrive with the mechanic.

## Reloading

```
smartmobs reload
```

Run this in the server console. It reads the file again while the server runs, validates it with the same rules as at start, and reports how many values it corrected, for example `Smart Mobs config reloaded: 2 corrections`. Each correction is logged as a warning. The command exists on the console only: players do not see it and cannot run it.

Mechanics read their options through the loaded config each time they need a value, so a reload takes effect without a restart.

## Validation rules

The file must be strict JSON: no comments, no trailing commas, names in double quotes.

| Problem in the file | What the mod uses | Logged |
| --- | --- | --- |
| A number outside its range | The nearest limit of the range | A warning |
| A value of the wrong type, such as `"10"` for an integer or `"true"` for a boolean | The option's default | A warning |
| A list that breaks its rule, such as the wrong length or values that are not increasing | The option's default | A warning |
| An unknown key or an unknown group | Nothing; the key is ignored | A warning |
| A missing option | The option's default | Nothing |
| A `schemaVersion` newer than this version of the mod reads | The whole file is replaced with the defaults | A warning |
| A file that is not valid JSON, or not a JSON object | The whole file is replaced with the defaults | An error |

Each warning is logged once per load and names the option, the value in the file and the value used instead, for example:

```
[WARN] Config option 'general.tickIntervalTicks' has the value 5000, which is outside the allowed range (a whole number from 1 to 200). Using 200 instead.
[WARN] Config option 'revenge.enabled' has the value "yes", but must be true or false. Using true (the default) instead.
```

Before an unreadable file is replaced, it is renamed to `smartmobs.json.bak`. If that name exists, the next free name of `smartmobs.json.bak.1`, `smartmobs.json.bak.2` and so on is used, so no earlier backup is overwritten. The log says where the file was moved.

## Options

### General

Shared by every mechanic. The group is `general`.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `schemaVersion` | The version of the file's layout. Raise it only as the documentation of a newer version says. A file with a newer version than this build reads is replaced. | `1` | `1` |
| `tickIntervalTicks` | How many server ticks pass between two runs of the shared periodic pass of the mechanics. 20 ticks are one second. | 1 to 200 | 10 |
| `worldStageDays` | The first game day of world stages 2, 3 and 4, in that order. Stage 1 is everything before the first entry. | Three whole numbers, each from 0 to 100000, each greater than the one before | `[8, 24, 48]` |

The world stages and the pressure levels they lead to are described in [DESIGN-PRINCIPLES.md](DESIGN-PRINCIPLES.md). The default days are starting points and have not been playtested.

### Revenge

The group is `revenge`. The mechanic is described in [MECHANICS.md](MECHANICS.md#31-revenge). It is not implemented yet, so `enabled` has no effect.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the revenge mechanic runs. | `true` or `false` | `true` |

### Reinforcements

The group is `reinforcements`. The mechanic is described in [MECHANICS.md](MECHANICS.md#32-reinforcements). It is not implemented yet, so `enabled` has no effect.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the reinforcements mechanic runs. | `true` or `false` | `true` |

### Retreat

The group is `retreat`. The mechanic is described in [MECHANICS.md](MECHANICS.md#33-retreat). It is not implemented yet, so `enabled` has no effect.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the retreat mechanic runs. | `true` or `false` | `true` |

### Flee

The group is `flee`. The mechanic is described in [MECHANICS.md](MECHANICS.md#34-flee). It is not implemented yet, so `enabled` has no effect.

| Key | Meaning | Range | Default |
| --- | --- | --- | --- |
| `enabled` | Whether the flee mechanic runs. | `true` or `false` | `true` |

## Adding an option

1. Add a constant to `ConfigOptions` in `src/main/java/io/github/zbvirus/smartmobs/config/`, in the mechanic's group. The type of the constant decides how the value is read, written and validated: a boolean, an integer, a decimal or a list of integers, each with its default and, for numbers, its range.
2. Read the value in the mechanic through `ConfigManager.config()` and the typed getter for the option.
3. Add the option to the mechanic's table in this document, in the same change.

## Cost

The file is read twice at most per server session: once when the server has started, and once for each `smartmobs reload`. The mod does nothing with the file per tick. The values are held in memory after they are read.

## Code

The config lives in the package `io.github.zbvirus.smartmobs.config`.

| Class | Role |
| --- | --- |
| `ConfigOptions` | Every option and the schema of the file. A mechanic adds its options here. |
| `ConfigOption` | One option: its group, key, type, default and range. |
| `ConfigSchema` | The groups of the file and their order. |
| `SmartMobsConfig` | The validated values, read through typed getters. |
| `ConfigLoader` | Reads, validates and writes the file. It has no dependency on Minecraft. |
| `ConfigManager` | Loads the file when the server has started, holds the values in use and reloads them. |
| `ReloadCommand` | The `smartmobs reload` command. |
