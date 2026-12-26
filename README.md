# Cella (SJI Innova)

Offline-first inventory and sales software for Cameroonian shops. The desktop
currently supports owner and cashier sign-in, the family catalog, product entry, stock receipts
and movement history, and offline cash checkout. See [sign-in](docs/desktop/SIGN_IN.md) and
[who does what now](docs/team/README.md). Voids have a backend service; their cashier
screen remains to be integrated.
See [the project master file](SJI_INNOVA_PROJECT.md) for current decisions
and [the detailed v0.3 plan](SJI_INNOVA_PROJECT_v03.md) for the revised scope
and event-sync design. The master file confirms the Cella name and Spring Boot;
the versioned plans retain earlier undecided entries.

## Requirements

Install a **JDK 21** (not only a JRE), and make `java` and `javac` available.
Set `JAVA_HOME` to its installation directory if needed. A global Maven install
is unnecessary: the committed wrapper downloads Maven **3.9.9** and verifies its
SHA-256. First builds require HTTPS access to `repo.maven.apache.org` for Maven
and dependencies. The build rejects Java versions outside 21.

In the prepared Codex cloud environment, activate the installed JDK per shell:

```sh
export JAVA_HOME=/workspace/.setup/jdk/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
export MAVEN_USER_HOME=/workspace/.cache/maven
export MAVEN_OPTS=-Dmaven.repo.local=/workspace/.cache/maven/repository
export XDG_CACHE_HOME=/workspace/.cache
```

## Build and test

Run from the repository root on Linux/macOS:

```sh
./mvnw --batch-mode --no-transfer-progress clean verify
```

