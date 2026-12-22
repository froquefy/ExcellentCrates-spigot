<div align="center">
  <img src="https://nightexpressdev.com/excellentcrates/img/brand/logo.png">
</div>

**ExcellentCrates** it is a modern, feature-rich, modular crate & lootbox plugin with an intuitive in-game GUI editor and smooth animations. Easily set up custom rewards, batch openings, portable crates, and fine-tuned limits without touching config files.

# This fork

froquefy's fork of [ExcellentCrates](https://github.com/nulli0n/ExcellentCrates-spigot), branch `froq`: upstream
7.4.0 (commit `ea31b93` of `rewrite`) with one fix on top, built as `ExcellentCrates-7.4.0-froq.<n>.jar` by
`froq/build.sh` (Java 25, fetched by Gradle), on nightcore 2.17.2. GPL-3.0, as upstream.
It replaces the released jar as it is: same plugin name, data, commands, permissions and API.

Besides the fix below, it builds against nightcore 2.17.2 (upstream names 2.17.1, which the nightcore repository does
not have), and `keys/storage/controller/KeyStorageDataSaveController.java` keeps its save task among the controller's
tasks: in upstream 7.4.0 every `/crates reload` started one more save timer beside the old one. And
`excellentcrates.keys.command.giveall.included` stays op only, as in 7.2.0: upstream 7.3.0 gives it to everyone, so a
`cratekey giveall` would reach every player online (`keys/permission/KeyPerms.java`).

**The bugs (found 2026-12-16 and 17), all of physical keys:**

| In upstream 7.2.0 to 7.4.0 | What happened |
| --- | --- |
| `cratekey give`, `giveall`, a refunded key, to an online player without room for the whole amount | nothing given, nothing kept: the keys were gone |
| given to a dead player | in the dead player's inventory, gone at the respawn |
| given to an offline player | kept as unclaimed, but handed over only with `excellentcrates.keys.command.redeem` or `excellentcrates.keys.auto.redeem`, and only when all of them fit |
| an offline give, then a join before the next save (`data_save_interval`) | the row read at the login replaced the change: the key was gone |
| unclaimed keys redeemed, then a relog before the next save | the same: the keys came a second time |
| several offline gives in one tick, to a player whose account was not loaded | each worked on a copy of its own, and only one counted |
| a stop of the server before the next save | unsaved accounts were not saved |

**What it does instead:**

- What fits comes at once; **the rest waits as unclaimed** and is written to the database at once. The player is told.
- Unclaimed keys are **handed to every online player by themselves**, with no command and no permission, as many as
  fit, within `unclaimed_delivery_interval` seconds of there being room. After a join they wait 3 s first. A player
  whose keys still have no room then is told once.
- **A dead player, and one whose inventory another plugin holds, gets nothing until it is over.** The second is any
  player with one of the metadata keys of `unclaimed_delivery_hold_metadata`: FroqCore's `froq-held` covers duels,
  parkour runs and spectating, so a key never lands in a duel kit or among the parkour tools.
