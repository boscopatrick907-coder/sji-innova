# Desktop application shell (Charles)

The shell is the Cella main window, its navigation, and the local start-up
(data folder, development shop ID, database). Code: `cm.sji.innova.desktop.shell`.

## Data folder

| System | Default folder |
|---|---|
| Windows | `%APPDATA%\Cella` (for example `C:\Users\you\AppData\Roaming\Cella`) |
| Other | `~/.cella` |

Files inside: `cella.db` (SQLite database), `shop-id.txt` (the development shop ID),
`logs/cella-0.log` (error log, see below) and, only while a sale or a cancellation is being sent,
`pending-checkout.txt` or `pending-cancellation.properties` (see [the sales screen](SALES_SCREEN.md)).

**Override (for tests and developers)**, in this order of priority:

1. `--data-dir PATH` on the command line
2. environment variable `CELLA_DATA_DIR`
3. the default folder above

Example: `java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --data-dir C:\temp\cella-test --lang fr`

## Development shop identity

`shop-id.txt` holds one UUID. It is created at the first launch and reused at every
launch. It is a **temporary development identity**, not a login and not a shop
registration. A damaged file stops start-up with a clear error and is never replaced.
If `cella.db` exists but `shop-id.txt` is missing, start-up also stops with an error and
no new ID is created, because a new ID would hide the shop's existing products. To recover,
put the old `shop-id.txt` back in the data folder and click **Retry**.

## Development device identity

`device-id.txt`, next to `shop-id.txt`, holds one UUID for this computer's copy of Cella
(one per data folder). Stock movements and sales record it, so each operation can be traced
to the computer that made it. It is **not** the shop ID and **not** a user login.

- **Creation:** made at the first launch, then reused at every launch.
- **Upgrade:** a data folder made before device IDs existed simply gets a new
  `device-id.txt`. Products, stock and sales belong to the shop, not to the device, so
  the shop ID and all data stay the same.
- **Damaged file:** start-up stops with a clear error and the file is left untouched.
  To recover, fix the UUID in the file, or move the file away: Cella then creates a new
  device ID at the next start. Sales already saved keep the device ID they were made with.

## Services for the screens (`AppContext`)

`AppContextLoader` opens **one** `SqliteDatabase` and builds every service on it, so a sale
and the stock it removes are always saved together.

| Accessor | What it is |
|---|---|
| `location()` | the data folder (`LocalAppData`) |
| `shopId()` | development shop UUID (`shop-id.txt`) |
| `deviceId()` | development device UUID (`device-id.txt`) |
| `products()` | `ProductService` (catalog) |
| `stock()` | `StockService` (receipts, adjustments, levels, history) |
| `sales()` | `SaleService` (cash sales, sale queries) |

The shell builds the Stock and Sales panels from the context. They read the database in a
`SwingWorker`, never on the Swing event thread. The Sales panel also needs the product families
and the pending sale file, so `SalesSlot` builds it.

```java
new StockPanel(context.stock(), context.products(), context.shopId(), context.deviceId(), messages.bundle())
SalesSlot.create(context, messages)
```

The navigation shows Overview, Products, Stock, Ventes (Sales) and Settings (Paramètres). Products
is selected first. An entry is added only when its panel exists. Stock and Settings are built the
first time they are opened. Settings is `SettingsPanel(context.location(), context, messages)` and
reads the last backup and any scheduled restore each time it is opened (`settingsReady()` for tests;
see `SETTINGS.md`). Under the navigation, the backup reminder (`BackupReminder`, OFF-03c4b) shows
from start-up when no backup was made in the last 7 days; it opens Settings (`reminderReady()` for
tests). Screen tests that only need a fake `ProductService` build
their context with the test helper `TestAppContexts.withProducts(location, products)`.

## Start-up behaviour

1. The window opens on a loading page.
2. In a background thread (not the Swing event thread): create the folder, read or create
   the shop ID and the device ID, run `SqliteDatabase.initialize()`, then build
   `ProductService`, `StockService` and `SaleService` on that one database.
3. Success: main page (navigation on the left, Products on the right).
4. Failure: error page with the data folder, the message, **Retry** and **Exit**.
   Nothing is deleted or replaced.

Normal launch never adds demo products. `--smoke-test` runs the same start-up on a
throw-away temporary folder. `--product-demo PATH` is unchanged.

## Error log

Start-up failures are logged with `java.util.logging` (no `printStackTrace`). Normal launch
writes them to the console and to `logs/cella-0.log` in the data folder (3 rotating files of
1 MB). A user who opened Cella with a double-click has no console, so ask for this file when
they report "Cella could not start". If the log file cannot be opened, Cella logs to the
console only and keeps running. `--smoke-test` and the unit tests write no log file in the
real data folder.

## Language

`--lang fr|en` or `CELLA_LANG`. Default: English (`StartupOptions.DEFAULT_LOCALE`).
Texts come from Pascal's bundle `cm.sji.innova.desktop.i18n.messages`. Until a key exists
there, `FallbackMessages` (English) is used, so the window never shows a missing key.

**Keys the shell uses (Pascal: please add them to `messages_en` and `messages_fr`):**
`app.title`, `shell.nav.accessibleName`, `shell.nav.products`, `shell.nav.stock`,
`shell.nav.sales`, `shell.nav.home`, `shell.nav.settings`, `shell.loading`,
`shell.error.title`, `shell.error.dataFolder` (`{0}` = folder), `shell.error.retry`,
`shell.error.exit`, `shell.devShop` (`{0}` = shop ID).
The Products panel uses the product/action/unit keys in the shared message bundles.

## Products slot (for Willy)

`ProductsSlot.create(AppContext, Messages)` now returns the real
`ProductPanel(context.products(), context.shopId(), messages.bundle())`.
Normal launch displays the product form and saved-products list using the stable
shop context. No demo data is inserted. Saving uses the existing product service.

The panel exposes initialLoadCompletion(), and the shell exposes productsReady().
Obtain these stages on the EDT and await them off the EDT when checking startup.
The headless smoke test waits for the first product query to finish before
removing its disposable database; load failure fails the check.

A headless integration test fills the form through the shell, saves full product
details to temporary SQLite, reopens the same context, and verifies the same
product ID/details and displayed list. Actual OS-window usability still needs
human checking; a rendered preview is not a Windows GUI test.

## Limitations

- No shop registration, no live language switching. Sign-in is described in [SIGN_IN.md](SIGN_IN.md).
- Five navigation entries: Overview, Products, Stock, Ventes (Sales) and Settings. Customers come later.
- The loading, error and main pages were checked as images without a screen; the real
  window, keyboard navigation and restart behaviour still need a manual check on Windows.