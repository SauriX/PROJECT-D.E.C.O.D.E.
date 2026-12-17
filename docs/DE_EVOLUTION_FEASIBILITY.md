# De-evolution feasibility

Research only. No character row, card row, evolution requirement, or NFC payload was changed. Nothing was written to a bracelet.

Recommendation: **partially viable**.

DigimonLink can point an owned Digimon at an earlier species that the imported card already records, and the existing NFC converters will serialize that new species. Changing `UserCharacter.charId` by itself does not produce a coherent reverted Digimon. The write is unsupported when the imported card has no incoming evolution, and it is ambiguous when more than one imported parent exists. Whether a physical VB or BE keeps that species, rejects the payload, or evolves straight back is not decided by this code.

## 1. Technical feasibility

**Partially viable. Confirmed by source code for the local model and the converter. Requires physical device verification for the bracelet.**

A de-evolution is representable in this app only as: choose one `CardCharacter` that the imported `PossibleTransformations` rows already use as the source of an evolution into the current species, on the same card, then store that row's id in `UserCharacter.charId`. `ToNfcConverter.characterToNfc` will then emit that row's card number, character index, stage, and attribute.

That is not enough. Transformation history, phase counters, trophies or training PP, the countdown, and the VB or BE sidecar are stored separately and are not updated when `charId` changes. Home also hides the active Digimon when transformation history is empty (`HomeScreen`). A payload that still lists a later species in its history, or that still meets the requirements of the evolution just left, can be serialized and still be a bad revert.

No incoming evolution in the imported rows means there is no previous stage to select. The app must not invent one from `stage - 1`.

## 2. Relevant models and classes

| Piece | Role |
|---|---|
| `UserCharacter` | One owned Digimon. `charId` is a foreign key to `CardCharacter.id`, not the watch's character index. It has no stage, attribute, sprite, or card number of its own. |
| `CardCharacter` | One species on one imported card: `cardId`, `charaIndex`, `stage`, `attribute`, stats, sprites. |
| `Card` | `cardId` is the DIM/BEM number written as `dimId`. `isBEm` records whether the import was a BEM card. `id` is the local row. |
| `PossibleTransformations` | Directed edge `charaId` → `toCharaId`, plus the imported requirements. `toCharaId` may be null. |
| `TransformationHistory` | Rows of `monId` (the owned Digimon) and `stageId` (a `CardCharacter`). This is the evolution log, not the current species. |
| `VBCharacterData` | VB sidecar, same id as `UserCharacter`: `generation`, `totalTrophies`. |
| `BECharacterData` | BE sidecar: training stats, item-effect timers, ability fields, rank, versions. OTP is stored as empty strings. |
| `CardProgress` | Shared adventure stage for the whole card. `ToNfcConverter` sends it as `nextAdventureMissionStage`. |
| `FromNfcConverter.insertCharacter` | Resolves `nfcCharacter.charIndex` through `CharacterDao.getCharacterByMonIndex` on the matched card, then saves that `CardCharacter.id` as `UserCharacter.charId`. |
| `ToNfcConverter.characterToNfc` | Reloads `CardCharacter` from `userCharacter.charId` and copies `dimId`, `charIndex`, `stage`, and `attribute` from that row. |
| `CharacterDao.getOutgoingEvolutions` | Forward edges only: `pt.charaId = current species`, same card, `toCharaId` not null. There is no incoming query. |
| `CardImportController.importEvoData` | Inserts one `PossibleTransformations` row per imported transformation entry. Both endpoints are looked up on the same `cardId`. |
| `ScanScreenControllerImpl` | `characterToNfc` builds the payload. `prepareDIMForCharacter(dimId)` and `sendCharacter` write it. VitalWear uses `VitalWearCharacterExporter` instead. |

**Confirmed by source code.**

`UserCharacter.characterType` chooses the writer: `BEDevice` uses `BENfcCharacter`; every other stored type uses `VBNfcCharacter`. VitalWear imports force `DeviceType.BEDevice` even for a DIM card (`VitalWearCharacterImporter`), so those rows take the BE writer.

