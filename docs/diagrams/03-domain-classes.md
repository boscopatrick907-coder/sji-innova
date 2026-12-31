# UML domain class diagram

**Scope:** The main Java records, with selected fields. Snapshot: `main`, 31 December 2026, database version 13.

```mermaid
classDiagram
    direction LR
    class SaleState {
        <<record>>
        SaleStatus status
        voided() boolean
    }
    class Sale {
        <<record>>
        UUID id
        UUID shopId
        String receiptNumber
        UUID deviceId
        PaymentMethod paymentMethod
        long totalAmount
        Instant createdAt
    }
    class SaleItem {
        <<record>>
        String productReference
        String productName
        String unit
        long quantityMilli
        long unitPrice
        long subtotal
    }
    class SaleEvent {
        <<record>>
        Type type
        UUID performedBy
        String reason
        Instant createdAt
    }
    class Payment {
        <<interface>>
        method() PaymentMethod
    }
    class Cash
    class Momo {
        String reference
    }
    class Credit {
        UUID customerId
    }
    class Customer {
        <<record>>
        UUID id
        String name
        String phone
    }
    class DebtPayment {
        <<record>>
        UUID customerId
        long amount
        PaymentMethod method
        String momoReference
    }
    class Product {
        <<record>>
        UUID id
        String reference
        String name
        long unitPrice
        Long costPrice
        String unit
    }
    class StockMovement {
        <<record>>
        UUID productId
        Type type
        long quantityMilli
        String reason
    }
    class Supplier {
        <<record>>
        UUID id
        String name
        String phone
    }
    class Purchase {
        <<record>>
        UUID supplierId
        String reference
        long total
    }
    class PurchaseItem {
        <<record>>
        UUID productId
        long quantityMilli
        long unitCost
        long subtotal
    }
    class StaffMember {
        <<record>>
        String name
        Role role
        boolean active
    }
    SaleState *-- "1" Sale
    SaleState *-- "1..*" SaleEvent
    Sale *-- "1..*" SaleItem
    Sale --> "1" Payment : paid by
    Payment <|.. Cash
    Payment <|.. Momo
    Payment <|.. Credit
    Credit ..> Customer : customerId
    DebtPayment ..> Customer : customerId
    SaleItem ..> Product : productId
    StockMovement ..> Product : productId
    Purchase *-- "1..*" PurchaseItem
    Purchase ..> Supplier : supplierId
    PurchaseItem ..> Product : productId
    SaleEvent ..> StaffMember : performedBy
```

- A filled diamond means "is made of": a sale has at least one line. A hollow triangle means "is a kind of": cash, Mobile
  Money and credit are three kinds of `Payment`.
- A dashed arrow means "keeps the ID of". `SaleItem` also copies the product's name and price, so an old sale stays
  correct when the product changes.
- "Paid by" is stored in its own table, `sale_payments`, and read with `SaleService.getPayment`. It is not a field of `Sale`.
- `PurchaseItem` is `Purchase.Item` in the code.
- Money is whole FCFA. `quantityMilli` is thousandths: 1.5 kg is 1500.

[SVG image](images/03-domain-classes.svg) · [Editable Mermaid source](sources/03-domain-classes.mmd) · [Diagram index](README.md)
