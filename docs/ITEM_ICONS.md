# Item icons

This describes the icon path used by the item screens in `:app`. It was checked against the source in this repository. `app/src/main/assets/items.db` was not modified.

## 1. Where the original icons come from

Original item icons are Android vector drawables. The database does not store the image. It stores an integer, `Items.itemIcon`, and the UI maps that integer to a drawable resource.

The database file is `app/src/main/assets/items.db`. `DefaultAppContainer` opens it with `Room.databaseBuilder(...).createFromAsset("items.db")`. `AppDatabase.MIGRATION_1_2` creates `Items` with `itemIcon INTEGER NOT NULL`. The Room field is `Items.itemIcon` in `app/src/main/java/com/github/nacabaro/vbhelper/domain/items/Items.kt`. The query model is `ItemDtos.ItemsWithQuantities.itemIcon`.

`itemIcon` is the effect code used by `ItemsScreenControllerImpl.applyItem`. It is not a `R.drawable` id.

## 2. Physical location

Directory: `app/src/main/res/drawable/`

Files used as the main item picture:

| `itemIcon` | Effect name in `ItemsScreenControllerImpl.ItemTypes` | Drawable |
|---|---|---|
| 1 | `PPTraining` | `baseline_agility_24.xml` |
| 2 | `HPTraining` | `baseline_shield_24.xml` |
| 3 | `APTraining` | `baseline_attack_24.xml` |
| 4 | `BPTraining` | `baseline_trophy_24.xml` |
| 5 | `AllTraining` | `baseline_arrow_up_24.xml` |
| 6 | `EvoTimer` | `baseline_timer_24.xml` |
| 7 | `LimitTimer` | `baseline_rank_24.xml` |
| 8 | `Vitals` | `baseline_vitals_24.xml` |
| any other integer | none | `baseline_question_mark_24.xml` |

Codes 9 through 16 are the special-mission effect ids (`Step8k` through `Win4`). `getIconResource` has no branch for them, so those items use `baseline_question_mark_24.xml`.

A second drawable is drawn on top of the main icon. It comes from `Items.itemLength`, not from `itemIcon`. `getLengthResource` in the same file maps lengths such as 15, 30, 60, 300, 600, 1000, 2500, 5000, and 9999, and the matching negative values, to files in the same directory (`baseline_15_min_timer.xml`, `baseline_single_arrow_up.xml`, `baseline_health_24.xml`, and the other names in that `when`). Unmapped lengths use `baseline_question_mark_24.xml`.

No PNG, WebP, or JPEG files are present under `app/src/main/res`. Launcher images under `mipmap` are not used by the item screens.

## 3. Format and names

The item pictures are vector XML (`<vector>`), 24dp by 24dp. Names start with `baseline_` and describe the symbol (`baseline_attack_24.xml`, `baseline_60_min_timer.xml`). There is no item sprite sheet and no bitmap asset directory for items.

## 4. What they are not

They are not drawable ids stored in the database, not blobs in `items.db`, and not frames from a sprite sheet. Card and Digimon sprites are a separate system (`Sprite` rows and `BitmapData.getBitmap()`). That system is not used for item icons.

## 5. How an identifier becomes an image

1. Room reads `Items.itemIcon` into `ItemDtos.ItemsWithQuantities.itemIcon`.
2. `getIconResource(index: Int)` in `app/src/main/java/com/github/nacabaro/vbhelper/screens/itemsScreen/ItemIcons.kt` returns an `R.drawable` id.
3. The screen loads it with `painterResource`.

`getLengthResource(index: Int)` does the same for the duration or amount badge.

The home screens (`UnifiedHomeScreen.getItemTypeName`, and the same `when` in `BEBEmHomeScreen` and `BEDiMHomeScreen`) use effect ids 1–5 as text labels for an active training effect. They do not draw the item icon.

## 6. Classes that display icons

| Class | Role |
|---|---|
| `getIconResource` | Maps `itemIcon` to a drawable id. |
| `getLengthResource` | Maps `itemLength` to the badge drawable id. |
| `ItemElement` | Inventory and shop cell. Draws both icons. |
| `ItemDialog` | Item detail dialog. Draws both icons. |
| `ObtainedItemDialog` | Reward dialog. Draws both icons. |

`ItemsScreen` only switches between `MyItems` and `ItemsStore`. Those screens pass the item into `ItemElement` and `ItemDialog`.

## 7. How to add a graphic for a custom item

Add a vector or other drawable under `app/src/main/res/drawable/`. Point the custom item's composable at that resource. For EVO, replace the body of `EvoTextIcon` in `ItemIcons.kt`. Do not write the new item into `items.db`, and do not reuse effect codes 1–16 for the picture lookup, because those codes also select the item's behavior in `applyItem`.

To change the picture of an existing catalog item, change the branch in `getIconResource` for that item's existing `itemIcon` integer. That does not require a new database column. Replacing the XML file at the current drawable path also changes the picture without a database edit.

## 8. Custom icons without changing `items.db`

Yes. EVO is defined in `CustomItemCatalog` and is not a row in `Items`. Its id is `-1` and its `itemIcon` sentinel is `Int.MIN_VALUE`. `ItemElement` and `ItemDialog` check `CustomItemCatalog.isEvolution` before calling `getIconResource`, so the sentinel is never used as an effect code. `MyItems` adds this object in front of the owned database rows. The shop list is still `ItemDao.getAllItems()` and does not include EVO.

## 9. Limits

- `getIconResource` only has distinct pictures for effect codes 1–8. Codes 9–16 share the question-mark drawable.
- The badge and the main picture are independent. A new main picture does not change the badge.
- `painterResource` expects a drawable resource. The original screens have no loader for a file path, a sprite sheet, or a database blob.
- EVO's current mark is text, not a drawable. See below.

## Temporary EVO icon

`EvoTextIcon` draws the letters `EVO` with `MaterialTheme.typography.titleMedium`. `ItemElement` and `ItemDialog` call it instead of `painterResource` when the item id is `CustomItemCatalog.EVO_ID`. The length badge is omitted for that item. This is a placeholder. A later graphic replaces `EvoTextIcon` only; the catalog id and the editor flow can stay as they are.