- **Exactly once, also across a crash.** The keys and a receipt (an id and the amount, in the player's own data) are
  saved together in the player's file; then the amount is taken off the account together with the receipt's id
  (`last_delivery`, a column added by itself to `key_storage`); once the database has it, read back since the
  database layer prints a failed write and does not report it, the receipt goes. A receipt found later was cut off:
  its amount is taken off unless the account already names its id. A row that was not written is tried again every
  save interval, and nothing more of that key is handed over meanwhile.
- A cached account is never replaced by a row read from the database. The caches of the crate cooldowns, the reward
  cooldowns and the reward limits work on the same class, so a quick relog no longer takes those back either.
- `cratekey redeem` hands over what fits instead of all or nothing. Virtual keys, `get`, `drop` and `remove` are as
  before.

**What can still be lost:** in a crash only, a key that went straight into the inventory, with everything else picked
up since the player's last save, as any item; and one that had to wait, in the milliseconds before the database has it.

**Back to the released jar:** it runs on the same data, the extra column is left alone; unclaimed keys then wait for the
redeem command again.

**Settings**, in `config/keys.core.yml`, added by itself to an existing file:

| Key | Default | |
| --- | --- | --- |
| `unclaimed_delivery_interval` | `2` | seconds between two rounds; `0`: no rounds, unclaimed keys come as in upstream |
| `unclaimed_delivery_hold_metadata` | `froq-held` | metadata keys of a held player, separated by commas |

**Messages**, in `lang/lang_<code>.yml`, added by themselves, in Polish: `keys.key.give.waiting_space` (no room),
`keys.key.give.waiting_busy` (dead or held), `keys.key.give.delivered`; each with `%amount%` and `%key_name%`.

**Hiding other players' rewards (froq.3, operator 2026-12-22):** `/dropy`, for every player and with no permission, hides
the reward broadcasts of other players and shows them again; one's own always come. The choice is kept in the player's
data (`reward_broadcasts_hidden`). Its name (empty: no command) and its two texts are `hide_command` in
`config/rewards.broadcast.yml`, added by themselves. Code: `reward/broadcast/message/HiddenBroadcasts.java` and
`BroadcastHideCommand.java`.

**Tests:** `./gradlew :crates-plugin:test`, and against a running server mc_dev's
`tools/mcbot/scenarios/excellentcrates-keys-*.js`.

**A new upstream version:** merge or rebase `froq` onto its commit. The fix is in `keys/balance/`, `keys/storage/`,
`keys/config/settings/KeyCoreSettings.java`, `keys/lang/KeyLang.java` and `engine1/data/` (`engine/data/` before
7.3.0). From 7.3.0 a controller either listens (`BaseEventController`) or runs tasks (`BaseTaskController`);
`KeyDeliveryController` listens and keeps its one `NightTask` itself. The fork goes away once
upstream keeps what does not fit and saves before it loads.

---

# 🔵 Features

- **In-Game GUI Editor** - Build your crates, keys, and rewards right in-game with easy menus, single-click buttons, and clean text popups.
- **Modularity & Extensibility** - Turn off anything you don't need so it never bugs you, or easily plug in your own custom animations and features with the dev API.
- **Infinite Keys** - Make as many keys as you want, link multiple keys to one crate, or turn any item in your hand into a key with a couple of clicks.
- **Custom Rewards & Hype Broadcasts** - Hand out unlimited rewards with items and commands, set limits and cooldowns, and shout out big wins to the whole server in chat!
- **Pickable Rewards** - Create chill, non-gambling crates where players simply pick the exact reward they want!
- **Cool Opening Animations** - Treat players to fun opening rollouts, customize pre-made animation profiles, or code your own from scratch.
- **Blocks, Particles & Holograms** - Drop crates anywhere in one click, style them with vanilla particles, and show built-in floating holograms with zero hassle.
- **Bulk Opening** - Got tons of keys? Skip the slow grind and pop open as many crates as you want all at once through a neat little menu.
- **Instant Fast Opening** - Don't feel like waiting on animations or menus? Just hold Shift-click and grab your loot on the spot.
- **Easy Key & Payment Choice** - Let players pick how they want to pay or which key to use, while the menu shows what they can afford.
- **Portable Crates** - Turn crates into pocket-sized lootboxes that players can carry around in their inventory or pick up off the ground.
- **Reward Previews** - Let players see what's inside before opening, showing off cool icons, chances, limits, and lore with placeholders.
- **Opening History** - Keep an eye on who opened what, which keys were used, and what dropped via clean console logs and log files.

# 🔵 Gallery

![Crates](https://nightexpressdev.com/excellentcrates/img/overview/crates.png)
![GUI Editor](https://nightexpressdev.com/excellentcrates/img/overview/editor.png)
![Opening Options](https://nightexpressdev.com/excellentcrates/img/overview/opening.png)
![Preview GUI](https://nightexpressdev.com/excellentcrates/img/overview/preview.png)

# 🔵 Getting Started

Please view the [documentation](https://nightexpressdev.com/excellentcrates) for requirements and installation instructions.

# 🔵 Donate

If you like my work or enjoy using my plugins, feel free to [Buy me a coffee](https://ko-fi.com/nightexpress) :) Thank you! 🧡