## 3. How a previous stage is identified

Current species is `UserCharacter.charId`. Display queries and both NFC writers join `CardCharacter` on that id, so the stage, attribute, index, and sprites shown in the app are the joined card row. **Confirmed by source code.**

Previous stages are the imported edges whose destination is that same `CardCharacter.id`:

`PossibleTransformations.toCharaId = current charId`, with the source row on the same `Card.cardId`.

That query does not exist yet. The table can answer it: `toCharaId` is indexed and references `CardCharacter`. **Confirmed by source code** that the relationship is stored. **Inferred from implementation** that a same-card filter matching `getOutgoingEvolutions` is the safe lookup. Cross-card parents are not created by `importEvoData`, because both indexes are resolved with the same `cardId`.

A previous stage is unambiguous only when that lookup returns one row. **Confirmed by source code** that nothing in the schema makes the parent unique. Several characters on one card can evolve into the same destination. Zero rows means the imported data does not establish a parent. That includes the first stage on the card. Do not substitute `stage - 1`: `CardCharacter.stage` is not unique, and several species share a stage.

`CardFusions` is a different table. It is not an evolution parent.

Transformation history can sometimes name the real predecessor, because each row stores the character index evolved *into*, and the current species is stored separately. **Inferred from implementation**, not checked by the app: the last history entry is often the current species, and the entry before it is the previous one. That inference fails when dates tie. VitalWear import writes every history row with the same timestamp. The query `ToNfcConverter` uses to send history (`UserCharacterDao.getTransformationHistory`) has no `ORDER BY`. The export query does order by date, then id. History is a hint, not an authority, and it must still match an imported edge.

## 4. Whether changing species is sufficient

**No. Confirmed by source code.**

Setting `charId` to another existing `CardCharacter.id` is a legal foreign-key update. After that, `ToNfcConverter` and `VitalWearCharacterExporter` read the new index and stage. The app UI follows the same join. The foreign key does **not** force the new row to be on the same card. A cross-card id would change `dimId` while the history indexes still belong to the old card.

Fields that do not move with `charId`:

- Age, mood, vitals, injury, activity, heart rate.
- Phase and total battle counters.
- `trophies` (VB phase trophies, or BE training PP).
- `transformationCountdown`.
- Every `TransformationHistory` row.
- `VBCharacterData.generation` and `totalTrophies`.
- The whole `BECharacterData` row, including ability branch, type, rarity, rank, and training stats.
- `CardProgress` for the card.
- Special missions, vitals history, and any adventure row, which point at `UserCharacter.id`.

So the converters will advertise a new species while the rest of the payload still describes the later one. **Confirmed by source code.**

`CharacterDao.getCharacterInfo` joins every `UserCharacter` with that `CardCharacter` id and has no `LIMIT`. Two owned copies of the same species can make that query return more than one row. **Confirmed by source code.** That is a pre-existing serialization hazard, and a revert to a species the user already owns can hit it.

## 5. VB / DIM compatibility

**Representable in the VB payload when `characterType` is `VBDevice`. Requires physical device verification before calling it a successful revert.**

`nfcToVBNfc` writes:

- `dimId` from `Card.cardId`
- `charIndex` from `CardCharacter.charaIndex`
- `stage` from `CardCharacter.stage` (`toByte()`)
- `attribute` from `CardCharacter.attribute`
- progress fields from `UserCharacter` unchanged
- `generation` and `totalTrophies` from `VBCharacterData`
- `nextAdventureMissionStage` from the shared `CardProgress`
- 9 transformation slots, padded with index 255 when the log is shorter, and left too long when it is already longer than 9

The VB sidecar must already exist. `getVbData(characterId).first()` has no empty fallback. **Confirmed by source code.**

A DIM card imported through VitalWear is stored as `BEDevice` and does not take this writer. **Confirmed by source code.**

