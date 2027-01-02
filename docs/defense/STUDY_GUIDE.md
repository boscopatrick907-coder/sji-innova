# Defense study guide

You do not need to know every line. You need to explain **what Cella does, five important ideas, and why we chose
them**, and open the right file when asked. Slides: [Cella_presentation.pdf](Cella_presentation.pdf).

This guide describes the version of 31 December 2026.

## Who masters what

| | Presents | Must know best | Files to open and explain |
| --- | --- | --- | --- |
| **Patrick** | Slides 12 and 13; talks during the demo | Architecture, choices, what is missing | `DesktopApplication`, `AppContextLoader`, `ShellPanel` |
| **Charles** | Slides 5 to 7 (UML) | A sale from click to disk; crashes; cancelling | `Checkout`, `SaleService`, `SqliteSaleRepository` |
| **Willy** | Slides 8 to 11 (database and Java) | Database, stock, permissions, debts | `SqliteDatabase`, `SqliteStockRepository`, `StaffPermissions` |
| **Jean Pascal** | Slides 1 to 4 (the problem); works the computer in the demo | The shop owner's problem; how we test; the receipt | `ReceiptText` and `SalesFile` (J1, J2), `windows-test.md` |

Everyone must be able to answer the questions marked ★, whoever is asked.

## What to say on each slide

Say it in your own words. Do not read the slide.

| Slide | The idea | Be ready to answer |
| --- | --- | --- |
| 2 | One true story from a shop, then the three questions | Which shop owner told you this? |
| 3 | Each tool solves a part, and leaves a gap | Why not simply use Excel? |
| 4 | Show the money, the credit and the products to buy | Why is credit separate from the money received? |
| 5 | The owner can do all that the cashier does, and more | Where is a right checked? In `StaffPermissions` |
| 6 | A sale is made of lines; a payment is cash, Mobile Money or credit | Why does a line copy the product's name and price? |
| 7 | Read it from top to bottom, then show the two endings | What if two people sell the last item? |
| 8 | A screen never touches the database | Why two modules? |
| 9 | Start from `sales`, follow the links | What is a foreign key? Why is a debt not stored? |
| 10 | Everything between `BEGIN` and `COMMIT` is kept, or nothing | What does the same ID change after a power cut? |
| 11 | Explain `LEFT JOIN` and `v.id IS NULL`: without cancelled sales | Why is it a copy and not a synchronization? |
| 13 | Say what is not done before the jury asks | Show one file and explain it |

## Learn it in 5 sessions

1. **Use it (1 h).** Make a test shop. Add products, receive stock, sell, sign in as a cashier. Say aloud what happens.
2. **Follow one sale (1 h 30).** Open the files of idea 2 below, in order. Draw the path on paper without looking.
3. **The database (1 h).** Read `SqliteDatabase.java`. List the tables and say what each one is for.
4. **Your own shard (1 h 30).** Explain your pull request to another member, who must interrupt with "why?".
5. **Mock defense (1 h).** Slides, demo, then ten random questions from this page.

Good question for your AI: *"Do not write code. Ask me one question at a time about `Checkout.java`, correct me, and
stop when I can explain it alone."*

## The five ideas

### 1. Rules and screens are separate
`core` holds the rules and the database. `desktop` holds the windows. A screen asks a **service** (for example
`SaleService`), and the service asks a **repository** (for example `SqliteSaleRepository`), the only place with SQL.
**Why:** rules can be tested without a window, and a future web version can reuse `core`.

### 2. A sale is saved completely or not at all
1. `SalesPanel`: the cashier confirms. The sale already has its own unique number (a UUID).
2. `Checkout`: writes the request to a small file on disk **first**.
3. `SaleService`: takes the prices, calculates each line and the total.
4. `SqliteSaleRepository`: opens a transaction with `BEGIN IMMEDIATE`, checks the stock, removes it, saves the sale
   and its lines, then `COMMIT`.
5. `Checkout`: removes the small file.

If the power goes out before `COMMIT`, nothing is saved. If it goes out after, everything is. Either way the small
file is still there, so Cella asks the cashier to retry. The retry uses the **same UUID**: if the sale exists, Cella
returns it instead of making a second one.

### 3. History is added to, never changed
Sales and stock movements cannot be edited or deleted: the database itself refuses (triggers). A mistake is
corrected by adding a new record. **Why:** the owner can always see what really happened, and by whom.

### 4. Exact numbers
Money is whole FCFA. Quantities are thousandths: 1.5 kg is `1500`. **Why:** computers store decimals like 0.1
approximately, and small errors add up. Whole numbers are exact.

### 5. Permissions below the screen
Hiding a button is not security. `StaffPermissions` wraps the repositories, so a cashier's request to correct stock is
refused by `core` even if a screen offers it. A cashier's product list arrives with no buying price in it.

