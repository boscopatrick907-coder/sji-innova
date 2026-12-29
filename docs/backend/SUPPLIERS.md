# Suppliers and purchases

The owner keeps a list of suppliers and records what was bought from each one. Saving a purchase adds its products to
the stock at once. Cashiers do not see any of it, because it shows buying prices; they still receive a simple delivery
on the Stock page.

| Part | Where |
| --- | --- |
| Tables (schema 13): `suppliers`, `purchases`, `purchase_items` | `SupplierMigration` |
| Rules and storage | `core/supplier`, `SqliteSupplierRepository`, `StaffPermissions.suppliers` |
| Page | `SuppliersPanel`, `PurchaseForm` |
| Tests | `SupplierPurchaseTest`, `SuppliersPanelTest` |

- **All or nothing.** The purchase, its stock movements and the new stock are one transaction. One refused product
  cancels everything.
- **Trying again is safe.** The form keeps one operation ID until the purchase is saved, so the stock is never added twice.
- **Each line points to its stock movement.** The movement's reason is the supplier and the invoice number.
- **Saved purchases never change:** the product's name, unit and price stay as they were that day.
- Money is whole FCFA, quantities are thousandths, and each line is rounded to the nearest franc.

**Not done:** orders sent before the delivery, what the shop owes a supplier, cancelling a purchase (correct the stock
instead), archiving a supplier. A purchase does not change the buying price saved on the product.

**Before updating:** an older Cella refuses a shop opened with schema 13. Make a backup first.
