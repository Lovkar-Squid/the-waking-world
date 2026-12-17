# 0.3.0-beta.10: the Titan's Void Spear

Build plan for a team of agents: chunks built one after another, each reviewed and verified by others before it merges into the branch
`titan-spear` (made from the released 0.3.0-beta.9 commit 36c7ecd). Paths are relative to the repo root; Java paths below
`src/me/lovkar/wakingworld/` are written without that prefix.

Working name: **Titan's Void Spear**. The owner picks the final name (see "Owner questions"). The registry id is the neutral
`wakingworld:titan_spear`, so a rename changes only `en_us.json`.

---

## 1. Goal and the owner's words

The owner (Lovkar), 17 Dec 2026, in Slovenian:

> "za waking world sem razmišljal da, ko premagaš titana bi dobil še neko ful kul orožje (ki ga lahko dobiš samo 5 krat na celi server)"

> "Mešanica rezila praznine in Kopija? Pa da ma ful dobre animacije pa efekte pa zvoke. (na serverju do max 5 na singleplayer pa kolikor želijo)"

In English: beating the Titan should give a really cool weapon that can be obtained only 5 times on the whole server. It is a mix of a void
blade and a spear, with really good animations, effects and sounds. On a server there are at most 5; in singleplayer, as many as players like.

He was shown and accepted this design:
- In hand: a long blade on a spear shaft. It reaches further than a sword and hits several mobs in a sweep, with violet End sparks.
- Right-click, hold and release: it is thrown like a trident and leaves a void trail.
- Where it lands, a void rift opens. The rift is a swirl of dark particles that pulls mobs in for 2-3 seconds, then bursts with a shockwave,
  damage and knockback.
- Then the spear flies back to the thrower on an arc, with an echo. The rift has a cooldown of a few seconds so it is not too strong.
- It has its own 3D model in hand and in flight: a black-violet blade with a faint glow. It has animations for the wind-up, the spin in
  flight and the return, and sounds for the charge, the flight whoosh, the rift hum, the burst and the return.
- On a dedicated server there are at most 5 copies ever (a config value, default 5). Each Titan win gives one spear to the player who did the
  most damage, one per player. Each copy is numbered I/5 to V/5 and its owner's name is engraved in the tooltip. Copies are indestructible:
  they do not burn, do not despawn and do not wear out. After the fifth, the Titan gives none and chat says all are claimed. In singleplayer
  (an integrated server) every win gives one, with no limit.

---

## 2. The design in testable terms

### 2.1 Numbers next to the gear it competes with

| | Damage | Attack speed | DPS (full charge) | Reach | Special |
|---|---|---|---|---|---|
| Netherite sword (vanilla) | 8 | 1.6 | 12.8 | 3.0 | sweep 1 dmg (+Sweeping Edge) |
| Trident (vanilla) | 9 melee, 8 thrown | 1.1 | 9.9 | 3.0 | throw; Loyalty return |
| Colossus Hammer (this mod) | 12 | 0.7 | 8.4 | 3.0 | slam 9-25 dmg in 6-9.6 blocks, 8 s cooldown, x1.5 on colossi |
| **Titan's Void Spear** | **10** | **1.2** | **12.0** | **4.5** | sweep 6 dmg; throw 9; rift 14 -> 7 dmg in 5 blocks, 8 s cooldown |

Why this is strong but fair:
- **Single-target damage is about the same as a netherite sword** (12.0 against 12.8 DPS). The spear wins on reach, crowd control and one
  ranged burst, not on raw damage, so it does not make every other weapon pointless. Sharpness and the other damage enchantments add the same
  amount to both.
- **The hammer stays the colossus-breaker.** The spear gets no bonus against colossi, and the hammer keeps its x1.5 (`ColossusHammerItem.VS_COLOSSUS`).
- **The rift is about as strong as the hammer's slam, but slower and riskier.** The hammer slams instantly at your feet every 8 s. The spear must
  be aimed, is out of your hand for about 4-5 s, and leaves you without your melee weapon meanwhile. The burst also falls off to half damage
  at the edge.
- **No terrain damage at all**, so `terrainDamage`, `Sanctuary`, colonies and the spawn shelter are never involved.

### 2.2 Melee

- Attribute modifiers on `MAINHAND`, built like `ColossusHammerItem.attributes()`:
  - `ATTACK_DAMAGE` +9, using `BASE_ATTACK_DAMAGE_ID`, so the total is 10.
  - `ATTACK_SPEED` -2.8, using `BASE_ATTACK_SPEED_ID`, so the total is 1.2.
  - `ENTITY_INTERACTION_RANGE` +1.5, with id `wakingworld:titan_spear_reach`, so reach is 4.5 blocks in survival.
  - `SWEEPING_DAMAGE_RATIO` +0.5, with id `wakingworld:titan_spear_sweep`. Vanilla sweep damage is `1 + ratio * damage`, so it deals 6 to each
    swept mob before enchantments. Sweeping Edge adds on top as usual.
- **Sweep** uses vanilla's sweep path:
  - `canPerformAction(stack, ItemAbilities.SWORD_SWEEP)` returns true. `getSweepHitBox` returns `target.getBoundingBox().inflate(2.0, 0.5, 2.0)`.
  - That gives full charge only, no sprint, no crit, as in vanilla.
  - The builder must read `Player.attack` in `libs/mc-client.jar` (javap -c). If vanilla still caps swept mobs at 3 blocks from the player
    (`distanceToSqr < 9`), add our own sweep in `postHurtEnemy`. That sweep needs attack strength >= 0.9, which the item must record in
    `hurtEnemy` before the vanilla reset. It applies the same box and the same 6 damage, using `damageSources().playerAttack(player)`.
- **Melee sparks**, on the server, on every hit that lands:
  - On the target: 6 `WakingParticles.ember(0xB266FF, 0.6f)` with spread 0.3, plus 4 `END_ROD` with speed 0.05.
  - On a sweep: 8 `ember(0x8A3CFF, 0.5f)` placed along a 100-degree arc, 2.2 blocks in front of the player at chest height, plus vanilla
    `SWEEP_ATTACK`.
  - Sound `item.titan_spear.hit` (or `.sweep`) as in the sound table.
