# UML sequence: a sale

**Scope:** One sale, from the button to the disk. Snapshot: `main`, 31 December 2026, database version 13.

```mermaid
sequenceDiagram
    actor Cashier
    participant Panel as SalesPanel
    participant Checkout
    participant Service as SaleService
    participant Rights as StaffPermissions
    participant Repo as SqliteSaleRepository
    participant DB as SQLite
    Cashier->>Panel: Confirm the payment
    Panel->>Checkout: Send the sale, with a new ID
    Checkout->>Checkout: Keep the request in pending-checkout.txt
    Checkout->>Service: makeSale(id, items, payment)
    Service->>Service: Read prices, round each line, add the total
    Service->>Rights: recordSale(sale, request)
    Rights->>Repo: Same shop, so continue
    Repo->>DB: BEGIN IMMEDIATE
    Repo->>DB: Is this sale ID already saved?
    alt Same ID and same details
        Repo->>DB: COMMIT
        Repo-->>Checkout: The saved sale, replayed = true
    else New sale
        loop Each product
            Repo->>DB: Read unit, reference and stock
            Repo->>DB: INSERT stock movement, UPDATE stock
        end
        Repo->>DB: INSERT sale, lines, payment and event
        Repo->>DB: COMMIT
        Repo-->>Checkout: The saved sale, replayed = false
    else Not enough stock, or an error
        Repo->>DB: ROLLBACK
        Repo-->>Checkout: Error, nothing is saved
    end
    Checkout->>Checkout: Delete the file when the answer is certain
    Panel-->>Cashier: Receipt number, or the reason of the refusal
```

- **Power cut before `COMMIT`:** SQLite removes the unfinished work. The small file is still there, and Cella offers to try
  again with the **same** ID.
- **Power cut after `COMMIT`:** the sale is there. The same ID finds it, so it is not counted twice.
- The same ID with other details is refused.
- A line is rounded to the nearest franc: 1.5 kg at 333 FCFA is 500 FCFA.

[SVG image](images/06-sale-sequence.svg) · [Editable Mermaid source](sources/06-sale-sequence.mmd) · [Diagram index](README.md)
