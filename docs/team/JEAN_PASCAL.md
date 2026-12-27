# Jean Pascal: demo shop, real testing and the receipt text

## My tasks

Do them in this order. Change `[ ]` to `[x]` when one is merged or done. Details are below.

- [ ] **Today:** send your GitHub username to Patrick
- [ ] **J1** List 15 products with prices — start now, no programming
- [ ] **J2** Test Cella by hand on Windows
- [ ] **J3** Receipt text in Java *(Patrick is waiting for this)*
- [ ] **J4** Interview one shop owner and write the user guide
- [ ] **P4** Final test and rehearsals, with everyone
- [ ] Prepare slides 2 and 10

Updated 26 December 2026. Welcome. Read [the team plan](README.md) first. This brief replaces your earlier one.

**Your track in one sentence:** you prepare the shop the jury will see, you are the person who proves Cella works on
a real Windows PC, and you write one small piece of Java that every receipt uses.

You do not need to know the whole project. Each shard is small, and the first needs no programming.

| Shard | What | Needs | Time to plan |
| --- | --- | --- | --- |
| J1 | Demo products | a browser or Excel | one evening |
| J2 | Test Cella by hand on Windows | a Windows PC | one afternoon |
| J3 | Receipt text (Java) | JDK 21 and an AI tool | two or three evenings |
| J4 | One shop owner's opinion, and a one-page user guide in French | a phone, a notebook | one afternoon |

Do them in this order. J1, J2 and J4 wait for nobody. **Patrick waits for J3.**

**Use your own GitHub account**, so the work is recorded under your name. Ask Patrick for access today.

## J1 — Demo products (your first pull request)

Create `docs/defense/demo-products.csv` with **15 products** of a real neighbourhood shop. First line, exactly:

```csv
name,model_reference,category,unit,buying_price,selling_price
Riz parfumé 25 kg,,Alimentation,bag,17000,19500
Savon de ménage,,Entretien,piece,400,500
```

- `unit` is only `piece`, `bag`, `kg` or `litre`. Prices are whole FCFA, without spaces.
- Use prices you have checked in a shop. Include at least 3 categories and all 4 units.
- Easiest way: on GitHub, open `docs/defense`, *Add file* → *Create new file*, paste, then *Create a new branch
  and start a pull request*.

Done when: the file imports in Cella (*Produits* → import button) with no error line.

## J2 — Test Cella by hand on Windows

Nobody has done this yet, so your results matter. Use a **test shop**, never a real one:

```powershell
java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --data-dir ./data/pascal-test
```

Create `docs/defense/windows-test.md` with this table. Write what you **really** saw. A failure you find is a success for
the team. Leave "not done" where you did not test.

| # | Do this | Expected | What I saw |
| --- | --- | --- | --- |
| 1 | First start: create the owner | A recovery code is shown once | |
| 2 | Import your J1 file | 15 products appear | |
| 3 | Receive 10 of one product | Stock shows 10 | |
| 4 | Sell 2 | Stock shows 8, and the sale is in the history | |
| 5 | Close Cella, open it again | It asks for a PIN, and stock is still 8 | |
| 6 | Add a cashier, switch to them | No *Paramètres*, no buying price | |
| 7 | Type a wrong PIN 5 times | It makes you wait | |
| 8 | Make a backup (owner) | "Sauvegarde" succeeds, and the file exists | |
| 9 | Turn Wi-Fi off and sell | The sale works | |
| 10 | Make the window small | Nothing important is hidden | |

Add your Windows version, screen size and a screenshot of any problem. Send problems to the group chat.
**Do it again** when Charles finishes C1, Willy finishes W3, and on the final version.

## J3 — Receipt text (your Java code)

**Goal:** one class that turns a saved sale into lines of text. Patrick then draws those lines on paper.

- Branch `receipts/text`. New file
  `desktop/src/main/java/cm/sji/innova/desktop/receipt/ReceiptText.java`, and a test beside the other desktop tests.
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
- Tests: a normal sale, 1.5 kg, a very long product name, a large total, a cancelled sale.

Start your AI tool with:

> Read docs/team/README.md and docs/team/JEAN_PASCAL.md. We are doing shard J3 only. I am a beginner in Java. Look at
> SaleState.java, Sale.java, SaleItem.java and Quantities.java first. Explain the plan in simple words and wait for
> my OK. Write one small step at a time and explain each line I ask about. Create only the new class and its test.
> At the end, ask me 5 questions about the code and correct me. Do not push until I ask.

If you are stuck for a full day, say so in the group chat the same day. That is normal and is not a problem.

## J4 — A shop owner, and a user guide

- Talk to **one** real shop owner for 15 minutes: how do you record sales, stock and debts? What goes wrong most?
  Then show Cella. Write their real words in `docs/defense/interview.md`, with permission and without their full name.
- Write `docs/defense/GUIDE_UTILISATEUR.md`, one page in French: open, sell, receive, back up.

## What you defend

You present **slide 2 (the problem)** and **slide 10 (how we check it)**, and you work the computer during the demo.
This suits you: after J2 and J4 you will know both better than anyone.

Be able to explain without your AI:
1. What problem does the shop owner you met have, in their words?
2. How did you test Cella, and what did you find?
3. What does `ReceiptText` receive, and what does it return?
4. Why is 1.5 kg stored as 1500?
5. Why does the receipt use the saved price and not today's price?

If someone asks what you did, say exactly that. It is real work, and the files carry your name.
