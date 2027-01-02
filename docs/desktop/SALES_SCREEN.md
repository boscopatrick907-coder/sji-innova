# Ventes: the checkout screen

The Ventes (Sales) entry in the sidebar opens `SalesPanel`. The cashier searches for a variant,
builds a basket, chooses how the customer pays, and the sale is saved offline by `SaleService`, which also
removes the stock in the same database transaction. The screen never calls `StockService.adjust`.

## Using it

1. Type in the search box. Every word must match the name, internal reference, family, model,
   category or characteristics, ignoring case and accents. Only variants are listed, never a family.
2. Press Enter or click **Add to basket**. Up and Down choose another result while you type. Adding
   the same variant again adds one more unit to its line.
3. Click a quantity, or select the line and type, then press Enter. Delete or **Remove line** removes
   a line. Pieces and bags must be whole; kg and litres accept three decimals, with a comma or a dot.
4. Click **Take payment** (*Encaisser*). The question takes the place of the products, and the whole basket stays
   visible beside it. Cash is already chosen: click **Yes, cash received**. Or choose **Mobile Money** or **Credit**
   first. **Back** returns to the basket.

![The question before a sale is saved, 960×600](images/sales-confirm-960-fr.png)

The saved receipt reference and total appear after the sale, and the stock column is read again.
Buying prices are never shown: a basket line does not even contain one.

## Cash, Mobile Money or credit (C3)

![Credit: the customer, and the debt after this sale, 960×600](images/sales-pay-credit-960-fr.png)

| Choice | What the page asks | What is saved with the sale |
| --- | --- | --- |
| **Espèces** | Whether the cash was received. No extra click | `Payment.Cash` |
| **Mobile Money** | The operator's reference, required, 100 characters at most. Cella keeps it, but does not check it | `Payment.Momo` |
| **Crédit** | The customer, required. The page shows what they owe now, and after this sale | `Payment.Credit` |

- **Each sale starts again on cash,** with no reference and no customer left from the one before.
- **Customers.** Their names and debts are read in the background each time *Crédit* is chosen. The search ignores
  accents and capitals, and also looks in the phone numbers. Only a customer who is on screen can be sold to. If the
  debts cannot be read, the page says so and never shows them as zero.
- **Nouveau client** asks for a name and a phone number. The same name without another phone number is refused, because
  one person with two records would have two half debts. Spaces in a phone number make no difference.
- **A power cut keeps the payment.** `PendingCheckout` holds it, so a retry sends the same one. A cash sale keeps format 1
  of the file, so a file from an older Cella still means cash. The others use format 2, which an older Cella refuses instead
  of sending the sale as cash:

```properties
format=2
payment=momo
momoReference=MP261228.0941.C48213
```

For credit, the last two lines are `payment=credit` and `customerId=<UUID>`.

- **History and receipt.** The history has a *Paiement* column. The receipt names the customer or shows the reference,
  read in the background when it is opened.
- **Cancelling** works for all three and says the right thing: give the cash back, send the Mobile Money back, or the
  debt gets smaller. If the customer already paid back so much that the debt would go below zero, the core refuses, and
  the page says why.
- **Who.** The owner and cashiers sell on credit and add customers. Only the owner cancels.

**Tests:** `PaymentChoiceTest` (20), two more in `PendingCheckoutStoreTest`, and a credit sale through the real window in
`SalesShellIntegrationTest`.

**Known limits:** the dashboard still counts a credit sale as money received, until W4. Cella does not notice the same
Mobile Money reference used twice. The debts are read one customer at a time, which suits a shop with some hundreds of
customers, not thousands.

## A double click never confirms a sale (C3a)

Before C3a, **Oui, espèces reçues** appeared exactly where **Encaisser** was. The second click of a double click
confirmed the cash before anybody could read the question.

- **The question is on the left,** in `PaymentPanel`. Nothing that saves a sale is under the mouse after *Encaisser*.
- **The way back is protected too.** After an answer, the products are under the mouse again. For half a second, a
  mouse click there adds nothing, so a double click on an answer cannot put a product in the next basket. The keyboard
  is never held back.
- **The basket keeps its room.** While it is locked, *Retirer la ligne*, *Prix catalogue* and their hint are hidden:
  they could do nothing. At 960×600 three lines are visible, where almost none was before.
- **While the sale is being saved,** the question stays with its buttons off, and the products come back with the answer.

**Tests:** `PaymentPanelTest` (9) sends real mouse clicks to whatever is at that point of the page, at both window sizes.

## Exact amounts

Quantities are whole thousandths in a `long` (1000 = 1 piece, bag, kg or litre), parsed with
`BigDecimal`, never floating point. Each line is rounded to whole FCFA with exact halves going up,
then the rounded lines are added with overflow checks. This is the same calculation as `SaleService`,
and `CheckoutTest` checks that the two agree. After a sale, the screen shows the saved totals.

