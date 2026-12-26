# Willy: customers, credit and Mobile Money

## My tasks

Do them in this order. Change `[ ]` to `[x]` when one is merged or done. Details are below.

- [ ] **W1** Customer credit in the core — start now, **urgent: Charles is waiting**
- [ ] **W2** Customers page
- [ ] **W3** Repayments
- [ ] **W4** Dashboard totals *(wait for Charles's C3)*
- [ ] **P4** Final test and rehearsals, with everyone
- [ ] Prepare slides 6 and 9

Updated 26 December 2026. Read [the team plan](README.md) first. Your stock work is merged; thank you. This brief
replaces the earlier ones, which stay in Git history.

**Your track in one sentence:** Cella knows who owes the shop money, how much, and what they have paid back.
This is the feature that makes Cella different, so it is the most important track.

| Shard | Branch | Starts |
| --- | --- | --- |
| W1 Credit in core | `core/customer-credit` | today, **first priority** |
| W2 Customers page | `desktop/customers` | after W1 |
| W3 Repayments | `desktop/repayments` | after W2 |
| W4 Honest totals | `desktop/credit-totals` | after W3 **and Charles's C3** |

## W1 — Credit in core (Charles is waiting for this)

No screens. Keep the pull request small so Charles can start.

**Database, schema 12.** Copy the shape of `StaffMigration`. `sales.payment_method` already accepts `cash`, `momo`
and `credit`.
- `customers`: id, shop_id, name, phone (optional), created_at, updated_at, version.
- `sale_payments`: sale_id (primary key), shop_id, customer_id (credit only), momo_reference (Mobile Money only).
- `debt_payments`: id, shop_id, customer_id, amount (above 0), method, momo_reference, device_id, performed_by, created_at.
- The last two get triggers that refuse UPDATE and DELETE, like `sales`.

**Services** in a new package `cm.sji.innova.core.customer`:
- `CustomerService`: create, edit, list, balance, history.
- `SaleService.makeSale(saleId, shopId, deviceId, receiptNumber, items, Payment payment)`. `Payment` is
  `Cash`, `Momo(reference)` or `Credit(customerId)`. `makeCashSale` stays and calls it, so nothing else breaks.
- `recordRepayment(...)` with an operation ID, so a retry is not counted twice.

**Rules, already decided:**
- Debt = credit sales that are not cancelled − repayments. Calculate it; never store it.
- A repayment above the debt is refused.
- The sale, its stock and its payment are saved in **one transaction**.
- Mobile Money needs a reference. Cella records it; it does not check it with the operator. Say so in the demo.
- Extend `voidSale` to credit and Mobile Money. Cancelling a credit sale removes its debt. If the customer has
  already paid back so much that the debt would go below zero, refuse with a clear message.
- Cashiers may add customers, sell on credit and record repayments. Only the owner edits a customer. Put this in
  `StaffPermissions`, including every new repository method.

Two old tests build an "older" database from a current one (`ProductArchiveTest`, `RestorePreparationTest`). They will
fail with "table already exists". Drop your new tables in their setup, as they already do for `staff`.

**Then post: "W1 is merged. C3 can start."**

## W2 — Customers page

- A **Clients** entry in the sidebar: search by name or phone, debt for each, highest debt first, total owed.
- Open a customer to see credit sales and repayments, newest first. Add and edit forms.
- Check 960×600: the owner's sidebar will have seven entries. All must stay visible.

## W3 — Repayments

- On the customer page: amount, cash or Mobile Money, then a confirmation showing the debt before and after.
- Reuse the same operation ID when retrying. Follow how `StockPanel` keeps an unfinished receipt.

## W4 — Honest totals

- The dashboard says *Ventes encaissées*. A credit sale is not money received. Show **received** (cash, Mobile Money
  and repayments) apart from **sold on credit**. Change `DashboardSummary` and its tests.

## You must be able to explain

1. Why is money a whole number and never a decimal number (`double`)?
2. Why is 1.5 kg stored as 1500?
3. Why do we calculate the debt instead of storing it in a column?
4. What is a migration? What happens to an old shop when Cella is updated?
5. How does Cella stop a cashier seeing a buying price, even if a screen has a bug?

The answers are in [the study guide](../defense/STUDY_GUIDE.md).
