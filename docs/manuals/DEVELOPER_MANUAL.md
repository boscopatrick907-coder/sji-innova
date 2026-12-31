# Cella developer manual

This guide explains how Cella is built, and how to change it without breaking it. It is written for a person who is
starting with Java. Every difficult word is explained, and every step says what you must see.

**Responsible: TAKOU DEFOHANG Charles Roger.** To learn how to use Cella in a shop, read the
[user manual](MANUEL_UTILISATEUR.md) (in French).

| You want to… | Go to |
| --- | --- |
| Understand the idea of the project | [1. Cella in one minute](#1-cella-in-one-minute) |
| Install the project on your computer | [3. Set up your computer](#3-set-up-your-computer) |
| Change something for the first time | [4. Your first changes](#4-your-first-changes) |
| Find the right file | [5. How the code is organised](#5-how-the-code-is-organised) |
| Understand what happens when we sell | [6. Follow one sale](#6-follow-one-sale) |
| Add a page | [12. Add a page](#12-add-a-page) |
| Send your work to the team | [14. Work as a team with Git](#14-work-as-a-team-with-git) |
| Solve a problem | [17. Troubleshooting](#17-troubleshooting) |

If you have one hour, read parts 1 to 7 and do the exercises. That is enough to start.

---

## 1. Cella in one minute

Cella is a program for a small shop. It keeps the products, the stock, the sales, the debts of the customers and the
purchases. It works **without internet**, and it does not lose sales when the power goes out.

| | |
| --- | --- |
| Language | Java 21 |
| Windows and buttons | Swing, with the FlatLaf style |
| Data | SQLite: one single file, `cella.db`, for the whole shop |
| Build tool | Maven, with the `mvnw` script that comes with the project |
| Tests | JUnit 5, about 650 tests |
| Checks | GitHub runs the tests on Windows and on Linux each time we send code |

**Why a program on the computer, and not a website?** A website stops when the network is down. A shop must continue to
sell.

**Why SQLite?** There is nothing to install and nothing to watch. The whole shop is in one file. A sale is saved
completely, or not at all.

## 2. Words to know

Read this table once. Come back to it when you meet a word you don't know.

| Word | What it means |
| --- | --- |
| **Module** | A big part of the project, with its own folder |
| **Class** | A model that describes an object: what it knows and what it can do |
| **Record** | A small class whose values never change after it is created |
| **Interface** (in Java) | A list of promises. It says what you can ask, not how it is done |
| **Service** | The class that applies the rules of the shop |
| **Repository** | The class that reads and writes the database |
| **Transaction** | Several changes that all succeed together, or are all cancelled |
| **Trigger** | A rule inside the database that works by itself |
| **ID** (UUID) | A long number that belongs to one thing only, for example one sale |
| **Migration** | A step that updates the database of an old shop |
| **Swing thread** | The worker that draws the window. If it waits, the window freezes |
| **Automatic test** | A small program that checks that the code does what we want |
| **Branch** | Your own working copy in Git. You can try things there without disturbing the others |
| **Pull request** | The question: "Here is my work. Can you check it and add it?" |

## 3. Set up your computer

You need two tools: **Git** and a **JDK 21**. VS Code is a good editor for the code. You don't need to install Maven: the
`mvnw` script downloads it. So the first build needs internet.

**Step 1. Check your tools.** The first two lines must show **21**.

```powershell
java -version
javac -version
git --version
```

**Step 2. Copy the project.**

```powershell
git clone https://github.com/boscopatrick907-coder/sji-innova.git
cd sji-innova
```

Type all the commands of this guide **in this folder**, `sji-innova`.

**Step 3. Build Cella.**

```powershell
.\mvnw.cmd -q -DskipTests package
```

This is the quick build, without the tests. It takes about 1 minute 30 on my computer. If nothing is written at the end,
it worked.

**Step 4. Open a test shop.**

```powershell
java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --data-dir ../CellaTest --lang en
```

You must see the page that creates the owner account. `--data-dir` chooses the folder of the shop. `--lang` chooses the
language (`en` or `fr`).

> **Be careful.** Never test on a real shop. Keep your test shop **outside** the project too, as here with `../CellaTest`.
> If it is inside, its files can go to GitHub by mistake.

**Step 5. Run all the tests**, at least once.

```powershell
.\mvnw.cmd clean verify
```

The end must show `BUILD SUCCESS`. It is long: 26 minutes on my computer, which has a slow disk. You will see error
messages during the tests. That is normal: some tests cause a failure on purpose.

On Linux or macOS, write `./mvnw` instead of `.\mvnw.cmd`.

**Problems I had, and their solution**

| What I saw | Why | What to do |
| --- | --- | --- |
| My computer only had JDK 23 | The project needs JDK 21 | Install Temurin JDK 21, set `JAVA_HOME` to its folder, then open a new terminal |
| `Unable to access jarfile` | The terminal was in the wrong folder | `cd sji-innova`, then try again |
| PowerShell cuts the option `-Dtest=…` | It does not read it as one word | Put quotes around it: `"-Dtest=BasketTest"` |

## 4. Your first changes

Here are three small exercises. They are safe, and you can undo them at the end.

### Exercise 1. Change a text

1. Open `desktop/src/main/resources/cm/sji/innova/desktop/i18n/messages_en.properties`.
2. Search for `sales.pageSubtitle`. This line holds the small text at the top of the *Sales* page.
3. Add a word after the `=` sign, for example `Hello!`, and save the file.
4. Build and open Cella, as in steps 3 and 4 above.
5. Open *Sales*: your word is there.

**What you learned:** the texts are not in the Java code. They are in one file for each language.

### Exercise 2. Break a test on purpose

1. Open `desktop/src/main/java/cm/sji/innova/desktop/sales/BasketLine.java`.
2. In the method `total()`, replace `HALF_UP` with `DOWN`.
3. Run only the test of the basket. It takes less than a minute:

```powershell
.\mvnw.cmd -pl "core,desktop" -am test "-Dtest=BasketTest" "-Dsurefire.failIfNoSpecifiedTests=false"
```

You must see `BUILD FAILURE`, with this line: `expected: <500> but was: <499>`.

**What you learned:** the test found the mistake before the shopkeeper. That is why we write tests.

### Exercise 3. Write your first test

Create the file `core/src/test/java/cm/sji/innova/core/persistence/MyFirstTest.java` and copy this code:

```java
package cm.sji.innova.core.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductService;
import cm.sji.innova.core.sale.Sale;
import cm.sji.innova.core.sale.SaleItemRequest;
import cm.sji.innova.core.sale.SaleService;
import cm.sji.innova.core.stock.StockService;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MyFirstTest {
    @TempDir Path folder;       // an empty folder, deleted after the test

    @Test
    void sellingTwoLeavesEight() throws Exception {
        // 1. Prepare: a new shop, one product, 10 in stock
        SqliteDatabase database = new SqliteDatabase(folder.resolve("cella.db"));
        database.initialize();
        UUID shop = UUID.randomUUID();
        UUID computer = UUID.randomUUID();
        ProductService products = new ProductService(new SqliteProductRepository(database));
        StockService stock = new StockService(new SqliteStockRepository(database));
        SaleService sales = new SaleService(new SqliteSaleRepository(database),
                new SqliteProductRepository(database));
        Product soap = products.create(shop, "Soap", 500);
        stock.receive(UUID.randomUUID(), shop, soap.id(), computer, 10_000, "First delivery");

        // 2. Do one thing: sell 2
        Sale sale = sales.makeCashSale(UUID.randomUUID(), shop, computer, "REC-1",
                List.of(new SaleItemRequest(soap.id(), 2_000))).sale();

        // 3. Check: 1,000 FCFA, and 8 left
        assertEquals(1_000, sale.totalAmount());
        assertEquals(8_000, stock.current(shop, soap.id()).quantityMilli());
    }
}
```

Run it:

```powershell
.\mvnw.cmd -pl core test "-Dtest=MyFirstTest"
```

You must see `BUILD SUCCESS`. Now change `8_000` to `9_000` and run it again: it must fail.

**What you learned:** a good test prepares, does **one** thing, then checks. The numbers end with three zeros because we
count in thousandths (see [rule 1](#rule-1-never-use-double-for-money-or-quantities)).

### Put everything back

```powershell
git restore desktop/src/main
git clean -f core/src/test/java/cm/sji/innova/core/persistence/MyFirstTest.java
```

The first command removes your changes in the files of the project. The second one deletes your test file. Use them only
for an exercise.

## 5. How the code is organised

Think of a restaurant. The customer never goes into the storeroom.

![The path of a request, compared with a restaurant](images/dev-path.png)

| In a restaurant | In Cella | Its work |
| --- | --- | --- |
| The waiter | The **screen**, in `desktop` | It shows, listens, and passes the request on |
| The chef | The **service**, in `core` | It applies the rules |
| The guard | `StaffPermissions`, in `core` | It checks who is asking |
| The storekeeper | The **repository**, in `core` | It is the only one who touches the shelves |
| The storeroom | `cella.db` | It keeps the data |

The project has three modules:

| Module | What it contains |
| --- | --- |
| `core` | The rules and the database. It knows nothing about windows and buttons |
| `desktop` | The screens. It uses `core` |
| `mysql` | A small separate program that copies a shop to MySQL. Cella does not need it |

**Why do we separate `core` and `desktop`?** We can test a rule without opening a window, and change a screen without
touching the rules. Example: "you cannot sell more than the stock" is checked in `core`. If a screen forgets to check it,
the sale is still refused.

**Where do I look?**

| I am looking for… | Folder |
| --- | --- |
| A rule about sales, stock or customers | `core/…/sale`, `stock`, `customer`, `product`, `supplier` |
| What the cashier and the owner may do | `core/…/staff` |
| The SQL of the rules | `core/…/persistence` |
| A page | `desktop/…/sales`, `stock`, `catalog` (the products), `customers`, `suppliers`, `dashboard` (the overview) |
| The menu and the start of the program | `desktop/…/shell` |
| Backup and restore | `desktop/…/backup` |
| The texts in French and English | `desktop/src/main/resources/…/i18n` |
| The Windows installer | `release` |

**The names help you.** `…Panel` is a page. `…Service` applies rules. `…Repository` is the interface, and `Sqlite…Repository`
is the class with the SQL. `…Migration` updates an old database. `…Test` is a test.

## 6. Follow one sale

This is the best way to understand Cella.

![The Sales page](images/dev-sales.png)

A cashier sells two bags of rice. Open these files in this order:

1. **`Basket`** keeps the chosen products. Its list is private: other classes must use its methods, such as `add`.
2. **`SalesPanel`** is the *Sales* page. When the cashier confirms, the sale receives its ID.
3. **`Checkout`** writes the sale in a small file, `pending-checkout.txt`. This file is a safety note.
4. **`SaleService`** calculates each line and the total.
5. **`StaffPermissions`** checks that the person belongs to this shop.
6. **`SqliteSaleRepository`** checks the stock, then saves the sale and the new stock together.
7. **`Checkout`** deletes the small file, because the answer is certain. The page shows the receipt number.

**And if the power goes out?** Look at where the cut happens:

![What Cella does if the power goes out during a sale](images/dev-power.png)

| When the power goes out | What is left on the disk | What Cella does next time |
| --- | --- | --- |
| Before step 3 | Nothing | Nothing. The cashier makes the sale again |
| Between 3 and 6 | The small file | The sale is not in the database: Cella offers to try again or to cancel |
| Between 6 and 7 | The small file and the sale | Cella says that the sale is already saved, then deletes the file |

So a sale is never lost in silence, and never counted twice.

## 7. The six rules

These rules protect the shop. If you remember only one part of this guide, remember this one.

### Rule 1. Never use `double` for money or quantities

Money is a whole number of FCFA. A quantity is in **thousandths**: `1500` means 1.5 kg.

*Why?* A `double` is not exact, and small errors add up. This code comes from `SaleService`. It calculates a line exactly:

```java
long subtotal = BigDecimal.valueOf(quantityMilli, 3)     // 1500 becomes 1.500
        .multiply(BigDecimal.valueOf(unitPrice))
        .setScale(0, RoundingMode.HALF_UP)               // rounds to a whole franc
        .longValueExact();
```

### Rule 2. We add, we never change the past

A sale, a purchase or a stock movement is never edited and never deleted. Triggers in the database refuse it.

*Why?* The owner must always see what really happened. To correct a mistake, we add a new record.

### Rule 3. One complete action is one transaction

```java
statement.execute("BEGIN IMMEDIATE");     // start: nobody else can write now
// save the sale, its lines and the new stock
statement.execute("COMMIT");              // everything is good: keep it all
```

If something fails, the code runs `ROLLBACK`, and nothing is kept.

*Why?* Without it, a power cut could save the sale but not the new stock.

### Rule 4. Every action has an ID

*Why?* If we try again with the same ID, the database recognises the action and does not save it twice.

### Rule 5. The database never works on the Swing thread

```java
new SwingWorker<Outcome, Void>() {
    @Override protected Outcome doInBackground() {       // the slow work, away from the window
        return step.apply(sending);
    }
    @Override protected void done() {                    // back in the window: show the answer
        handleOutcome(sending, resultOf(this));
    }
}.execute();
```

*Why?* If the window waits for the disk, it freezes, and the user thinks that Cella is broken.

### Rule 6. Check a right in `StaffPermissions`

```java
ownerOnly(member, "edit products");       // a cashier is refused here
```

*Why?* Hiding a button is not enough. Another screen could forget to hide it.

## 8. Example: cancel a sale

This example shows rules 2, 3 and 4 together. We don't delete the sale. We add an event, "cancelled", with the person and
the reason.

**In the database.** The method `voidSale` of `SqliteSaleRepository` opens a transaction, then:

1. it looks for this cancellation. If it is already saved, it returns the saved result and stops;
2. it adds the event "cancelled";
3. it puts each product back in stock;
4. it writes a line in the journal `audit_log`;
5. it keeps everything with `COMMIT`. If one step fails, `ROLLBACK` removes everything.

**On the screen.** The class `SaleCancellation` follows the same idea as `Checkout`. It first writes the request in a small
file, then sends it. After a power cut, Cella finds the request, but it **never sends it alone**: the owner decides. The
request keeps the same ID, so the stock does not come back twice.

## 9. Example: back up and restore

A power cut is not the only danger. A disk can break, and a computer can be stolen. So the owner saves the shop on a USB
key.

**A backup** (`BackupService`)

1. Cella pauses the other work, and stops if a sale is not finished.
2. It makes a clean copy of the database and checks it.
3. It adds the photos and the ID of the shop.
4. It writes a list with the size and the **fingerprint** of each file. A fingerprint is a short code that changes if the
   file changes.
5. It writes everything in a ZIP file with a temporary name, and reads it again to check it.
6. Only then, the file receives its real name: `cella-backup-….zip`.

So a file with this name is always complete.

**A restore** (`RestorePreparation`, then `RestoreInstaller`)

1. Cella copies the backup into a separate folder and checks each fingerprint. The shop has not changed yet.
2. It shows what the backup contains, and the owner confirms.
3. At the next start, it first makes a safety backup of the current shop.
4. It puts the old files aside and the new files in place. It writes each step in a journal, `RestoreJournal`.
5. If the power goes out, the journal says where it stopped. Cella finishes the work, or puts the old shop back.

The details are in [BACKUP.md](../desktop/BACKUP.md), [RESTORE.md](../desktop/RESTORE.md) and
[RESTORE_RUN.md](../desktop/RESTORE_RUN.md).

## 10. The database

A shop has 20 tables:

| Subject | Tables |
| --- | --- |
| Products | `products`, `product_families`, `product_specifications`, `product_photos`, `product_reference_sequences` |
| Import of a CSV list | `product_import_operations`, `product_import_rows` |
| Stock | `stock_movements` |
| Sales | `sales`, `sale_items`, `sale_payments`, `sale_events`, `sale_void_items`, `audit_log` |
| Customers | `customers`, `debt_payments` |
| Suppliers | `suppliers`, `purchases`, `purchase_items` |
| Staff | `staff` |

A debt is not in a table. Cella calculates it: the sales on credit, minus the repayments.

### Old shops and new versions

The database also has a **version number**, in `SqliteDatabase.SCHEMA_VERSION`. Today it is 13. When Cella opens an old
shop, it updates it, one version after the other. If one step fails, the old shop stays as it was. If the shop is newer
than the program, Cella refuses to open it.

| Version | What was added |
| --- | --- |
| 1 to 3 | The products, the stock and its movements |
| 4 and 5 | The sales, then the cancellations |
| 6 to 9 | The families, the photos, the CSV import, the reference on each sold line |
| 10 | Archiving a product |
| 11 | The staff and the PIN codes |
| 12 | The customers, credit and Mobile Money |
| 13 | The suppliers and the purchases |

### An example: my migration 9

It adds the reference of the product, for example `P-0001`, on each sold line. SQLite does not let us add a required
column without a default value. So `SaleLineReferenceMigration` makes the table again, as if you copied a notebook:

1. note the indexes and the triggers of the old table;
2. create a new table, with the extra column;
3. copy each line in the same order, with the reference of its product;
4. delete the old table, and give its name to the new one;
5. put the indexes and the triggers back.

### Add your own migration

1. Tell the team: two people must not take the same number.
2. Create a class `…Migration` in `persistence`, with a method `apply`.
3. Call it at the end of the list in `SqliteDatabase.initialize()`, and add 1 to `SCHEMA_VERSION`.
4. Write a test that starts from an old shop with data, and check that nothing is lost.

**Never change an old migration.** Some shops have already used it, and they will not run it again.

## 11. Who may do what

| Action | Owner | Cashier |
| --- | --- | --- |
| Sell, on credit too, and record a repayment | Yes | Yes |
| See the products, the stock and the history of sales | Yes | Yes |
| Receive a delivery | Yes | Yes |
| See the buying prices | Yes | No |
| Add or change a product, correct the stock | Yes | No |
| Cancel a sale | Yes | No |
| Suppliers and purchases | Yes | No |
| Staff, settings and backups | Yes | No |

**The PIN is never written in the database.** `SecretHash` changes it into a slow fingerprint. To check a PIN, Cella
calculates the fingerprint again and compares. After 5 wrong tries, the person must wait. The full rules are in
[SIGN_IN.md](../desktop/SIGN_IN.md).

## 12. Add a page

The *Suppliers* page is a good model, because it is recent and complete. Follow the same order:

| Step | What to do | The model to read |
| --- | --- | --- |
| 1. The tables | Create the tables with a migration | `SupplierMigration` |
| 2. The rules | Describe the objects and refuse bad values | `PurchaseLine` refuses a quantity of zero or a negative price |
| 3. The interface | Write the list of what the screen can ask | `SupplierRepository`, `SupplierService` |
| 4. The SQL | Read and write, in a transaction | `SqliteSupplierRepository` |
| 5. The rights | Say who may do it | `StaffPermissions.suppliers`: only the owner, because we see the buying prices |
| 6. The link | Connect the service, the rights and the repository | `AppContext.suppliers()` |
| 7. The screen | Draw the page with the common style | `SuppliersPanel`, `PurchaseForm` and the [style guide](../desktop/STYLE_GUIDE.md) |
| 8. The menu | Add the entry | `ShellPanel` |
| 9. The texts | Write each text in French **and** in English | `messages_fr.properties`, `messages_en.properties` |
| 10. The tests | Check the database, then the page | `SupplierPurchaseTest`, `SuppliersPanelTest` |

Do one step at a time, and run the tests after each step.

## 13. The tests

| To… | The command |
| --- | --- |
| Check everything before you send | `.\mvnw.cmd clean verify` |
| Run one test of `core` | `.\mvnw.cmd -pl core test "-Dtest=SupplierPurchaseTest"` |
| Run one test of `desktop` | The command of [exercise 2](#exercise-2-break-a-test-on-purpose) |
| Check that Cella starts | `java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --smoke-test` |

The last command works in a temporary folder. It must show `Desktop startup smoke check passed`.

**An example I wrote.** `BasketTest` checks the rounding: 1.5 kg at 333 FCFA makes 499.5, so 500 FCFA. The price shown at
the till must be the same as the price that `SaleService` saves.

**How do I know that my test is good?** Break the code on purpose. If the test does not become red, it protects nothing.

## 14. Work as a team with Git

One task, one branch, one pull request. Nobody writes directly on `main`.

**1. Start from the newest version, on your own branch.**

```powershell
git switch main
git pull
git switch -c docs/my-work
```

**2. Make your change and run the tests. Then look at what you are going to send.**

```powershell
git status
git add path/of/the/file
git commit -m "Say in one sentence what changes"
git push -u origin docs/my-work
```

**3. Create the pull request.** GitHub shows a link after the push. Wait for the two green ticks, Windows and Linux, then
ask a member of the team to read your work.

**Before you ask, check this list:**

- [ ] The tests pass, and I wrote a test for my change.
- [ ] I opened Cella and tried it.
- [ ] Every new text is in French and in English.
- [ ] I sent only my files, and never a file of a shop.
- [ ] I can explain each line that I changed.

**Two things we never do:** rewrite the history, because the work of each person must stay visible, and merge with a red
cross.

The tasks of each person are in [the team plan](../team/README.md).

## 15. Release a new version

1. On GitHub, open *Actions → Windows installer → Run workflow*.
2. Wait for the green tick, open this line, and download **Cella-Windows** at the bottom of the page.
3. The folder contains the installer and a portable version, to keep on a USB key.

**Which version is installed?** Cella does not show it on the screen. This command gives it:

```powershell
Select-String 'app-version' "$env:LOCALAPPDATA\Cella\app\Cella.cfg"
```

The last number is the number of the line on GitHub, unless somebody chose another version. For example, line **#6** gave
version **0.9.6**.

**Before an update:** make a backup and close Cella. The data is not in the same folder as the program, so it stays. See
[the installer](../desktop/INSTALLER.md).

## 16. Copy a shop to MySQL

Cella works with SQLite. The `mysql` module can **copy** a shop to MySQL 8, to make reports. It is a copy, not a
synchronization: a change made in MySQL never comes back to the shop. The PIN codes are not copied.

```powershell
java -jar mysql/target/innova-mysql-0.1.0-SNAPSHOT.jar C:\path\of\the\shop
```

MySQL must be running, and the program asks for its password. The details and some examples of reports are in
[MYSQL.md](../backend/MYSQL.md).

## 17. Troubleshooting

**Start with the log.** It is a text file where Cella writes what it does, and the errors:
`%APPDATA%\Cella\logs\cella-0.log`.

| What you see | Why | What to do |
| --- | --- | --- |
| Nothing opens after the installation | The installer closes without a message and does not open Cella | Open Cella with the icon on the desktop |
| The window is slow to open | The first start is slower | Wait up to one minute, and don't click many times |
| "Database is newer than this application" in the log | The shop comes from a newer Cella | Install the newest version of Cella |
| `Failed to delete … .jar` during the build | An open Cella is using this file | Close Cella, then try again |
| `Unlink of file … failed. Should I try again?` | Git wants to delete a file that is still in use | Answer `n`. Your work is safe |
| `git push` stops with `HTTP2 framing layer` | The connection is slow | `git -c http.version=HTTP/1.1 push` |

**What happened to me.** I installed Cella and I thought that it did not open. In fact, I had opened the installer a second
time, not the application. The log showed it: each start adds a line `Starting Cella`, and there was
no new one.

### The files of a shop

They are in `%APPDATA%\Cella`. **Don't delete them, and don't change them by hand.**

| File | What it is for |
| --- | --- |
| `cella.db` | The whole shop |
| `shop-id.txt` and `device-id.txt` | The ID of the shop and the ID of the computer |
| `pending-…` | An action in progress: a sale, a cancellation, a repayment, a delivery, a correction or an import. Cella needs it after a power cut |
| `….lock` | A sign for the other windows: "this folder is in use" |
| `logs` | The log |

Two Cella windows can open the same shop, but a backup asks you to close the other one. See
[DATA_FOLDER.md](../desktop/DATA_FOLDER.md).

## 18. Known limits

This list was checked in the code on 30 December 2026. Read it again the day before the defense.

- The receipt cannot be printed. Its text exists in the code, but no button uses it.
- The sales file for Excel exists in the code, but it has no button yet.
- Cella manages one shop: no transfer to another shop, and no online synchronization.
- The Mobile Money reference is kept, but it is not checked with the operator.
- A purchase cannot be cancelled, and the debts to the suppliers are not followed.
- The PIN protects the access to Cella, but it does not encrypt the file of the shop.

## 19. Check that you understood

Answer aloud, then compare with the answer.

<details><summary>1. Can a screen write directly in the database?</summary>

No. It asks a service. Only the repository writes.
</details>

<details><summary>2. Why is 1.5 kg saved as 1500?</summary>

To keep a whole number, so an exact one. A `double` would make small errors.
</details>

<details><summary>3. The power goes out during a sale. What happens?</summary>

The small safety file is still there. Cella asks the database if the sale exists, then it tells the cashier.
</details>

<details><summary>4. Why don't we delete a cancelled sale?</summary>

The owner must see what happened, who did it and why.
</details>

<details><summary>5. I hide a button from the cashier. Is it enough?</summary>

No. The right must also be checked in `StaffPermissions`.
</details>

<details><summary>6. I want to add a column to the database. Where do I start?</summary>

With a new migration. We never change an old one.
</details>

<details><summary>7. The computer stops during a backup. Can the file be half finished?</summary>

A file named `cella-backup-….zip` is always complete. It receives this name only after the check.
</details>

<details><summary>8. My test passes. How do I know that it is useful?</summary>

I break the code on purpose. The test must become red.
</details>

## 20. Learn more

| Subject | Document |
| --- | --- |
| The sales and the payment | [SALES_SCREEN.md](../desktop/SALES_SCREEN.md) |
| Sign-in and rights | [SIGN_IN.md](../desktop/SIGN_IN.md) |
| Backup and restore | [BACKUP.md](../desktop/BACKUP.md), [RESTORE.md](../desktop/RESTORE.md) |
| The suppliers and the purchases | [SUPPLIERS.md](../backend/SUPPLIERS.md) |
| The copy to MySQL | [MYSQL.md](../backend/MYSQL.md) |
| The diagrams | [Diagrams](../diagrams/README.md). They were made in October 2026, and the database has changed since |
| Prepare the demo shop | [DEMO_SHOP.md](../defense/DEMO_SHOP.md) |