## How a sale stays safe

`Checkout` follows one rule: save the details first, send second, forget them only once the answer
is certain.

| What happens | What the cashier sees | Saved file |
| --- | --- | --- |
| The sale is saved | Receipt and total; the basket empties | Removed |
| Not enough stock, or the sale is refused | The reason; the basket stays and can be changed | Removed |
| The details cannot be written to disk | Nothing was sent; the basket stays | None |
| Any other failure: no certain answer | The basket locks; **Try again** or **Cancel this sale** | Kept |
| Cella closes during a sale | At the next opening: the same locked basket and choice | Kept |
| The file cannot be read | New sales are blocked; **Set the file aside** | Left untouched |

- **Try again** sends the same sale ID, receipt, device, lines and prices. `SaleService` recognises a
  repeat and returns the saved sale, so a second sale or a second stock deduction cannot happen.
- **Cancel this sale** first checks the database. If the sale was really saved, it is reported as saved.
- Opening the screen reads the database and the file, but it never sends anything by itself.
- **Set the file aside** renames the file to `pending-checkout-damaged-<time>.txt`. Nothing is deleted.
  Refresh also notices a file that someone fixed or moved by hand.

One basket keeps one sale ID. After a refusal, the same basket reuses its ID; a changed basket gets a
new one, which is safe because the old ID was never saved.

Each sale sends its unit prices explicitly. `customUnitPrice` is used only to freeze the price the
customer was told, so a retry can never charge a different amount. No screen can type a custom price,
and discounts and tax are not part of this milestone.

## Receipt references

The format is `REC-<yyyyMMdd>-<12 hexadecimal characters of the sale ID>`, for example
`REC-20261105-C527DE5980E6`. The database does not force receipts to be unique, so the reference uses
48 random bits. There is no counter, so a restart or a second computer cannot repeat a number by
counting from the same place.

## The pending file: `pending-checkout.txt`

It sits in the data folder, next to `cella.db`, and normally exists only while a sale is being sent.
It is a Java properties file in UTF-8, written to `pending-checkout.txt.tmp`, forced to disk, then
moved over the real file in one step, so a power cut never leaves half a file.

```properties
format=1
saleId=<UUID>
shopId=<UUID>
deviceId=<UUID>
receiptNumber=REC-20261105-C527DE5980E6
lineCount=1
line.0.productId=<UUID>
line.0.label=Riz - Basmati, sac de 25 kg
line.0.reference=P-0001
line.0.unit=bag
line.0.quantityMilli=2000
line.0.unitPrice=28000
```

Do not edit this file. A wrong format, a missing value, an impossible quantity or a shop ID that is not
this shop's all count as damage. A future format must use a new `format` number. Format 2 is a sale paid by
Mobile Money or on credit (C3, above).

## Known limitations

- The history reads every sale of the shop each time it opens, because the service has no paging. This suits the pilot; a shop with years of sales will need paging.
- A basket keeps the price from when the line was added. Core has no product edit yet, so a price
  cannot change while a basket is open. When an edit screen arrives, this needs another look.
- Checkout recovery is coordinated across copies of Cella using the same local data folder:
  a JVM-local lock plus an OS file lease covers recovery, submission and confirmation.
  A competing active checkout is blocked; a different pending request cannot be overwritten.
  This is local-filesystem coordination, not multi-device/cloud synchronization.
- Stock in the screen is guidance. The database makes the final decision when the sale is saved.
- A receipt is printed from the history, with `ReceiptPrinter` and `ReceiptPage`. It has no shop name yet, and an open
  drawer or automatic cut is not supported. A printer that fails never changes the sale.
- No partial return, discount, tax or sync yet. [Sign-in](SIGN_IN.md) names the seller.

## Code map

Everything is in `desktop/src/main/java/cm/sji/innova/desktop/sales/`.

| Class | Job |
| --- | --- |
| `Quantities` | Typed text to exact quantity, and back |
| `BasketLine`, `Basket` | The lines and exact totals |
| `PendingCheckout` | One frozen sale: IDs, receipt, lines, prices |
| `PendingCheckoutStore` | The file above |
| `Checkout` | The safety rules, with no screen code |
| `SalesPanel` | The page: what can be clicked at each moment |
| `PaymentPanel` | How the customer pays, in the place of the products (C3) |
| `SaleHistoryFilter` | Sorting and filtering saved sales, with no screen code |
| `SalesHistoryPanel` | The saved sales page, shown inside `SalesPanel` |
| `SaleDetailsPanel` | One saved receipt, shown inside `SalesHistoryPanel` |
| `SaleCancellation` | Sends one cancellation and finds out what really happened, with no screen code |
| `PendingCancellationStore` | The file that keeps an unfinished cancellation (C2) |
| `NoticeBar` | One sentence and one button about it, at the top of the till and of the history |
| `CancelSalePanel` | The question at the bottom of the owner's receipt |