The VB converter does not check that `charIndex` is the last history entry, that the stage decreased, or that phase trophies still make sense for the new stage. **Confirmed by source code.**

## 6. BE / BEM compatibility

**Representable in the BE payload, with more untouched fields than VB. Requires physical device verification. Do not treat it as the same operation as VB/DIM.**

`nfcToBENfc` uses the same card lookup for `dimId`, `charIndex`, `stage`, and `attribute`. The branch is `characterType == BEDevice`, not `Card.isBEm`. A BEM card and a DIM card owned as `BEDevice` share this function. **Confirmed by source code.**

Extra BE state copied as-is from `BECharacterData`:

- training HP, AP, BP, and remaining training time
- mental, activity, and vital item-effect values and their timers
- `abilityRarity`, `abilityType`, `abilityBranch`, `abilityReset`
- `rank` (on import this is filled from `abilityReset`, not from a separate rank field)
- item type, multiplier, and remaining time
- firmware major and minor version

History is padded to 8 slots, not 9. Training PP is `UserCharacter.trophies`. **Confirmed by source code.**

`abilityBranch` is not derived from `CardCharacter`. The code never updates it when the species would change. Whether the BE firmware treats that branch as part of the species is **not in this repository** and **requires physical device verification**.

OTP is not a de-evolution bug, but it is part of every BE write: import stores `otp0` and `otp1` as `""`, and `nfcToBENfc` sends `byteArrayOf(8)` for both. **Confirmed by source code.** A reverted BE character would go out with that same placeholder.

BEM and DIM evolution graphs share `PossibleTransformations`. The import differs only in the requirement values it stores (`minutesUntilTransformation / 60` and adventure level on BEM; `hoursUntilEvolution` and the locked-character adventure value on DIM). Those values are not consulted by the NFC writer. **Confirmed by source code.**

## 7. NFC serialization implications

**The existing pipeline accepts a modified species id without a protocol change. Confirmed by source code. Device acceptance is not.**

`ScanScreen` calls `characterToNfc(characterId)`, which reads the database. It does not take a species override. Any revert has to be saved in `UserCharacter.charId` before that call, or the writer must be given a different input. Today only the saved row counts. **Confirmed by source code.**

`prepareDIMForCharacter` uses the payload's `dimId`. Keeping the parent on the same card keeps that id stable. **Confirmed by source code.**

`sendCharacter` forwards the built `VBNfcCharacter` or `BENfcCharacter`. This app does not inspect `charIndex` again before the library sends it. A throw from the library or the tag becomes the generic scan error. **Confirmed by source code.**

VitalWear does not use `ToNfcConverter`. `VitalWearCharacterExporter` sets `slotId` from `UserCharacterDao.getCharacterInfo(userCharacterId).charaIndex` and appends every history row, ordered by date. A `charId` change changes the slot and leaves the history list intact. **Confirmed by source code.**

No code path writes a character to a bracelet as part of this research.

What the watch might do with a consistent or inconsistent payload is **requires physical device verification**:

- reject the character or the card
- keep the new index
- overwrite it from history
- evolve again because phase stats and the countdown already satisfy the forward requirements

The third and fourth outcomes are the practical risk. They are not implemented or prevented here.

## 8. Data integrity risks

