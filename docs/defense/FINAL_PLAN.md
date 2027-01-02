# Final plan before 5 January

Proposed on 29 December 2026. **Last day for code: 30 December.** The team changes what it does not agree with.

## Decide today, together

- [x] **MySQL:** [the copy to MySQL](../backend/MYSQL.md) is a separate module and leaves the SQLite code as it is.
- [ ] **Lecturer:** ask the two questions below and write the answers here.
- [x] **Suppliers and purchases** are built. **Stock transfers** are not: this version manages one shop.

> Hello, we have two questions about our project. 1) MySQL is required. Our program uses SQLite on the shop's computer,
> because it must work without internet, and it can copy the shop to MySQL. Is that accepted? 2) We used AI coding agents
> for part of the code, and the Git history shows it. Must we declare it, and in what form?

## Who does what

| Who | By 30 December (code) | By 4 January (documents) |
| --- | --- | --- |
| Jean Pascal | **J1** and **J2**, from their own account | User manual |
| Willy | W3, repayments (done) | Database diagram at version 13, and the MySQL tables |
| Charles | [The Windows test](windows-test.md) on the latest installer | Developer manual: build, modules, tests, how to add a page |
| Patrick | Decisions, merges, the lecturer's answers | Report, slides, demo shop, video of the demo |

Each person writes and commits their own part from their own account. Nobody commits in another person's name, and nobody
changes old commits: the history must stay true.

A pull request that is not green on the evening of 30 December stays out. After that, only documents and fixes for
serious faults that the team agrees on.

## The defense: 25 minutes, then questions

| Time | Part | Who | Slides | What to show |
| --- | --- | --- | --- | --- |
| 0–5 | The problem | Jean Pascal | 1–4 | Three questions at closing time, one true example from a shop, what Cella does and does not do |
| 5–10 | UML | Charles | 5–7 | Use cases, classes, and the sequence of one sale |
| 10–15 | Database and Java | Willy | 8–11 | SQLite in the shop, the copy to MySQL, one transaction, one query, `core` and `desktop` |
| 15–25 | Live demo | Patrick speaks, Jean Pascal at the computer | 12 | The steps below |
| After | Questions | Everyone | 13 | Each person answers on their own part |

## The demo: 10 minutes

Use [the demo shop](DEMO_SHOP.md), never a real one. Turn off Wi-Fi in front of the jury first.

| Minutes | Step |
| --- | --- |
| 1 | Sign in as the cashier: no *Paramètres*, no buying price |
| 1 | Sell two products in cash; the stock goes down |
| 1 | Try to sell more than the stock: Cella refuses |
| 2 | Sell on credit, open *Clients*, record a repayment: the debt goes down |
| 1 | As the owner: the dashboard and the products to buy again |
| 1 | *Fournisseurs*: buy one of those products; the stock goes up |
| 1 | Cancel a sale with a reason; the stock comes back |
| 1 | Back up to a USB key |
| 1 | Copy the shop to MySQL and run one query *(MySQL already started)* |

Keep a recorded video ready. If something fails, play it and continue.

## What we say honestly

- **MySQL:** "The shop works on SQLite because it must sell without internet. We can copy it to MySQL. It is a copy, not a
  synchronization."
- **AI:** "We used AI coding agents for part of the code, and the Git history shows it. We can explain how it works."
  Then open a file. Each person must be able to do this for their part.
- **Not built:** stock transfers between shops, the online part, the export to Excel, debts to suppliers.