`shell/SalesSlot` builds the panel from `AppContext`. The panel reads nothing until it is opened, and it
reads products and stock again each time it is opened.


## Sales history

**Historique des ventes** at the top of Ventes opens the saved sales of this shop. **Retour à la caisse**
returns to the checkout. Both are pages of the same `SalesPanel`, so going there only swaps what is shown:
the basket, a waiting cash confirmation and an unfinished sale stay exactly as they were.

- **The list only reads.** `SalesHistoryPanel` calls `SaleService.listSaleStates` in a background thread. It never
  changes a sale or `pending-checkout.txt`. Only a cancellation, below, changes the stock.
- **Effective status.** Each row shows Payée, À crédit or Annulée in words, from `SaleState`. A cancelled sale keeps
  its row.
- **Order.** Newest first; two sales saved at the same instant are ordered by their ID, so the order never
  changes between reads. The sort works on a copy of what the service returned.
- **Filters.** Any part of the receipt, ignoring case; all, paid or cancelled; and an optional range of days
  written `jj/mm/aaaa`, both days included. The filters stay in place when the page is left and opened again.
- **Time zone.** Saved times stay in UTC. They are displayed in Africa/Douala by `CatalogStyle.localDateTime`, and
  the day filters use the same zone: a Douala day starts at 23:00 UTC on the day before.
- **What replaces the table when there is no row:** loading, no sale saved yet, no sale matching the filters,
  a wrong date, or a failed read with **Réessayer**. A failed read says that it does not mean there are no
  sales, and it removes the old rows rather than leaving them looking current.
- **Newest read wins.** Each read has a number, and an older read that finishes late is ignored.
- **While a sale is being saved** the history button is disabled. If a sale is unfinished or its file is damaged,
  the history can still be opened, and a warning says the sale is still waiting at the checkout.
- **A quantity still being typed** is finished first, as when clicking anywhere else. If it is refused, the
  line keeps its previous quantity and the reason stays on the basket.

## Receipt details (OFF-01)

Select a sale in the history, then click **Ouvrir le reçu →**, press Enter, or double-click it. Typing part of
a receipt in the search box then pressing Enter also opens the selected sale; Enter in an empty search box
opens nothing. **← Retour à l’historique** or Escape returns to the list with the same search, status,
dates and selected sale, and **Retour à la caisse** from there finds the basket as it was.

- **Only saved values.** The receipt, date and time (Africa/Douala), payment, status, and each line's
  product name, reference (such as `P-0001`), quantity in its unit, charged unit price and line total all
  come from the saved sale. The total is the saved total. Nothing is looked up in today's catalogue or
  calculated again, so a later price, name or reference change never alters an old receipt. A saved sale
  has no buying price, so none can appear.
- **References of older sales.** Each sale line has saved its product's reference since schema 9. Lines
  saved before took their product's reference during the upgrade; shop references are never edited, so it is
  the reference the product had when it was sold.
- **Cancelled sales** say Annulée, with a notice giving the cancellation date and the reason exactly as it
  was recorded. The original lines and total stay on the page.
- **Opening it only reads.** The receipt uses the sale already read for the list, and writes nothing. For Mobile Money
  and credit, one small read adds the reference or the customer.
- **Reads while it is open.** If the history is read again while a receipt is open, for example when you
  come back to Ventes from another screen, the receipt shows the newer read of the same sale, such as a
  cancellation made meanwhile. If that read
  fails, the receipt stays on screen, and the list shows the failure on the way back.

## Cancel a sale (C1)

The owner opens a receipt and clicks **Annuler la vente**. The question opens on the page, not in a pop-up. It
gives the receipt number, what goes back into stock (the first three lines, then how many more), and the amount to
give back. A **reason is required**, 200 characters at most.

![The question, 960×600](images/sale-cancel-question-960-fr.png)

![After the cancellation, 960×600](images/sale-cancel-done-960-fr.png)

| What happens | What the owner sees | Stock |
| --- | --- | --- |
| The sale is cancelled | *Annulée*, the reason, and the amount to give back | Back once |
| The reason is missing or too long | What to correct; nothing is sent | Unchanged |
| Another window had already cancelled it | A clear message, with the first reason | Not changed again |
| Nothing was saved | Try again, with the same operation ID | Unchanged |
| No certain answer | **Réessayer** sends exactly the same request; the reason is locked | Never twice |
| The computer stops in the middle | See C2, below | Never twice |

