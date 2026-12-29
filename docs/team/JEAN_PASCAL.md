# Jean Pascal: receipts as text, and sales for Excel

## My tasks

Only code, done with a coding agent. Do them in this order. Change `[ ]` to `[x]` when one is merged. Details are below.

- [ ] **Today:** send your GitHub username to Patrick
- [x] **J1** The text of a receipt — start now, **Patrick is waiting for this**
- [x] **J2** Turn the sales into a file that Excel opens
- [ ] **J3** The button *Exporter* in the sales history *(after J2)*
- [ ] **P4** Final test and rehearsals, with everyone
- [ ] Prepare slides 2 and 10

Updated 27 December 2026. This replaces the earlier version: the demo products are done, so you have only code now.
Read [the team plan](README.md) first.

**Your track in one sentence:** you write the text that Cella prints on every receipt, and you let the owner open the
sales in Excel.

| Shard | Branch | What you create | Time to plan |
| --- | --- | --- | --- |
| J1 | `receipts/text` | One class and its test | two evenings |
| J2 | `sales/export-file` | One class and its test | two evenings |
| J3 | `sales/export-button` | One button and its test | two evenings |

**Use your own GitHub account**, so the work is recorded under your name. No database change in any of them.

## Before you start (once)

1. Install JDK 21, Git and your coding agent (Claude Code or Antigravity).
2. Clone the project, then run `.\mvnw.cmd clean verify`. It must end with `BUILD SUCCESS`.
3. Make the [demo shop](../defense/DEMO_SHOP.md), open it and sell something. Now you know what the code is for.

## The prompt for your agent

Change `J1` to the shard you are doing.

> Read docs/team/README.md and docs/team/JEAN_PASCAL.md. We are doing shard **J1** only. I am a beginner in Java. Look
> at SaleState.java, Sale.java, SaleItem.java and Quantities.java first. Explain the plan in simple words and wait for
> my OK. Write one small step at a time. Change only the files the shard names. Run the tests and show me the result.
> At the end, ask me 5 questions about the code, one at a time, and correct me. Do not push until I ask.

## J1 — The text of a receipt

- New file `desktop/src/main/java/cm/sji/innova/desktop/receipt/ReceiptText.java`, and a test beside the other desktop
  tests.
- One method: `static List<String> lines(SaleState state, String shopName, int width)`.
- Every line is at most `width` characters (42 for till paper):

```text
              Boutique Awa
Reçu REC-20261227-4F1C22A09B7E
27/12/2026 15:12
------------------------------------------
Riz parfumé 5 kg
  2 x 4 500                    9 000 FCFA
------------------------------------------
TOTAL                          9 000 FCFA
                  Merci
```

- Read only the saved sale (`state.sale()` and its `items()`), never the catalogue. Quantities are thousandths:
  `2000` means 2 and `1500` means 1,5. Money is whole FCFA. Dates use the time zone `Africa/Douala`.
- A cancelled sale (`state.voided()`) shows `*** ANNULÉE ***` at the top.
- **Tests:** a normal sale, 1.5 kg, a very long product name, a large total, a cancelled sale.

## J2 — The sales as a file for Excel

- New file `desktop/src/main/java/cm/sji/innova/desktop/sales/SalesFile.java`, and its test.
- One method: `static String csv(List<SaleState> sales)`. One line for each article sold:
  `Date;Reçu;Statut;Produit;Quantité;Unité;Prix;Total`
- Separate with `;` and start the text with `\uFEFF`: French Excel then opens it with the right columns and accents.
- A name with `;`, a quote or a new line goes between quotes, and a quote inside is doubled.
- A name that starts with `=`, `+`, `-` or `@` gets a `'` in front. Otherwise Excel would run it as a formula.
- A cancelled sale stays in the file with the status *Annulée*.
- **Tests:** no sale, accents, 1.5 kg, a name with `;` and quotes, a name starting with `=`, a cancelled sale.

## J3 — The button *Exporter*

- In `SalesHistoryPanel.java`: a button, for the owner only, that saves the sales **shown by the filters**. Tell Charles
  before you start: it is Charles's page.
- Ask where to save with `JFileChooser`. Write the file in the background (`SwingWorker`), never on the event thread.
- If the file exists, ask before replacing it. If it cannot be written, say so in the page. Texts in French **and**
  English.
- **Tests:** a cashier has no button; the file holds only the filtered sales; a folder that cannot be written gives a
  message.

## If you are stuck

Say so in the group chat the same day, with the error message. That is normal and is not a problem. A small pull request
that works is better than a big one that is late.

## What you defend

You present **slide 2 (the problem)** and **slide 10 (how we check it)**, and you work the computer during the demo. For
slide 2, read the interview notes the team collects.

Be able to explain without your AI:
1. What does `ReceiptText` receive, and what does it return?
2. Why is 1.5 kg stored as 1500?
3. Why does the receipt use the saved price and not today's price?
4. Why could a product name be dangerous in Excel, and what did you do about it?
5. What does one of your tests check, and what happens if you break the code?

If someone asks what you did, say exactly that. It is real work, and the files carry your name.
