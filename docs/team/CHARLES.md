# Charles (Takou): cancel a sale, then choose the payment

## My tasks

Do them in this order. Change `[ ]` to `[x]` when one is merged or done. Details are below.

- [x] **C1** Button to cancel a sale
- [x] **C2** A cancellation survives a power cut
- [x] **C3a** The cash question beside the basket: a double click on *Encaisser* no longer saves a sale
- [ ] **C3** Choose cash, Mobile Money or credit at checkout *(wait for Willy's W1)*
- [ ] **P4** Final test and rehearsals, with everyone
- [ ] Prepare slides 5 and 8

Updated 26 December 2026. Read [the team plan](README.md) first. Your backup and restore work is merged; thank you.
This brief replaces the earlier ones, which stay in Git history.

**Your track in one sentence:** the owner can cancel a wrong sale safely, and the cashier can choose cash, Mobile
Money or credit.

| Shard | Branch | Starts |
| --- | --- | --- |
| C1 Cancel page | `sales/cancel-page` | today |
| C2 Cancel survives a crash | `sales/cancel-recovery` | after C1 |
| C3 Payment at checkout | `sales/payment-method` | after C2 **and Willy's W1** |

## C1 — Cancel page

**Already there, do not rebuild:** `SaleService.voidCashSale` cancels a sale, puts the stock back, writes the audit
record and refuses a second cancellation. `StaffPermissions` refuses cashiers. `SaleDetailsPanel` shows a
cancelled sale.

Build:
- A **Annuler la vente** button on the receipt page (`SaleDetailsPanel`), only for the owner
  (`AppContext.canManage()`) and only when the sale is not cancelled.
- A confirmation on the page, not a pop-up: receipt number, total, what returns to stock, and a **required reason**.
- `performedBy` is `AppContext.user().id()`. Any other ID is refused.
- Create the operation ID once, when the confirmation opens. Retry with the **same** ID.
- Afterwards the receipt shows *Annulée*, and the history keeps its filters and selection.

Done when tests show: a cashier has no button; an empty reason is refused; stock returns exactly once after a
double click; an archived product comes back on sale; a sale already cancelled in another window gives a clear message.

**Tell Patrick when C1 is merged. He is waiting to add the print button.**

## C2 — Cancel survives a crash

If the computer stops between "saved" and "answer shown", the owner must not wonder.
- Before calling the service, save the request to a file in the data folder: operation ID, sale ID, reason, person.
  Copy the pattern of `PendingCheckoutStore`. Write the file first, then the database, then remove the file.
- On next opening, the owner sees the unfinished cancellation and can retry it. Never retry automatically.
- If someone else signed in meanwhile, only the original owner's request may be sent, unchanged.
- Backups must know the new file. Read [RECOVERY_EVIDENCE.md](../desktop/RECOVERY_EVIDENCE.md) and extend it.

## C3 — Payment at checkout (relay from Willy)

Wait for "W1 is merged". Willy's `SaleService.makeSale(..., Payment payment)` then exists.
- On the confirm step, choose **Espèces**, **Mobile Money** (reference required) or **Crédit** (customer required).
- `PendingCheckout` saves the choice, so a crash and retry sends the same payment. Old files without it mean cash.
- History and receipt show the payment method. Cash stays the default and takes no extra click.

## You must be able to explain

Practise until you can answer without opening your AI:
1. What happens, in order, when the cashier clicks *Encaisser*? (`SalesPanel` → `Checkout` → `SaleService` → `SqliteSaleRepository`)
2. The power goes out one second after the click. Is the sale saved? Could it be saved twice?
3. Why do we not delete a cancelled sale?
4. What does `BEGIN IMMEDIATE` protect?
5. Why is the operation ID created before the save and not after?

The answers are in [the study guide](../defense/STUDY_GUIDE.md).