| Data | If only `charId` changes | Safer policy if this is implemented later |
|---|---|---|
| Identity (`charIndex`, stage, attribute, sprites) | Follows the new card row. | Allowed only for a same-card imported parent. |
| `dimId` / card compatibility | Unchanged when the parent is on the same card. Wrong if the parent is not. | Reject other cards. |
| Evolution history | Still contains the later species. Home requires a non-empty list. | Keep the prefix that ends at the new species. Do not delete the last remaining row. Do not delete dex rows. |
| Phase battle counters | Stay at the later stage's values. | Resetting them is the coherent choice. The converter will send either policy. |
| Total battles | Stay. | Preserve. They are not phase-scoped. |
| Trophies / training PP | Stay. VB also has accumulated `totalTrophies` on the sidecar. | Preserve accumulated VB trophies and generation. Phase trophies and BE PP need an explicit rule; the code does not have one. |
| Countdown | Stays, and is the timer toward the next form. | Leaving a short timer on a character that already meets the forward requirements may evolve it again on the watch. |
| VB sidecar | Unchanged, and required for the VB writer. | Preserve. Do not create or delete it as part of a species change. |
| BE sidecar | Unchanged, including ability branch and training stats. | Preserve firmware version. Ability and training fields need a device-backed rule before they are cleared. |
| `CardProgress` | Unchanged, and shared by every Digimon from that card. | Do not write it. |
| Original requirements and card rows | Untouched by a `charId` update. | Leave `PossibleTransformations` and `CardCharacter` unchanged. |
| Age, mood, vitals, injury | Structurally valid on the new species. | No code ties them to stage. Whether the watch clamps age is unverified. |
| Adventure and special missions | Still attached to the same `UserCharacter.id`. | Out of scope for a species edit; they will be sent as they are. |

**Confirmed by source code** for where each value lives and that a `charId` update does not touch the others. **Inferred from implementation** for which of those values belong to the current stage rather than to the Digimon's whole life. **Requires physical device verification** for what the bracelet does with the combination.

`saveEditedProgress` cannot perform this change. It writes progress numbers only and reloads the existing `charId`. **Confirmed by source code.**

## 9. Required implementation changes

Not done in this task. A later implementation would need all of the following before a write could be called safe inside the app. Device proof would still be separate.

1. A read-only incoming query: same card, `toCharaId` = current `CardCharacter.id`, source row required. Return nothing when the import has no parent. Never synthesize a parent from stage number.
2. If the query returns several parents, the user has to choose one. History may highlight a candidate. It must not add a parent the card does not list.
3. One transaction that updates `UserCharacter.charId` to that parent and rewrites history so the log no longer names a later species, while leaving at least one history row. Do not modify `CardCharacter`, `PossibleTransformations`, `CardProgress`, or dex rows.
4. An explicit rule for phase wins, phase losses, phase trophies or PP, and the countdown. Preserve total battles, VB generation, and VB accumulated trophies.
5. Leave BE ability and training fields unchanged until a device test says otherwise.
6. Call the existing `characterToNfc` / VitalWear export only after that transaction commits. Do not add a second NFC format.
7. Refuse the operation when the incoming list is empty, when the VB or BE sidecar the writer needs is missing, or when `getCharacterInfo` would match more than one owned Digimon of the destination species.
8. Keep the current EVO item on forward preparation. It raises stats toward the next form; it is the wrong tool for a revert.

## 10. Known uncertainties

- Whether VB or BE rejects a `charIndex` that is earlier than the last history entry. **Requires physical device verification.**
- Whether the watch, after accepting the write, evolves again because the stored requirements are already met. **Requires physical device verification.**
- Whether BE `abilityBranch`, rank, or training stats are validated against the character slot. **Requires physical device verification.**
- Whether the last stored history entry is always the current species on a real bracelet. The app never checks. **Inferred from implementation.**
- Which phase values a previous stage should show. The schema allows the old numbers. The game rules are not encoded as a reset. **Inferred from implementation.**
- Order of history slots on the wire when timestamps are equal, because the VB/BE send query is unordered. **Confirmed by source code** that the query has no order. The effect on a watch is unverified.
- DIM characters stored as `BEDevice` by VitalWear. They serialize through the BE object even when `Card.isBEm` is false. **Confirmed by source code.** How a physical Vital Bracelet treats that payload is unverified.

## Recommendation

Implementing a local "prepare de-evolution" is viable only as a restricted edit: one imported same-card parent, `charId` updated to that parent, history trimmed to match, and stage-scoped counters given an explicit policy. It is unsupported when the card data has no incoming edge. It is not viable to ship as a completed de-evolution on either VB/DIM or BE/BEM until a write is read back from a physical device and the species stays on the chosen earlier form.