- **Only the owner.** `SalesSlot` allows it for a signed-in owner (`AppContext.canManage()`), and the record names that
  person (`AppContext.user().id()`). A cashier's page does not contain the button, and `StaffPermissions` refuses a
  cashier in any case.
- **Once.** The operation ID is chosen when the question opens, before anything is sent, and every try uses it. The
  database recognises a repeat, and accepts one cancellation for each sale. While a request is on its way, nothing on
  the page can be clicked.
- **After a failure, the saved sale decides.** `SaleCancellation` reads it again and says cancelled, not cancelled, or
  uncertain. It never guesses.
- **Nothing is deleted.** The core adds a `voided` event, the stock movements and an audit record in one transaction.
  A product archived since the sale is on sale again.
- **Around it.** The history keeps its filters and selected sale. The till reads the stock again. *Changer* is refused
  while a question is open. Escape closes the question first, then goes back. In the smallest window, the list of items
  is hidden while the question leaves no room for one line.

**Tests:** `CancelSaleTest` (17) on a real database with the core's permissions, and `CancelSaleSignInTest` (2) through the
real window, as the owner and as a cashier.

## A cancellation survives a power cut (C2)

The rule is the same as for a sale: **save the request first, send it second, forget it only once the answer is
certain.** The request waits in `pending-cancellation.properties`, in the data folder.

![At the next opening, 960×600](images/sale-cancel-unfinished-960-fr.png)

![Its receipt, 960×600](images/sale-cancel-retry-960-fr.png)

| When the computer stopped | What the owner sees at the next opening |
| --- | --- |
| Before the file was written | Nothing: nothing was sent, and the sale is still *Payée* |
| After the file, before the database saved it | *L'annulation du reçu … n'est pas terminée*, with **Ouvrir le reçu** |
| After the database saved it | *L'annulation … est bien enregistrée*, and the amount to give back. The file is gone |

- **At once.** If a cancellation is waiting, Cella opens **Ventes** for the owner instead of Produits. The notice is at
  the top of the till and of the history, even if the filters hide the sale.
- **Never by itself.** Opening a page only asks the database what happened. On the receipt, the owner clicks
  **Réessayer**, which sends exactly the same request, or **Garder la vente**, which first checks that the sale was
  not already cancelled.
- **Only by the person who asked.** The file names them, and the request is never sent for someone else. A cashier
  sees nothing about it, and the file waits untouched. *Changer* is allowed, because nothing can be lost.
- **One at a time.** While one waits, another sale cannot be cancelled. The message says so.
- **Backups.** A backup or a restore refuses while a cancellation is waiting (`REQUEST_PENDING`), and no cancellation
  can start during one.
- **A file that cannot be used** (damaged, from another shop, or for an unknown sale) is never guessed or deleted. The
  owner sets it aside, and it becomes [evidence](RECOVERY_EVIDENCE.md).

```properties
format=1
operationId=<UUID>
shopId=<UUID>
saleId=<UUID>
deviceId=<UUID>
performedBy=<UUID of the owner>
reason=Erreur de caisse
```

The file is written under a temporary name, forced to disk, then renamed in one step. Do not edit it.

**Tests:** `CancelRecoveryTest` (17), `PendingCancellationStoreTest` (4), and `CancelForcedCloseDrillTest` (3), which kills a
real Cella process just before and just after the database saves the cancellation.

## Review correction — pending checkout ownership

Charles's original commits (through `a99b36f`) are retained. Follow-up fixes add
CheckoutFileLease: a per-path JVM lock plus an OS file lock on
`pending-checkout.txt.lock`. Lease acquisition is nonblocking; another active
writer shows a translated recovery message rather than freezing Swing. File and
SQLite calls remain off the EDT. Keep the lock file in place while Cella runs.
Nested store operations reuse the current thread's lease.

The lease covers the complete Checkout operation, including the database check,
send and recovery-file cleanup. Saves use uniquely named temporary files and
refuse to replace an existing different request. Identical pending saves are a
no-op. Retry/discard verify the original request first; cleanup uses an expected
sale ID, so a stale window cannot remove a newer pending checkout. Replaying an
already saved sale without a pending file reads its saved record without sending
an untracked request. A readable valid request cannot be moved aside by a stale
“damaged file” action.

A second window may preserve an unsent basket while another sale is unresolved.
Refresh checks recovery again. Database idempotency and file ownership work
together: no window is allowed to erase the identity needed for safe restart.
Corrupt/unavailable storage remains blocked for recovery. A failed recovery-file
write never submits a new sale.

Regression coverage includes conflicting pending saves, stale clear/discard,
active submissions across service instances, a separate JVM holding the OS lock,
restart/response-loss paths and storage becoming unavailable after opening Sales.
Original single-sale, quantity, rounding, search and GUI integration tests remain.
Real Windows GUI testing is still separate from these headless checks.