- Enchantable with the usual weapon set: add the item to the tags `minecraft:enchantable/sharp_weapon`, `enchantable/weapon` and
  `enchantable/fire_aspect`. It does not get the durability tag (Unbreaking and Mending would be useless) or the trident tags (Loyalty,
  Riptide and Channeling are replaced by the spear's own return). `getEnchantmentValue` = 10.

### 2.3 Throw, rift, return (the entity `wakingworld:titan_spear`, class `entity/ThrownTitanSpear`)

**Charge**
- `use()` calls `startUsingItem`. Settings:
  - `getUseAnimation` = `UseAnim.SPEAR` (vanilla raised-arm pose in first and third person).
  - `getUseDuration` = 72000.
- A release with fewer than **10 ticks** held does nothing, as for a trident.
- Refused while the item has a cooldown, and for a hollow copy on a limited server (2.6). A refusal shows an action-bar line and returns `fail`.

**Throw**
- On release, the stack leaves the inventory, **in creative too**, so a throw can never duplicate it. The slot index is remembered.
- The entity carries the full `ItemStack` with all its components.
- Velocity is **2.5 blocks/tick** along the look vector, with inaccuracy 0 and gravity **0.05 blocks/tick²** (trident values). In water, drag
  is 0.99 (trident).
- Cooldown **160 ticks (8 s)** on the item from the release. This is the config value `titan.spearCooldown`.

**Flight**
- At most **30 ticks** (about 70 blocks).
- The entity hits the first entity or block on its path, using `ProjectileUtil.getHitResultOnMoveVector`. Colossus parts count, so a throw
  at the Titan is credited to the thrower.
- If it hits nothing in 30 ticks, it stops where it is and the rift opens in mid air.

**Hit**
- On an entity: **9 damage**, from `damageSources().trident(spear, owner)`.
  - The rift centre is the hit entity's position + 0.5 y.
  - The thrower is never hit, and nor are the thrower's tamed pets.
- On a block: the rift centre is the hit point, moved 0.3 blocks back along the face normal.

**Rift** (50 ticks = 2.5 s, from the impact)
- The spear hovers **1.5 blocks above the centre**, point down. Ticks 0-5 are the opening.
- During ticks 6-49 it pulls every **pullable** living entity within **7 blocks** of the centre:
  - Each tick: `v += dir * (0.06 + 0.10 * (1 - d/7)) * (1 - knockbackResistance)`.
  - Vertical pull is capped at 0.04 per tick.
  - Horizontal speed is clamped to 0.6 blocks/tick.
  - Inside 1.2 blocks the entity is held, with velocity multiplied by 0.5.
  - Then `hurtMarked = true`.
- Pullable means all of these:
  - An `Enemy` (monsters, slimes, phantoms and so on), or a `Mob` whose current target is the thrower.
  - Not a colossus, the Ender Dragon, the Wither or the mod's mage. Bosses are never moved.
  - Not a player, unless `titan.spearRiftHitsPlayers` is true and the server has PvP on. Such players are pulled at half strength, and
    the thrower never is.
  - Never villagers, golems, the mod's kingdom humans, MineColonies citizens, pets, armour stands or anything that is not an `Enemy`.
- **Probe target:** zombies (knockback resistance 0) standing 6 blocks from the centre on flat ground are within 2.5 blocks of it at tick 50.

**Burst** (tick 50)
- Every **burstable** living entity within **5 blocks** takes `14 * max(0.5, 1 - 0.5 * d/5)`. That is 14 at the centre and 7 at the edge.
  - The damage type is `wakingworld:void_rift`, with the spear as direct entity and the owner as causing entity.
  - Burstable is the same set as pullable, plus colossi, the Ender Dragon, the Wither and the mage, which take damage but are not moved.
  - A Titan hit this way is credited to the thrower (2.4).
- Knockback, outward from the centre, for burstable entities that are also pullable:
  - Horizontal `1.3 * (0.6 + 0.4 * (1 - d/5)) * (1 - kbRes)`.
  - Vertical `+0.45`.
- No blocks are touched.

**Return**
- It starts 4 ticks after the burst. The spear rises 1.5 blocks during those ticks, then flies home with no physics (`noPhysics`, it passes
  through blocks) and **hits nothing**.
- Path: a quadratic Bezier.
  - Start: the hover point.
  - End: the owner's eye position minus 0.4 y, **re-read every tick**.
  - Control point: the midpoint + `(0, min(10, 3 + 0.15 * distance), 0)`.
  - Duration `T = clamp(round(distance / 1.4), 10, 36)` ticks.
- **Caught** when it is within 1.5 blocks of the owner or `t >= T`:
  - The stack goes back into the remembered slot if that slot is empty, else any free slot.
  - Else it drops at the owner's feet as a protected item (2.6) that only the owner may pick up (`setTarget(owner)`), with action bar
    `chat.wakingworld.titan_spear.full`.
  - `player.swing(MAIN_HAND, true)` plays the catch flick.
- **No return possible**: the owner is offline, dead, in another dimension or more than 96 blocks away when the return starts, or the entity
  was loaded from disk without its owner.
  - The spear drops as a protected item at the rift centre.
  - Over the void it drops at `VoidGuard.nearestGround(level, centre, 48, null)`. If there is no ground, it drops at the level's spawn: the End
    uses `ServerLevel.END_SPAWN_POINT`, other levels `getSharedSpawnPos()`.
  - An online owner gets the action-bar line `chat.wakingworld.titan_spear.left_behind`.
- **Save and load in any state**:
  - Keys: `Stack` (the full stack, `ItemStack.save`), `Owner`, `Slot`, `State` (FLYING / RIFT / RETURNING), `Age`, `RiftTick` and `Centre`.
  - A spear in RIFT or RETURNING state after a load either continues or, without its owner, drops as above.
  - The entity never despawns and is `fireImmune()`.

### 2.4 Who gets the spear (the damage map)

- **Damage map**, in `ColossusEntity`:
  - `Map<UUID, Dealt>` in insertion order (`LinkedHashMap`), where `Dealt = {name, damage, firstHitGameTime}`.
  - Saved in the entity's NBT as the list `SpearDamage`, with `Id`, `Name`, `Damage` and `First`.
  - It covers every colossus, which is cheap, but only the Titan uses it.
- **What counts as damage dealt by player P** (P = `source.getEntity() instanceof ServerPlayer`, so arrows, the thrown spear, the burst and the
  hammer slam all count):
  - Health actually removed. In `actuallyHurt`, `before = getHealth()`, then `super.actuallyHurt(...)`, then `max(0, before - getHealth())`.
    That is after armour, after the core floor, and with nothing counted when i-frames blocked the hit.
  - Plus damage put into an unbroken core in `hurtPart`: `min(amount, coreHealth() - coreDamage[core])` before it is added.
  - The cores carry most of a real fight, because the floor keeps health from falling while more than two cores beat. Counting health
    alone would reward whoever lands the last hits.
- **Decision**: in `tickDeath` at `t == 1`, after the existing credit loop, **only for the Titan** (`isTitan()`).
  - It runs once per Titan: a saved flag `SpearDecided` makes sure a Titan reloaded mid-death never decides twice.
  - It calls `TitanSpears.decide(server, this)`. That reads the ledger (2.5) and the pure rules (`titanspear/SpearRules`), then records the
    result.
- **Rules** (`SpearRules.pick`, pure Java, tested in HeadlessCheck):
  1. Rank players by damage, highest first. A tie goes to the earlier `firstHitGameTime`.
  2. Total = the sum of all players' damage. A player is **eligible** if they are the top player, or their share is at least
     `titan.spearMinShare` (default 0.10).
  3. **Limited** scope (2.7): if the ledger already holds `spearMaxCopies` copies, the result is ALL_CLAIMED and nobody gets one.
  4. Limited scope: walk the ranking and give the spear to the first eligible player who has **never claimed a copy** (ledger, by UUID).
     - If that is the top player, the result is TOP.
     - If it is someone lower, the result is PASSED: the top player already has one and it passes down. This is the recommended default,
       config `titan.spearPassDown = true`.
     - If no eligible player is left, the result is NOBODY. The count does not change and the Titan gives none this time.
     - With `spearPassDown = false`, only the top player can win, and if they already hold one the result is NOBODY.
  5. **Unlimited** scope: the top player always gets one (TOP), even if they already have copies.
  6. No player damage at all (the Titan was killed by `/kill` or by mobs): the result is NOBODY, with no chat line.
- Online status is **not** needed to win: a winner who logged out or died far away still wins. The copy waits in the ledger as PENDING
  and is delivered when they are online (2.5).

### 2.5 The ledger: how "max 5" and "one per player" are remembered

- New `SavedData` `titanspear/TitanSpearLedger`, NAME `wakingworld_titan_spears`.
  - It always lives in the **overworld's** storage: `server.overworld().getDataStorage()`, as `story/Welcome` does. The Titan dies in the
    End, and storage is per dimension.
- Each **copy** stores:
  - `n`: 1-based, never reused.
  - `owner`: the claimer's UUID.
  - `ownerName`: the profile name at the claim.
  - `token`: a random long.
  - `claimedGameTime` and `claimedDay`.
  - `limited`: whether it was issued under the limited scope.
  - `state`: PENDING or DELIVERED.
  - `deliverAfter`: a game time.
  - `lastSeenHolder`, `lastSeenName` and `lastSeenTime`.
- **Count** = the number of copies issued under the limited scope (`limited == true`). This count **never goes down** (2.8).
- `deliverAfter` = the game time of the decision + 489 ticks: `DEATH_FINAL - 1 + 20`, when the pillar of light rises.
- **Delivery**: a `ServerTickEvent.Post` handler runs every 20 ticks and on `PlayerLoggedInEvent`.
  - It gives each PENDING copy whose `deliverAfter` has passed to its owner if the owner is online, in any dimension.
  - It puts the stack into the inventory, else drops it at their feet as a protected, owner-only item.
  - It then sets DELIVERED and plays the claim ceremony (3.5).
- **Ledger file**: on a `/reload` or server restart between the decision and the delivery, nothing is lost: the copy is already written and
  `setDirty()`.

### 2.6 The copy itself: number, engraving, hollow copies

**Data component** `wakingworld:titan_spear_mark`, a record `SpearMark(int n, int cap, UUID owner, String ownerName, long token)`:
- It has a `Codec` and a `StreamCodec`, and is network-synchronised so the client can draw the tooltip.
- It is registered with a `DeferredRegister.DataComponents` (`DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MODID)`).
- `cap` = `spearMaxCopies` at the claim for limited copies, 0 for unlimited ones.

**Tooltip**, in this order:
1. Limited copy: `Copy I/5` in `LIGHT_PURPLE`, bold, for example. Unlimited copy: `Copy VII` (a Roman numeral, no cap).
   - Roman numerals come from `SpearRules.roman(int)` and are tested for 1-3999.
2. `Engraved: <ownerName>`, in `DARK_PURPLE` italic. The engraving names the claimer and never changes, even when the spear is given away.
3. The lore lines `.tooltip` and `.tooltip2` in `GRAY`. The hold-to-throw hint is `.tooltip3` in `DARK_GRAY` italic.
4. A **hollow** copy shows `Hollow: never won` (no mark) or `Hollow: this copy was reissued` (a stale token), in `DARK_RED`.

**Hollow copies on a limited server.** A stack is hollow if either is true:
- It has no mark (from `/give`, JEI or EMI cheat mode, or a creative tab of another mod).
- Its token does not match the ledger's token for that number (a forged mark, or a copy an operator re-issued).

A hollow copy still works in melee (attributes are static), but it **cannot be thrown**: action bar `chat.wakingworld.titan_spear.hollow`.

In unlimited scope, unmarked stacks work fully, for creative play and testing.

### 2.7 Dedicated server against singleplayer

- **Limited** = `SpearRules.limited(server.isDedicatedServer(), titan.spearLimitOn)`:

  | `spearLimitOn` | Dedicated server | Integrated server (singleplayer, LAN) |
  |---|---|---|
  | `"dedicated"` (default) | limited | unlimited |
  | `"always"` | limited | limited |
  | `"never"` | unlimited | unlimited |

- LAN counts as singleplayer by default. It is the host's own world, and the owner said "na singleplayer pa kolikor želijo" ("in
  singleplayer, as many as they want"). A LAN host who wants the cap sets `"always"`.
- `MinecraftServer.isDedicatedServer()` is in the compile jar; checked with javap on `libs/mc-client.jar`. Do not use
  `FMLEnvironment.dist`: a client jar also runs an integrated server.
- A world moved from singleplayer to a dedicated server keeps its ledger. Copies issued there carry `limited = false` and do not count, so a
  server started from a singleplayer world still has its 5. This is the recommended default; the probe tests it.

### 2.8 Lost copies

A copy that is lost anyway does **not** give its number back, and the count never goes down. Reasons:
- **No re-rolls.** Otherwise a copy dropped in a trash can (from another mod) or `/kill`ed by a friendly op would re-open the race.
- **No sixth copy.** A copy that only looks lost (hidden in a chest, held by an offline player) would come back as a sixth.
- **The owner said 5 ever.**

**The operator fix** is `/wakingworld titanspear reissue <n> [player]` (permission 2):
- It makes a fresh stack with the **same number**, the original engraving and a **new token**, which hollows any old stack.
- It gives the stack to `player`, or to the original owner, now or as PENDING.
- It logs `titan spear <n> reissued by <op> to <player>`.

**Other commands**:
- `/wakingworld titanspear list`: number, owner, state, last seen holder and time, and a `!` when the same number was seen in two
  inventories within 10 s.
- `/wakingworld titanspear count`: claimed/cap, and limited or unlimited here.

**How to register them**: in their own class `command/TitanSpearCommands`, as a second `Commands.literal("wakingworld")` tree registered in
`RegisterCommandsEvent`. Brigadier merges literals with the same name. Do not edit the long recovered chain in `WakingCommands.java`.

### 2.9 Indestructible

- **Item properties**: `stacksTo(1)`, `fireResistant()`, `rarity(Rarity.EPIC)`, **no durability**. A non-damageable item never wears out, and
  this also rules out repair recipes and anvil repair.
- **Dropped stack** (`ItemEntity`): handled in an `EntityJoinLevelEvent` listener, as `ritual/DragonEggGuard.onJoin` does for the egg:
  - `setInvulnerable(true)`: no fire, lava, cactus, explosions, anvils or wither damage.
  - `setUnlimitedLifetime()`: it never despawns.
  - The item's `canBeHurtBy(stack, source)` also returns false, as a second guard.
- **Void**: `onEntityItemUpdate`. When `y < level.getMinBuildHeight() - 4`, the item is moved to `VoidGuard.nearestGround(level, pos, 48, null)`
  with velocity zero. Otherwise it goes to the level's spawn point (2.3), with 20 `REVERSE_PORTAL` particles and an `ENDERMAN_TELEPORT`
  sound.
  - This works in every dimension, not only the End, and has no time limit, unlike `VoidGuard.watch`.
- **What still removes a copy** is operator power: `/kill` on the item entity, `/clear`, and trash blocks or void chests of other mods. Each is
  a "lost" copy (2.8).

### 2.10 Never crafted, copied or looted

- **Crafting and loot**:
  - No recipe, loot table, loot modifier, villager or wandering trade, or archaeology entry names the item.
  - The only data files that name it are its advancement and its tags.
  - Verified with a grep (chunk C2).
- **Creative tabs**: the item is not added to the mod's tab or to any vanilla tab. A creative player on a server cannot pick it from the
  inventory screen.
- **Creative copy**:
  - A creative player can clone a stack in their own inventory (middle-click). On most servers creative means operator.
  - The mod cannot tell a clone from the original, because the token is the same.
  - On a limited server, if one inventory holds two stacks with the same number and token, the extra ones are removed, with a WARN log.
    This check runs every 100 ticks in `inventoryTick`.
  - Clones across players are logged: the ledger's last-seen check WARNs when the same number is seen in two different players' inventories
    within 200 ticks. They are shown with `!` in `list`.
- **Operator powers**: ops can `/give` an unmarked stack (hollow on a limited server) or forge a mark with `/give ...[wakingworld:titan_spear_mark=...]`.
  A forged token is hollow unless it copies the ledger's token. The mod trusts operators, as vanilla does. The ledger (`list`) is the record of
  truth.

### 2.11 Config (server config `[titan]`, after `dragonEggEveryDragon`)

| Key | Type | Default | Range | Meaning |
|---|---|---|---|---|
| `spear` | bool | `true` | | The Titan gives spears at all. Off: nothing is awarded, existing copies keep working. With no config loaded: `false`. |
| `spearMaxCopies` | int | `5` | 1-100 | Copies ever, under the limited scope. |
| `spearLimitOn` | string | `"dedicated"` | `dedicated`, `always`, `never` | Where the cap applies (2.7). Use `defineInList` with an `ArrayList`, not `List.of` (ConfigCheck's own note: `List.of` cannot be asked about null). |
| `spearPassDown` | bool | `true` | | A top player who already has a copy passes it to the next eligible player. |
| `spearMinShare` | double | `0.10` | 0.0-1.0 | The share of total player damage needed to win a passed-down copy. |
| `spearCooldown` | int | `8` | 2-60 | Seconds of item cooldown after a throw. |
| `spearRiftHitsPlayers` | bool | `false` | | The rift pulls and the burst hurts other players too (only with PvP on). |

Accessors follow the `loaded() ? X.get() : default` pattern. `spear()` answers `false` when unloaded, like every other switch. ConfigCheck
asserts the seven paths, the defaults on an empty corrected config, and `spear() == false` with no config loaded.

### 2.12 Chat lines (keys in `en_us.json`)

| Key | Who sees it | English text |
|---|---|---|
| `chat.wakingworld.titan_spear.claimed` | all players, every dimension (`server.getPlayerList().broadcastSystemMessage(c, false)`) | `%1$s has claimed the Titan's Void Spear - copy %2$s of %3$s.` (LIGHT_PURPLE) |
| `chat.wakingworld.titan_spear.claimed_free` | all players | `%1$s has claimed a Titan's Void Spear (copy %2$s).` |
| `chat.wakingworld.titan_spear.passed` | the top player | `You already carry a spear: this one passes to %1$s.` (GRAY italic) |
| `chat.wakingworld.titan_spear.last` | all players, once, with the claim of the last copy | `All %1$s spears are claimed. The Titans will give no more.` (DARK_PURPLE) |
| `chat.wakingworld.titan_spear.all_claimed` | everyone in the damage map who is online, at a later win | `The Titan falls, but all %1$s spears were claimed long ago.` (GRAY) |
| `chat.wakingworld.titan_spear.nobody` | everyone in the damage map who is online | `No one here is owed a spear: the Titan gives none this time.` (GRAY) |
| `chat.wakingworld.titan_spear.found_you` | the owner, at a delayed delivery | `The spear you won has found you: copy %1$s.` |
| `chat.wakingworld.titan_spear.full` | action bar | `Your hands are full: the spear lies at your feet.` |
| `chat.wakingworld.titan_spear.left_behind` | action bar | `The spear could not find its way back. It waits where the rift was.` |
| `chat.wakingworld.titan_spear.hollow` | action bar | `This spear is hollow. It was never won, and the void will not answer it.` |

The cooldown has no text line: the vanilla cooldown overlay on the item shows it.

Roman numerals are used in the copy number (`I`, `II`...). The cap is shown in Arabic digits, as the owner wrote it: `I/5`.

---

## 3. The look

### 3.1 Model (hand-built JSON, `models/item/titan_spear.json` and friends)

- **The 3D model `titan_spear_3d.json`** is hand-written cuboids, like `colossus_hammer.json`.
  - It carries `"credit": "The Waking World - Lovkar & Claude"` and `"gui_light": "front"`.
  - The long axis is Y, from y = -12 to y = 32 (44 model pixels). All coordinates stay within the legal -16..32 range.
  - Element rotations use only the legal steps -45 / -22.5 / 0 / 22.5 / 45.

  | Element | From -> to (x, y, z) | Texture | Note |
  |---|---|---|---|
  | pommel | 6.5,-12,6.5 -> 9.5,-9,9.5 | shaft (end-stone band area) | 45-degree Y rotation, which reads as a gem cap |
  | shaft_low | 7.25,-9,7.25 -> 8.75,10,8.75 | shaft | 1.5 px thick |
  | grip | 7,-2,7 -> 9,6,9 | shaft (purpur wrap rows) | |
  | shaft_high | 7.25,10,7.25 -> 8.75,16,8.75 | shaft | |
  | collar | 6,16,7 -> 10,18,9 | shaft (end-stone band) | |
  | horn_l, horn_r | 3.5,17,7.5 -> 6,20,8.5, mirrored | blade | Z rotation +/-22.5: a crescent guard |
  | blade_base | 5.5,18,7.5 -> 10.5,24,8.5 | blade | 1 px thick |
  | blade_mid | 6,24,7.5 -> 10,29,8.5 | blade | |
  | blade_tip | 7,29,7.5 -> 9,31,8.5 | blade | |
  | point | 7.5,31,7.5 -> 8.5,32,8.5 | blade | |
  | vein | 7.75,19,7.4 -> 8.25,31,8.6 | glow | proud of both faces by 0.1; `neoforge_data` block and sky light 15 (faint glow) |
  | shard_l, shard_r | 4,14,7.5 -> 5,15,8.5, mirrored | glow | 45-degree rotation, emissive; "floating" void chips beside the collar |

- **Display transforms**: the in-hand transforms hold the spear like a trident.
  - Third person: rotation `[0, 90, 0]` rotated so the blade points up and forward, scale about 1.0. Tune by eye in the in-game check.
  - First person: angled about 25 degrees off the camera so the blade reaches into the upper middle of the screen.
  - Values are tuned in C4, and the orchestrator fine-tunes them in game.
- **Emissive glow**: element-level `neoforge_data` with `block_light`/`sky_light` (NeoForge `ExtraFaceData`).
  - The builder confirms the JSON key with javap on `libs/neoforge-21.1.249-client.jar` before relying on it.
  - If it is not supported in this version, the vein uses the brightest texture colours only, which is still acceptable.
- **The GUI sprite `titan_spear_gui.json`** is `item/generated` with a 32x32 `titan_spear` sprite: a diagonal spear, blade top right, the same
  layout as vanilla's trident icon.
- **`titan_spear.json`** uses `"loader": "neoforge:separate_transforms"`.
  - `base` is the 3D model.
  - The perspectives `gui`, `fixed` and `ground` use the sprite model, as vanilla does for the trident.
  - The builder confirms the loader id in `libs/neoforge-21.1.249-client.jar` (`SeparateTransformsModel`).
- **Thrown**: `client/ThrownTitanSpearRenderer` draws the stack with `itemRenderer.renderStatic(stack, ItemDisplayContext.NONE, ...)`. That
  context gives the 3D base model. Light is `max(packedLight, LightTexture.pack(10, 10))` so the spear is never black in the dark End.
  Enchanted copies keep their glint.

### 3.2 Textures (pixel art from code, `tools/textures/titan_spear.py`)

- One seeded script (`random.Random(1217)`) writes these files under `resources/assets/wakingworld/textures/item/`:
  - `titan_spear_blade.png`, `titan_spear_shaft.png` and `titan_spear_glow.png` (16x16 each).
  - `titan_spear.png` (32x32 GUI sprite).
  - Following BUILDING.md: edit the script, not the PNG.
- **Palette**, from `items32.py`'s Heart of the End so the two End treasures match:

  | Role | RGB |
  |---|---|
  | rim | (8,4,14) |
  | obsidian | (26,16,40) |
  | grain | (44,28,66) |
  | vein | (150,70,230) |
  | Titan violet `0xB266FF` | (178,102,255) |
  | core | (230,210,255) |
  | tear (accent) | (90,200,255) |
  | shaft | (34,30,40), (52,46,60) |
  | purpur wrap | (120,80,150), (150,108,178) |
  | end-stone band | (200,196,150), (230,226,178) |

- **Hand-made rules**, which the script enforces:
  - The blade's glowing veins are **hand-listed pixel coordinates** (a forked lightning line down the centre, two side branches), not noise.
  - Base fill grain is 18-22 % (the mod's recipe). Light comes from the top left (`lit` with `(-0.6,-0.7)`), with a 1 px dark `rim` outline on
    the sprite.
  - At most **12 colours** per texture, alpha only 0 or 255, no anti-aliasing and no blur.
  - The cyan tear appears in **exactly 2 pixels** (the tip and one spark on the sprite). It is an accent, not a theme.
  - The script asserts all of this and exits non-zero on a breach.
- **Contact sheet**: the script also writes `tools/out/titan_spear_sheet.png`, every texture at 8x with nearest-neighbour scaling on a mid-grey
  and a black background, for the reviewer to look at.

### 3.3 Model check without a game (`tools/model_preview.py`, new)

- A small Pillow renderer for the item model JSON format:
  - It reads elements, `from`/`to`, rotation, face UVs and textures.
  - It writes orthographic front, side and three-quarter views at 8 px per model pixel to `tools/out/titan_spear_model.png`.
  - It also writes the GUI sprite at 1x, 2x and 4x next to them.
- It exits non-zero when an element is out of -16..32, a rotation angle is illegal, a face references a missing texture, or two elements
  z-fight (identical coplanar faces).
- The reviewer of C4 must look at both PNGs (Read the image) and state in the review that the silhouette reads as a spear at 1x GUI size and
  that it is not a flat purple stick.
- Optional for the orchestrator: a Blender MCP render of the same JSON (`tools/colossus_blender.py` shows the pattern).

### 3.4 Animations

| Moment | What moves | Numbers |
|---|---|---|
| Wind-up (first person) | `UseAnim.SPEAR` arm raise, plus the item pulled back | `IClientItemExtensions.applyForgeHandTransform` while using, registered with `RegisterClientExtensionsEvent`. Over the first 10 ticks: translate z +0.15, y +0.05, rotate X -6 degrees, eased out-cubic. After full charge: a tremble of +/-0.008 at 2 Hz. The builder confirms the method names in the NeoForge client jar. |
| Wind-up (third person) | vanilla `UseAnim.SPEAR` pose | nothing extra |
| Wind-up (screen) | FOV tightens | `ComputeFovModifierEvent`: multiplier `1 - 0.08 * min(1, useTicks/10)` |
| Throw | arm swing | vanilla release |
| Outbound flight | points along velocity (yaw and pitch like `ThrownTridentRenderer`) and **rolls** about its long axis | 40 degrees/tick, interpolated with partial ticks |
| Rift hover | point down, 1.5 above the centre, turning about the vertical axis; bob | 12 degrees/tick; bob `0.1 * sin(age * 0.2)`; during ticks 0-5 it drops from impact height to the hover height, ease-out |
| Burst | a kick upward | +0.3 blocks over 2 ticks, then the return rise |
| Return | **tumbles end over end** about the axis perpendicular to the path | 30 degrees/tick; it eases to point-first for the last 4 ticks so it lands in the hand cleanly |
| Catch | first-person swing flick | `player.swing(MAIN_HAND, true)` |

### 3.5 Particles and screen effects

- **In hand (idle)**: on the client, every 10 ticks while in the main hand, 1 `ember(0xB266FF, 0.35f)` at a random point along the blade.
  Third person uses the hand position, first person a point 0.6 forward and 0.3 right of the eye.
- **Charging**: on the client each tick, 2 embers spiralling the blade, radius 0.25, 0.5 rad/tick. At full charge: a single
  `ring(0xB266FF, 0.25f)` at the hand.
- **Trail** (client, each flight tick, at the tail = position - 1.2 * direction):
  - 1 `SQUID_INK` with speed 0.01: the dark smear that makes it "void".
  - 2 `ember(0x8A3CFF, 0.5f)`.
  - Every 2 ticks, 1 `REVERSE_PORTAL`.
  - The same on the return, at half count.
- **Rift swirl** (client, driven by the synced `State` and `RiftTick`), each tick:
  - **3 spiral arms**: 4 particles per arm, alternating `SQUID_INK` and `ember(0x6A2BD9, 0.6f)`.
    - Spawned at radius 6.5 and angle `armBase + 0.35 * tick`.
    - Velocity tangential 0.18 plus inward 0.12, so they visibly swirl into the centre.
  - **The dark core**: 2 `SQUID_INK` and 1 `REVERSE_PORTAL` rising from the centre.
  - **Every 10 ticks**: a `ring(0x6A2BD9, 2.2f)` at centre height, read as the rift's rim.
- **Burst** (server, `sendParticles`, so all players see it):
  - `ring(0xB266FF, 1.7f)` (radius about 5).
  - 3 ticks later, `ring(0xE6D2FF, 2.0f)` (radius 6).
  - 3 `EXPLOSION`, 60 `END_ROD` with speed 0.6, 80 `REVERSE_PORTAL` with speed 0.8, 30 `SQUID_INK` with speed 0.3, and 1 `FLASH`.
- **Screen**: `broadcastEntityEvent` -> client `WakingWorld.hooks.shakeAt(centre, 0.8, 20)`, the existing API, for players within 20 blocks.
  No vignette and no blindness: the flash and the shake carry it.
- **Melee**: see 2.2.
- **Claim ceremony** (C5, server):
  - For 20 ticks a descending column: 6 `REVERSE_PORTAL` and 2 `END_ROD` per tick, falling from 12 blocks above the winner to the feet.
  - Then a `ring(0xB266FF, 1.2f)` at the feet, 40 `ember(0xB266FF, 0.8f)`, and the `claim` sound.

All particle counts are maxima on the server. Client-only effects skip spawning when `Minecraft.options.particles` is `MINIMAL`.

---

## 4. Sounds

The orchestrator makes the source files with ElevenLabs sound effects **before the build** and puts them in
**`D:/Claude/ww-ideas/titan-spear-sfx/`** (outside the repo):
- Name each file as in the "File" column, with the extension `.mp3` or `.wav` (for example `charge.mp3`).
- Make 2-3 takes per prompt and keep the best one under the plain name.

The build (chunk C2) runs `tools/sfx/titan_spear.py <folder>`, which converts each file with ffmpeg:
- Mono (Minecraft only attenuates mono sounds by distance), 44.1 kHz, OGG Vorbis `-q:a 4`.
- Leading silence over 20 ms is trimmed and the peak normalised to -1 dBFS.
- The loop file is not trimmed.
- Output goes to `resources/assets/wakingworld/sounds/item/titan_spear/<name>.ogg`.

Sound ids are `wakingworld:item.titan_spear.<id>`, registered in `WakingSounds`, with `sounds.json` entries and subtitles
`subtitles.wakingworld.item.titan_spear.<id>`. Category: `players`.

| Id | File | Length | When it plays | Volume | Pitch | ElevenLabs prompt (English) |
|---|---|---|---|---|---|---|
| `hit` | `hit1`, `hit2` (two variants) | 0.5 s | melee hit that lands | 0.9 | 0.9-1.1 random | "Heavy obsidian spear blade striking armor, sharp crystalline impact with a short dark violet shimmer tail, fantasy weapon hit, no voice" |
| `sweep` | `sweep` | 0.7 s | sweep attack | 0.8 | 0.95-1.05 | "Wide sweeping slash of a long spear blade through air, deep whoosh with a faint glassy ring, fantasy, no voice" |
| `charge` | `charge` | 1.0 s | start of the hold (use start) | 0.9 | 1.0 | "Dark void energy gathering into a crystal blade, rising low hum and crackle that swells over half a second then holds, sci-fi fantasy charge-up" |
| `ready` | `ready` | 0.5 s | full charge reached (tick 10) | 0.6 | 1.0 | "Single soft crystalline chime with a low sub pulse, weapon ready cue, dark and magical, very short" |
| `throw` | `throw` | 0.8 s | release | 1.0 | 0.95-1.05 | "Powerful spear throw, fast heavy whoosh launching away from the listener with a crack of void energy" |
| `flight` | `flight_loop` | 2.0 s, seamless loop | loops on the client while flying out and back | 0.7 | 0.9-1.2 with speed | "Seamless loop of a spinning spear cutting through air, rhythmic low whirring whoosh with a hollow dark resonance, constant, no start or end" |
| `impact` | `impact` | 0.8 s | the spear hits a block or entity | 1.0 | 0.9-1.1 | "Spear tip slamming into stone, deep thud with a crystal crack and a short reverse suck of air" |
| `rift_open` | `rift_open` | 1.2 s | the rift opens | 1.2 | 1.0 | "Space tearing open, a deep reverse whoosh into a dark void, ripping fabric of reality, ominous, cinematic" |
| `rift_hum` | `rift_hum` | 3.0 s | once at tick 6, covers the 2.5 s pull | 1.0 | 1.0 | "Swirling black hole vortex pulling inward, deep pulsing hum rising in pitch with wind being sucked in, tension building for three seconds" |
| `burst` | `burst` | 2.5 s | the burst (tick 50) | 2.0 (heard about 32 blocks away) | 0.95-1.05 | "Void energy implosion then explosive shockwave, deep bass boom with glassy shatter and a long dark reverb tail, epic fantasy" |
| `return` | `return` | 1.5 s | the return starts (at the rift) | 1.0 | 1.0 | "Spear whooshing back toward the listener on an arc, rising whoosh with a ghostly echo repeating behind it" |
| `catch` | `catch` | 1.0 s | caught by the owner (at the player) | 0.9 | 1.0 | "Heavy spear caught firmly in a gauntlet, solid metallic slap followed by a fading crystalline echo" |
| `claim` | `claim` | 5.0 s | the claim ceremony at delivery (at the winner, heard about 48 blocks) | 1.0 | 1.0 | "Ancient dark choir chord swelling with a deep gong and shimmering crystal bells, a legendary weapon is awarded, End dimension mood, no words" |

13 ids and 14 files. ElevenLabs settings:
- Duration as in the table.
- Prompt influence about 0.5.
- For `flight_loop`, use the loop option if the model offers it. If not, the orchestrator cuts a loop by hand with a 50 ms crossfade.

---

## 5. Chunks (build order)

Common rules for every chunk:
- Work on branch `titan-spear` only. Never push, publish or deploy, and never touch a Minecraft instance, server or world, or the owner's own
  repo.
- **No version bump during the build**: the rig needs exactly one `repo/wakingworld-*.jar`, and the build replaces the beta.9-named jar in
  place. The orchestrator bumps to 0.3.0-beta.10 at release.
- **The green chain** for every chunk (Git Bash, quoted paths):

  ```
  powershell -NoProfile -ExecutionPolicy Bypass -File "D:/Claude/ww-ideas/build-ww.ps1"
  powershell -NoProfile -ExecutionPolicy Bypass -File "D:/Claude/ww-ideas/test-ww.ps1"          # expect: TESTS PASSED: 2 of 2
  powershell -NoProfile -ExecutionPolicy Bypass -File "D:/Claude/ww-ideas/run-rigtest.ps1" -Name <probe> -TimeoutSec 540   # expect: RIGTEST PASS: <probe>
  ```

  Every probe from earlier chunks is re-run too: `titanspear` after C1, and both `titanspear` and `spearguard` after C2.
- **Probes** follow `tools/spawnshelter`:
  - Files: `tools/<name>/<Name>.java`, package `me.lovkar.ww<name>`, `@Mod("ww<name>")`.
  - `tools/<name>/res/META-INF/neoforge.mods.toml`, a required dependency on `wakingworld`, side SERVER.
  - Optionally `tools/<name>/rigconfig/wakingworld-server.toml`.
  - Output is `[<name>] CHECK ...: OK|FAIL` lines, then `RESULT <name>: PASS|FAIL`, then `halt(false)`.
  - The rig is a dedicated server, so a probe sees the **limited** scope. The unlimited path is tested through `SpearRules` in HeadlessCheck and
    through a direct `TitanSpears.award(..., limited = false)` call.
- **Client code** is checked by compilation only, because the rig never renders. Visual checks are the offline PNGs (3.2, 3.3) and the
  orchestrator's in-game list (section 6).

Budget: a Sonnet chunk is about 11 units and an Opus chunk about 32. 1 x 32 + 4 x 11 = **76 units**. That leaves room for one Opus fix
round (+32) and one Sonnet fix round (+11): **119 of 120**.

### C1. Record and award

```yaml
id: C1
title: Record and award (damage map, ledger, decision, delivery, config, commands)
builderModel: opus        # data formats and saves: an entity NBT map, a new SavedData, a networked data component with codecs, crash-safe once-only decision
rigor: high               # a wrong count can never be undone on a live server (2.8)
weight: heavy             # touches ColossusEntity's damage and death paths, plus 6 new classes and a probe
visible: false
dependsOn: []
```

- **Goal**: The Titan's death gives exactly the right player a numbered, engraved spear stack, at most `spearMaxCopies` on a limited server,
  with everything remembered across restarts. The item exists only as a plain registered item for now: the C1 skeleton is `TitanSpearItem
  extends Item` with properties, mark tooltip and nothing else.
- **Files**:
  - New `titanspear/SpearRules.java`: pure Java, no Minecraft or NeoForge types. It has `roman`, `limited`, `pick`, and the
    `Entry`/`Result`/`Reason` records.
  - New `titanspear/TitanSpearLedger.java` (SavedData) and `titanspear/SpearMark.java` (record, codec and stream codec).
  - New `titanspear/TitanSpears.java`: `decide`, `award`, delivery tick, login handler and chat.
  - New `titanspear/WakingComponents.java`: the DataComponents register, or a field in `WakingItems` if that is cleaner.
  - New `item/TitanSpearItem.java` (skeleton).
  - New `command/TitanSpearCommands.java`.
  - Edit `entity/ColossusEntity.java`:
    - the damage map in `hurtPart` and `actuallyHurt`;
    - `SpearDamage`/`SpearDecided` in `addAdditionalSaveData`/`readAdditionalSaveData`;
    - the `tickDeath` `t == 1` hook for the Titan.
  - Edit `item/WakingItems.java`: register `titan_spear` with `stacksTo(1).fireResistant().rarity(EPIC)`. It is not in the tab and not in
    `creativeTabs()`.
  - Edit `WakingConfig.java` (2.11), `WakingWorld.java` (register the component register, listeners and commands) and `en_us.json` (2.12
    chat keys, item name, tooltip keys).
  - Edit `tools/java/HeadlessCheck.java` (SpearRules section) and `tools/java/ConfigCheck.java` (2.11 asserts).
  - New probe `tools/titanspear/` (`TitanSpear.java`, `res/META-INF/neoforge.mods.toml`, `rigconfig/wakingworld-server.toml` with
    `[features] colossi = true, titan = true, cataclysms = false` and `[titan]` defaults).
- **Tests**:
  - HeadlessCheck covers `SpearRules`:
    - `roman(1..3999)` round-trips through a parser in the test, and `roman(4) == "IV"`.
    - `limited` follows the 2.7 table.
    - `pick` cases: top wins; tie goes to the earlier first hit; top already has one, so it passes to #2 when #2's share is >= 0.10, and is
      NOBODY when #2 has 0.05; pass-down off gives NOBODY; cap reached gives ALL_CLAIMED; unlimited gives top even when top has one; no
      damage gives NOBODY.
  - ConfigCheck asserts the 7 keys and their defaults.
  - The probe `titanspear`, on a dedicated rig, so the scope is limited:
    1. **Damage map.** Wake a Titan in the overworld with `Waker.wakeAt(level, from, Rites.palette("titan"), Rites.height("titan"), at)`, set
       `setWake(0)` if needed, and forceload its chunk. Hurt it with two FakePlayers through `hurtPart` on a core part and on an armour part:
       A deals more than B. Check the map: A > B > 0, and A's credit includes core damage when health did not move.
    2. **Save and reload.** Run the entity through `saveWithoutId`/`load` on a fresh entity. The map is equal.
    3. **Real death.** Set health to 1, hurt it with A, and let `tickDeath` run past `t == 1`. Check:
       - the ledger has copy 1, owner A, PENDING, `deliverAfter` = decision + 489;
       - `SpearDecided` is set;
       - forcing `t == 1` again (call the decision hook a second time) adds nothing.
    4. **Delivery.** Call the delivery for FakePlayer A after `deliverAfter`: A's inventory has one `titan_spear` with mark `n=1, cap=5`,
       owner A and a token equal to the ledger's. The copy is DELIVERED.
    5. **Pass-down and the cap.**
       - Five more decisions with `TitanSpears.award(level, map, limited=true)`:
         - top A, #2 C at 30 %, so it passes to C;
         - fresh players D, E and F as top;
         - then a sixth with fresh G, which is ALL_CLAIMED.
       - The count stays 5. Every number 1-5 is used once.
       - The `last` line is logged once, when copy 5 is claimed. Log every chat line sent as `[titanspear] CHAT <key>`, or capture it with a
         test seam.
    6. **Unlimited.** Two `award(..., limited=false)` calls for A give copies 6 and 7 with `limited=false` and `cap=0`. The limited count is
       still 5.
    7. **Restart safety.** Save the ledger (`DimensionDataStorage.save`), clear the cache by reading it again through a new
       `SavedData.Factory` load from the tag, and compare it field by field.
    8. **Commands.** Run `wakingworld titanspear count`, `list` and `reissue 3` through `server.getCommands().performPrefixedCommand(
       server.createCommandSourceStack(), ...)`. The count prints `5/5 limited`. After the reissue, copy 3's token changed and its old stack
       (kept from step 5) is reported hollow by `TitanSpears.isHollow(stack, server)`.
- **Done when**:
  - The green chain passes with `RIGTEST PASS: titanspear`.
  - HeadlessCheck prints the SpearRules cases.
  - No change to the Titan fight itself: same damage numbers, the same `attackers` credit loop and the same loot, checked by diff review.
- **Out of scope**: throwing, melee attributes, models, textures, sounds, ceremony particles (C2-C5). Damage by tamed pets is not credited to
  the owner, a known small gap, noted in a code comment.
- **verifySteps**:
  - `powershell -NoProfile -ExecutionPolicy Bypass -File "D:/Claude/ww-ideas/build-ww.ps1"`
  - `powershell -NoProfile -ExecutionPolicy Bypass -File "D:/Claude/ww-ideas/test-ww.ps1"` -> `TESTS PASSED: 2 of 2`
  - `powershell -NoProfile -ExecutionPolicy Bypass -File "D:/Claude/ww-ideas/run-rigtest.ps1" -Name titanspear -TimeoutSec 540` -> `RIGTEST PASS: titanspear`
  - `git -C "D:/Claude/ww-ideas/repo" diff 36c7ecd -- src/me/lovkar/wakingworld/entity/ColossusEntity.java`: the reviewer checks that only
    the damage map, NBT and death hook changed.

### C2. The spear in hand

```yaml
id: C2
title: The spear in hand (melee, reach, sweep, indestructible, hollow copies, sounds imported)
builderModel: sonnet
rigor: normal
weight: normal
visible: false
dependsOn: [C1]
```

- **Goal**: The item is a real weapon (2.2). Dropped copies cannot be destroyed (2.9). Duplicates are handled (2.10). The 14 sound files are
  in the jar and registered.
- **Files**:
  - Edit `item/TitanSpearItem.java`:
    - `attributes()`, `canPerformAction`, `getSweepHitBox`, `hurtEnemy`/`postHurtEnemy` sparks and sounds;
    - `canBeHurtBy`, `onEntityItemUpdate` (void return), `inventoryTick` (dedupe and last-seen, every 100 ticks, server only, limited
      scope only);
    - `getEnchantmentValue`, `isFoil` false (the glint is kept for real enchantments).
  - New `titanspear/SpearGuard.java`: the `EntityJoinLevelEvent` listener, as `DragonEggGuard` does.
  - New tags `resources/data/minecraft/tags/item/enchantable/{sharp_weapon,weapon,fire_aspect}.json`, with `"replace": false`. If the mod
    already has these files, add to them.
  - Edit `WakingSounds.java` (13 ids) and `sounds.json` (with `hit` listing `hit1` and `hit2`).
  - Edit `en_us.json` (13 subtitles).
  - New `tools/sfx/titan_spear.py`, the converter in section 4. It takes the source folder as its only argument and writes the OGGs.
  - The OGGs under `resources/assets/wakingworld/sounds/item/titan_spear/`.
  - New probe `tools/spearguard/`.
- **Tests**: the probe `spearguard`.
  1. **Attributes.** A FakePlayer holding a marked spear has `ENTITY_INTERACTION_RANGE` 4.5, attack damage 10 and attack speed 1.2
     (attribute values read after `getAttributes()` updates).
  2. **Sweep.** Three zombies stand 1, 3 and 4 blocks to the side of a target zombie; set `attackStrengthTicker` to full. After
     `player.attack(target)`: the target loses 10 and the side zombies within the hit box lose 6 each (with armour 0), within a 0.01 tolerance.
  3. **Indestructible.** Spawn spear item entities:
     - into lava;
     - onto a cactus;
     - next to primed TNT, then tick 100;
     - with age set to 5999, then tick 20;
     - in the End at y = 0 over the void, then tick 40.

     All exist afterwards. The void one is at or above an island's surface.
  4. **Dedupe.** An inventory with two identical marked stacks keeps one after 100 ticks, and a WARN line is logged.
  5. **Hollow.** An unmarked stack's use returns `fail` on the dedicated rig.
  6. **No sources.** The probe walks `server.getRecipeManager().getRecipes()`: none outputs `wakingworld:titan_spear`.
  7. **Sounds.** Each of the 13 sound ids is registered (`BuiltInRegistries.SOUND_EVENT.containsKey`).
- **Done when**:
  - The green chain passes with `RIGTEST PASS: spearguard` and `RIGTEST PASS: titanspear`.
  - `grep -rl "titan_spear" "D:/Claude/ww-ideas/repo/resources/data"` lists only tag and advancement files, never a recipe or loot table.
  - Each OGG is mono, which `ffprobe` shows.
- **Out of scope**: throwing (C3), model and textures (C4).
- **verifySteps**:
  - `python -I "D:/Claude/ww-ideas/repo/tools/sfx/titan_spear.py" "D:/Claude/ww-ideas/titan-spear-sfx"`
  - `for f in "D:/Claude/ww-ideas/repo/resources/assets/wakingworld/sounds/item/titan_spear/"*.ogg; do ffprobe -v error -select_streams a:0 -show_entries stream=channels,sample_rate -of csv=p=0 "$f"; done` -> every line `44100,1`
  - `grep -rl "titan_spear" "D:/Claude/ww-ideas/repo/resources/data"`
  - the green chain with `-Name spearguard`, then `-Name titanspear`

### C3. Throw, rift and return

```yaml
id: C3
title: Throw, rift and return (ThrownTitanSpear entity and its state machine)
builderModel: sonnet
rigor: high               # three states, save/load in each, fallbacks for a missing owner; each number in 2.3 is asserted by the probe
weight: heavy             # new entity type, damage type, the charge/release item path, server-side burst effects and the probe
visible: false
dependsOn: [C2]
```

- **Goal**: Everything in 2.3, server-side and measurable. Particles here are only the server-side burst (3.5). The client trail and swirl come
  in C4.
- **Files**:
  - New `entity/ThrownTitanSpear.java`. Extend `Projectile`, modelled on `ThrownMassEntity`. Synched data: `DATA_ITEM` (ItemStack),
    `DATA_STATE` (byte) and `DATA_RIFT_TICK` (int). It is `fireImmune()`.
  - Edit `WakingWorld.java`: `TITAN_SPEAR` entity type, `sized(0.5F, 0.5F).clientTrackingRange(8).updateInterval(1).fireImmune()`.
  - Edit `item/TitanSpearItem.java`: `use`, `getUseAnimation`, `getUseDuration`, `releaseUsing` and the cooldown.
  - New `resources/data/wakingworld/damage_type/void_rift.json`: `message_id` `wakingworld.void_rift`, `exhaustion` 0.1, `scaling`
    `when_caused_by_living_non_player`.
  - New lang `death.attack.wakingworld.void_rift` (`%1$s was torn apart by a void rift`) and `.player` (`%1$s was torn apart by %2$s's void
    rift`).
  - `client/WakingWorldClient.java`: a placeholder renderer (`NoopRenderer`) so the client never crashes before C4.
  - New probe `tools/spearthrow/`.
- **Tests**: the probe `spearthrow`, on flat stone in the overworld, with mobs set `setNoAi(true)` unless stated.
  1. **Throw.** A FakePlayer holds a marked spear and the probe calls `releaseUsing` with 20 ticks used. The stack left the inventory, an
     entity exists, its velocity is 2.5 +/- 0.05, and the item cooldown is 160 ticks.
  2. **Short hold.** A release at 9 ticks throws nothing.
  3. **Direct hit.** A zombie 10 blocks ahead loses 9 (armour 0). The rift opens at that point.
  4. **Pull.** Four zombies with AI off, 6 blocks from the centre on N, E, S and W. At rift tick 49 each is within 2.5 blocks of the centre. A
     villager and a wolf owned by the thrower, both at 4 blocks, did not move more than 0.3.
  5. **Burst.** At tick 50, a zombie at the centre loses 14 +/- 0.5 and one moved back to 4.5 blocks loses 7.7 +/- 0.5. The pulled zombies get
     horizontal velocity away from the centre. A colossus within 5 blocks loses health but is not moved.
  6. **Return.** The spear is back in the remembered slot within `4 + T + 2` ticks of the burst, where T comes from the formula, and there is
     exactly one spear in the world.
  7. **Owner gone.** The owner is removed (`discard`) during the rift. The spear drops as an item at the centre, protected and unlimited.
  8. **Save in each state.** `saveWithoutId` -> new entity `load` in FLYING, RIFT and RETURNING. State, stack mark and tick are equal.
  9. **Creative.** A creative-mode FakePlayer's throw also removes the stack: one spear total in the world.
  10. **Hollow.** A hollow stack is refused on the rig.
- **Done when**:
  - The green chain passes with `RIGTEST PASS: spearthrow`.
  - The earlier probes still pass.
  - Probe output prints the measured distances and damages, so the reviewer sees the numbers, not only OK.
- **Out of scope**: the renderer, client particles, flight loop sound and FOV (C4).
- **verifySteps**:
  - the green chain with `-Name spearthrow`, then `-Name spearguard` and `-Name titanspear`
  - `grep -n "void_rift" "D:/Claude/ww-ideas/repo/resources/assets/wakingworld/lang/en_us.json"`

### C4. The look

```yaml
id: C4
title: The look (textures, model, renderer, animations, client particles, flight loop sound)
builderModel: sonnet
rigor: normal
weight: heavy             # two new tools (texture script, model previewer), three model files, renderer, client extensions and particles
visible: true
dependsOn: [C3]
```

- **Goal**: Sections 3.1 to 3.5, except the claim ceremony, plus the looping flight sound. It must not look cheap or AI-made: hand-listed
  pixels, a limited palette, and a hand-built cuboid model checked on rendered PNGs.
- **Files**:
  - New `tools/textures/titan_spear.py` and `tools/model_preview.py`.
  - The textures under `textures/item/`.
  - `models/item/titan_spear.json` (separate transforms), `titan_spear_3d.json` and `titan_spear_gui.json`.
  - New `client/ThrownTitanSpearRenderer.java` (registered in `WakingWorldClient.registerRenderers`, replacing the placeholder).
  - New `client/TitanSpearClient.java`: client extensions (the hand transform), FOV event, idle, charge and trail particles, rift swirl, and
    the flight loop `AbstractTickableSoundInstance` that follows the entity, stops when it is removed, and sets pitch `0.9 + 0.3 * min(1,
    speed/2.5)`.
  - Edit `ClientHooks` and its `NONE`: a `spearFlight(Entity)` hook, so the server-side jar stays free of client classes.
  - Edit `entity/ThrownTitanSpear.java`: client-side calls through `WakingWorld.hooks` and the burst entity event -> `shakeAt`.
- **Tests**:
  - The texture script asserts (3.2): palette at most 12 colours, alpha 0/255, outline, exactly 2 tear pixels.
  - `model_preview.py` asserts (3.3) and writes `tools/out/titan_spear_model.png`.
  - The C4 reviewer opens `tools/out/titan_spear_sheet.png` and `tools/out/titan_spear_model.png` and writes a short verdict: the silhouette
    reads as a spear at 1x GUI size, the blade differs from the shaft at a glance, and there are no flat single-colour faces.
  - Compilation of all client classes is checked by `build-ww.ps1`.
  - The server probes still pass, which proves no client class leaked into server paths: a dedicated server would crash on load.
- **Done when**:
  - Both Python tools exit 0 and the PNGs exist.
  - The green chain passes with all three probes.
  - The reviewer's PNG verdict is in the review.
- **Out of scope**: in-game tuning of the display transforms (orchestrator, section 6), and the claim ceremony (C5).
- **verifySteps**:
  - `python -I "D:/Claude/ww-ideas/repo/tools/textures/titan_spear.py"`
  - `python -I "D:/Claude/ww-ideas/repo/tools/model_preview.py" "D:/Claude/ww-ideas/repo/resources/assets/wakingworld/models/item/titan_spear_3d.json" "D:/Claude/ww-ideas/repo/tools/out/titan_spear_model.png"`
  - `python -I -c "import json,sys; [json.load(open(p,encoding='utf-8')) for p in sys.argv[1:]]" "D:/Claude/ww-ideas/repo/resources/assets/wakingworld/models/item/titan_spear.json" "D:/Claude/ww-ideas/repo/resources/assets/wakingworld/models/item/titan_spear_3d.json" "D:/Claude/ww-ideas/repo/resources/assets/wakingworld/models/item/titan_spear_gui.json" "D:/Claude/ww-ideas/repo/resources/assets/wakingworld/sounds.json"`
  - the green chain with `-Name spearthrow`, `-Name spearguard` and `-Name titanspear`

### C5. Ceremony, words and docs

```yaml
id: C5
title: Ceremony, words and docs (claim ceremony, advancement, lang pass, CHANGELOG, README)
builderModel: sonnet
rigor: normal
weight: light             # small server-side effect plus text and one data file; no new mechanics
visible: true
dependsOn: [C4]
```

- **Goal**: The award feels like an event (3.5 ceremony, `claim` sound), the chat lines read well, and the docs are ready for 0.3.0-beta.10.
- **Files**:
  - Edit `titanspear/TitanSpears.java`: the ceremony at delivery.
  - New advancement `resources/data/wakingworld/advancement/titan_spear.json`:
    - parent `wakingworld:titan`;
    - trigger `minecraft:inventory_changed` with items `wakingworld:titan_spear`;
    - frame `challenge`, `announce_to_chat` false (the claim line already announces it);
    - title "One of Five", description "Win the Titan's Void Spear."
  - Edit `en_us.json`: a final pass over every key of this feature, in the mod's voice, short and plain.
  - CHANGELOG: a new `## [Unreleased]` entry above beta.9 with Added / Changed. Its last paragraph is "Checked headless (`tools/titanspear`,
    `tools/spearguard`, `tools/spearthrow`) ..." with the measured numbers from the probe logs.
  - README: the config table rows for the 7 keys and one paragraph on the spear.
- **Tests**:
  - `titanspear` is extended: after the delivery in step 4, the probe sees the `claim` sound sent. Use a test seam counter in
    `TitanSpears`, for example `static int ceremonies`, incremented when the ceremony starts.
  - JSON validity of the advancement.
  - HeadlessCheck or ConfigCheck is not touched unless needed.
- **Done when**: the green chain passes with all three probes, the CHANGELOG entry exists and the lang file has no unused or missing key for
  this feature. The reviewer checks this with a grep of every `chat.wakingworld.titan_spear.` and `item.wakingworld.titan_spear` key used in
  `src` against `en_us.json`.
- **Out of scope**: the version bump and the jar rename (orchestrator, at release).
- **verifySteps**:
  - `python -I -c "import json; json.load(open('D:/Claude/ww-ideas/repo/resources/data/wakingworld/advancement/titan_spear.json',encoding='utf-8'))"`
  - `grep -rhoE "(chat|item|subtitles)\.wakingworld\.(titan_spear|item\.titan_spear)[a-z_.]*" "D:/Claude/ww-ideas/repo/src" | sort -u`, with each key found in `en_us.json`
  - the green chain with `-Name titanspear`, `-Name spearguard` and `-Name spearthrow`

| Chunk | Title | Builder | Weight | Units |
|---|---|---|---|---|
| C1 | Record and award | opus | heavy | 32 |
| C2 | The spear in hand | sonnet | normal | 11 |
| C3 | Throw, rift and return | sonnet (rigor high) | heavy | 11 |
| C4 | The look | sonnet | heavy | 11 |
| C5 | Ceremony, words and docs | sonnet | light | 11 |
| | **Total** | | | **76** (119 with one Opus and one Sonnet fix round) |

---

## 6. In-game checklist (orchestrator only, after the build)

This needs a game client and a test world named "... TEST". It never uses the owner's real worlds or the live server.

1. **Singleplayer TEST world, creative.**
   - Run `/give @s wakingworld:titan_spear`. An unmarked stack in unlimited scope must work fully.
   - Check the GUI icon in the hotbar and the inventory: it reads as a spear at 1x, and the separate GUI sprite is used.
   - Check the first-person hold: the blade is in the upper middle of the screen, nothing clips the camera, and the left hand is mirrored.
   - Check the third-person hold with F5: the blade points up and forward and the shaft is in the fist.
   - Check it dropped on the ground and in an item frame.
2. **Melee, in survival.**
   - Hit zombies from 4.5 blocks: it reaches.
   - Full-charge hit into a group: the sweep, the violet sparks, the `hit`/`sweep` sounds.
3. **Throw.**
   - Hold right-click: the arm rises, the item pulls back, the FOV tightens, and the `charge` then `ready` sounds play.
   - Release: the roll spin in flight, the ink and violet trail, the `flight_loop` pitch.
   - Hit a mob group: `rift_open`, the swirl with 3 arms pulling inward, `rift_hum`, then the burst with rings, flash and shake and the
     `burst` sound.
   - The spear hovers point-down, tumbles home on an arc with the `return` echo, and the `catch` plays.
   - Check the cooldown overlay (8 s).
   - Throw into the void in the End: it must come back or drop on the nearest island.
4. **Indestructible**: throw a copy into lava and onto cactus, and blow it up with TNT.
5. **Award flow, singleplayer.**
   - Run `/wakingworld summon titan` (check the suggestions for the exact variant and height arguments) and kill it.
   - About 24 s after death: the ceremony column, the `claim` sound, the `claimed_free` chat line, and the copy in the inventory with
     `Copy I` and the engraving.
   - A second kill gives `Copy II`.
6. **Dedicated server**: the rig, with a client joining it, or a separate test server, never the owner's live server.
   - With `[titan] spearMaxCopies = 2` in that test world's `serverconfig`, kill the Titan three times with two accounts.
   - Check: copies I/2 and II/2, the `last` line, then the `all_claimed` line.
   - Run `/wakingworld titanspear list` and `count`.
   - Check that a `/give` stack is hollow and refuses to throw.
7. **Sound mix**: the burst must not drown the Titan victory music. If it does, lower the `sounds.json` volume to 1.5.

Release notes line (CHANGELOG `## [0.3.0-beta.10]`, Added):

> **The Titan's Void Spear.** The player who did the most damage to the Titan now wins a void-blade spear. It reaches further than a sword and
> sweeps groups with violet sparks. Hold and release to throw it: where it lands, a void rift pulls monsters in for two and a half seconds and
> bursts, then the spear flies back on an arc. At most 5 exist on a dedicated server (`[titan] spearMaxCopies`). Each copy is numbered and
> engraved with its winner's name, one per player, and it cannot burn, despawn or wear out. In singleplayer every Titan win gives one.

---

## 7. Owner questions (feel choices only; the build uses the defaults)

1. **The name.** Default: **Titan's Void Spear**. Other ideas he can pick from: "Riftspear", "Titan's Rift", "Spear of the Hollow Star". Only
   `en_us.json` changes.
2. **The colours.** Default: **a black obsidian blade with Titan-violet `#B266FF` veins and one cyan glint at the tip**, matching the Heart
   of the End. The other option is pure violet with no cyan. Only the texture script's palette changes.