## Questions the jury may ask

**★ What problem do you solve?**
Many small shops use paper or memory for stock, sales and debts, and internet and electricity are not reliable. Cella
works without internet and survives power cuts. *(Add one true example from a shop owner you interviewed.)*

**★ What is finished and what is not?**
Finished: products, stock, sales in cash, by Mobile Money and on credit, cancelling, history, customers and repayments,
suppliers and purchases, dashboard, logins, backup and restore, the copy to MySQL, printing a receipt, the
installer. Not finished: the button to export to Excel and the shop's name on the receipt. Not started: transfers between shops, the online part, a phone page, WhatsApp.

**★ Did AI write your code?**
Be honest. "We used AI coding agents for much of the code. We chose the problem, the rules and the priorities, divided
the work, reviewed the changes and tested the app. Automatic tests check each change on Windows and Linux. Ask us how
any main part works." Then prove it by opening a file. Never claim you typed everything.

**★ Why offline first?**
A shop must sell when the network is down. The data is on the shop's computer. The internet will add things later, such
as seeing sales from a phone, but selling will never depend on it.

**Why Java and Swing, not a website?**
It runs on ordinary Windows computers, needs no server, reads local files and works offline. We also know Java.

**Why SQLite and not MySQL?**
SQLite is one file inside the app: nothing to install or administer, and it is safe during power cuts. MySQL is a server;
it suits the future cloud part, where many shops connect. A separate module, [`mysql`](../backend/MYSQL.md),
copies a shop to MySQL 8 for reports. It is a copy, not a synchronization.

**What if two people sell the last item at the same time?**
`BEGIN IMMEDIATE` lets one write at a time. The second sale then sees that stock is zero and is refused.

**What if the computer is stolen or the disk fails?**
The owner restores a backup from a USB key. Cella reminds the owner after seven days. Sales made after the last
backup are lost, so back up often. Automatic online copies are a future step.

**Is a 4-digit PIN secure?**
It stops staff from doing what they should not inside Cella. PINs are stored as a slow, salted fingerprint (PBKDF2), and
five wrong tries mean waiting. It does **not** protect the file from someone who takes the computer. For that you also
need a Windows password and disk encryption.

**How do you know it works?**
664 automatic tests at this version. On Windows, 2 are skipped because they need a MySQL server. Each change is built on Windows and
Linux. *(Say what you tested by hand on Windows, and only that.)*

**What is a migration?**
A step that upgrades an old shop's database when Cella gains a feature. Logins are version 11, and suppliers are version 13. It runs inside a
transaction, so a failed upgrade leaves the old data. An older Cella refuses a newer file instead of damaging it.

**Is Mobile Money connected to MTN or Orange?**
No. The cashier copies the reference from the SMS, and Cella keeps it with the sale. Automatic checking needs an
agreement with the operator.

**How will you earn money?**
*(The team must decide. Prepare a price and one reason. Do not invent market numbers.)*

**Why would a shop choose you over Odoo or Excel?**
Excel does not protect history or stop two mistakes. Large tools are made for bigger companies and often need internet.
Cella is made for one shop: French, FCFA, offline, simple.

**What was the hardest part?**
A good true answer: the moment the power goes out during a sale. We had to make sure it is neither lost nor counted
twice. See idea 2.

If you do not know: *"I am not sure. I would look in this file"*, and open it. That is better than guessing.

## Words to know

| Word | Simple meaning |
| --- | --- |
| UUID | A long random number that identifies one thing, with practically no risk of a duplicate |
| Transaction | Several changes that all succeed or all fail |
| Trigger | A rule inside the database that runs by itself, here to refuse edits |
| Idempotent | Doing it twice has the same effect as once |
| Repository | The only class allowed to talk to one part of the database |
| Event thread | The single worker that draws the window; if it waits, the app freezes |
| Hash | A one-way fingerprint: you can check a PIN but not read it back |

## The demo (4 minutes)

This is the short version. The defense now has 10 minutes for it: follow [the final plan](FINAL_PLAN.md).

Use [the demo shop](DEMO_SHOP.md), never a real one. **Turn off Wi-Fi in front of the jury first.**

1. Sign in as the cashier. Show that there is no *Paramètres* and no buying price. (40 s)
2. Sell two products. Show the stock go down. (50 s)
3. Open the receipt in the history. (20 s)
4. Switch to the owner. Show the dashboard and the low-stock product. (40 s)
5. Cancel the sale from its receipt. Show the stock come back. (40 s)
6. Make a backup to a USB key. (30 s)
7. Finish on the dashboard and say what comes next. (20 s)

If something fails, say "let me show you the recording" and play the video. Do not debug in front of the jury.