On Windows PowerShell:

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress clean verify
```

This builds both modules and runs SQLite integration and desktop tests. Storage
tests use temporary databases. Product, stock, cash-sale and cash-void backends
are implemented; synchronization is not. The Products form is connected to the
main window, alongside Stock receipts/history and the Ventes cash checkout. Void
screens are not yet connected.

The prepared cloud environment also supplies proxy settings outside the checkout.
Use this build command there:

```sh
./mvnw -s /workspace/.setup/maven/settings.xml --batch-mode --no-transfer-progress clean verify
```

## Run

After building, on a machine with a graphical desktop:

```sh
java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar
```

For a cloud machine without a display, validate the same startup path and FlatLaf
initialization without opening a window:

```sh
java "-Djava.awt.headless=true" -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --smoke-test
```

To use a separate local test shop, run from the same project directory each time:

```sh
java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --data-dir ./data/my-test-shop
```

The Products page now supports entering and listing products. Save a product,
close the app, and reopen with the same data directory to see it again. A
persisted development shop ID is used until real login/shop registration exists.
Do not delete its shop-id.txt; see [startup/recovery notes](docs/desktop/APP_SHELL.md).

## Structure and next work

- `core`: product validation, creation and shop-scoped listing; SQLite JDBC persistence.
- `desktop`: Swing + FlatLaf entry point; depends on `core`.
- `.github/workflows/build.yml`: Linux and Windows builds and packaged startup checks.

Local stock receipts, adjustments, history and low-stock thresholds are implemented.
Next: durable stock retry recovery, corrections/threshold controls and saved
sales history, then the remaining offline workflows
before cloud sync. Spring Boot is the selected cloud framework; its module will be added later. SQLite is embedded; no separate database installation, credentials, or external
services are needed. Windows CI is configured; a real Windows GUI/installer test
remains a separate quality gate.

## Try the product-storage command-line demo

After building, run from the repository root:

```sh
java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --product-demo data/demo.db
```

Run the same command again. The first run creates a sample product costing
500 FCFA; the second loads that same product with the same UUID, demonstrating
persistence across separate application runs. This is an explicit demo with a
fixed demo shop ID, not production shop registration. Use a disposable demo file.
The new sample also includes a buying price of 300 FCFA, model Classic V2,
category Clothing, unit piece, color blue and size M. Existing demo products are
preserved rather than filled with invented details.
The demo prints `Loaded existing products; no sample added` on later runs.

SQLite JDBC is included in the packaged JAR, including native libraries for the
supported platforms. No separate SQLite program is required. The file's parent
directories are created automatically. Each connection is closed after use.
Schema version 2 adds product details and a specifications table; schema version 3
adds stock movements, current stock and low-stock thresholds. Version 1
databases upgrade automatically inside a transaction: existing IDs, names,
selling prices, timestamps and catalog versions are preserved. Unknown buying
prices remain NULL, specifications start empty, and the default unit is piece.
Repeated initialization preserves data, and newer schemas are rejected. WAL mode supports
local recovery; it does not replace backups. Do not copy a live `.db` file alone
for backup: SQLite may also have active `-wal` and `-shm` files.

Products store UUID, shop UUID, name, selling price (`unit_price`), optional buying
price (`cost_price`), optional model/reference and category, unit (`piece`, `kg`,
`litre`), timestamps and catalog version. Prices are whole FCFA; unknown buying
price differs from zero. Buying price may exceed selling price (e.g. clearance).
Specifications are flexible name/value pairs, such as color=blue and size=M,
stored in `product_specifications`. Each sellable variant is a separate product
ID; grouping variants under a shared parent is not implemented. Product and
specification inserts succeed or roll back together.

The demo is a local developer tool and prints buying prices. Those prices must
not be included in future customer-facing API/WhatsApp responses.
A saved product can be corrected from its page in Products, except for its unit,
and archived when its stock is zero.
Shop registration, tax fields, remaining UI forms
and cloud sync are future work. Cash sales and full cash-sale voids exist in core.
Shop-scoped queries are data filtering, not an authorization system. The service
validates input and the JDBC repository uses parameterized SQL for values.
Database files are ignored by Git; never commit a shop's live data.

## Desktop team handoff

Charles, Willy and Pascal: start with [the team guide](docs/team/README.md).
It contains AI prompts, local setup instructions, shared boundaries and individual
assignments for Claude Code or Antigravity. The shell and Products screen are
connected. Patrick owns Products design; [Willy builds Stock](docs/team/WILLY.md) and
[Charles builds Sales and shared wiring](docs/team/CHARLES.md). Mockup references
remain in `docs/design/`.

## Visual roadmap

See the [delivery roadmap](docs/roadmap/ROADMAP.md) for objectives, suggested
owners, dependencies and acceptance checks. For the interactive offline version,
download/open `docs/roadmap/index.html` in a browser; filter by owner or status
and print/save all stages as PDF. Status is a manual snapshot, not live tracking.

## Stock management

See [the stock service guide](docs/backend/STOCK.md) for the Java interface,
quantity rules, retry handling, database upgrade and desktop integration notes.
Use Stock in the sidebar for receipts and history. To try a receipt from the
command line instead, build and
run twice against a disposable database:

```sh
java -cp desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar cm.sji.innova.core.demo.StockDemo data/stock-demo.db
```

Both runs show 10 pieces and one movement: the same delivery is not counted twice.

## UML and database diagrams

See the [diagram collection](docs/diagrams/README.md): UML use cases, domain and
service classes, stock/cash-sale sequences, and separate current/target database
ER diagrams. Markdown renders on GitHub; SVG images are supplied for sharing.

## Cash-sale retries and rounding

Identical retries keep the original sale and stock unchanged; changed checkout
details are rejected. New fractional cash-sale lines round to nearest whole FCFA
with halves up, then sum the rounded lines. Existing sales are not recalculated.
See [the sales contract](docs/backend/SALES.md) before wiring checkout screens.

## Product families and variants

The backend and desktop support families such as Riz, independently stocked
variants, automatic shop references, catalog search and whole-bag units. See the
[family integration guide](docs/backend/PRODUCT_FAMILIES.md). Existing products
remain accessible as ungrouped items. CSV review/import and product photos are
connected through the catalog controls described below.

## Family catalog desktop

The desktop Products screen now browses families, variants and product details.
Search by name, internal reference, model or characteristics; existing standalone
products remain under “Ungrouped products”. Open a row with Enter or the Open
button. The add form supports a new/existing optional family, bags, free categories
and custom information. Buying price is collapsed for discretion, not protected
by authentication. Details read real stock and movement history off the UI thread.
Stock errors show “Unavailable”, not zero. Refresh reloads the catalog/stock.

The sidebar uses the chosen green gradient and simple line icon. French and
English bundles cover the catalog. Start with `--lang fr` for French. Product details now support managed photos, and CSV import has a review screen.
The Stock receipt and Ventes checkout screens are connected.
Normal startup does not seed data.


## Stock screen

After this PR, choose Stock in the sidebar to view quantities, record a positive
receipt and browse signed movement history. Select the exact variant/reference,
enter quantity and a delivery reason, then save. The panel uses existing services
and refreshes the catalog stock when returning to Products. Bags/pieces are whole;
kg/litres may have three decimal places. A failed uncertain receipt retains its
original details for retry within the same session. Durable restart recovery,
manual corrections and editable thresholds are Willy's next milestones; do not
assume those controls are implemented. See docs/team/WILLY.md.


## Import products and attach photos

In Products, choose **Import CSV** to export a template, preview a UTF-8 CSV and
confirm selected valid rows. Duplicate candidates require explicit consent.
Pending imports resume safely from their original reviewed request after restart;
no import runs automatically. See [the desktop workflow guide](docs/desktop/CATALOG.md).

Open a saved product to choose, replace or remove a JPEG/PNG photo. Images are
copied into the shop data folder. Keep the complete folder in backups. CSV input
creates standalone products; family mapping, .xlsx and family photos remain future
work. These features use the existing backend and do not seed demo data.

## Sales screen

Choose Ventes (Sales) in the sidebar to sell for cash offline. Search for the exact
variant/reference, add it, change the quantity, then confirm the cash. SaleService
saves the sale and removes the stock together, and the screen shows the saved
receipt reference and total. If the result is uncertain or Cella closes during a
sale, the same sale can be retried without creating a second one, even after a
restart; nothing is ever sent by itself. Saved sales history is the next delivery.
See docs/desktop/SALES_SCREEN.md.
