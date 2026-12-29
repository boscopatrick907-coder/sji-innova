# Sign-in and staff

Every time a shop opens, Cella asks who is there. The first time, the owner creates their account; records
already in the shop do not change.

| | Owner | Cashier |
| --- | --- | --- |
| Sell, see sales history and dashboard | yes | yes |
| See products and stock, receive deliveries | yes | yes |
| See buying prices | yes | no |
| Add, edit, archive or import products; change photos | yes | no |
| Correct stock, change minimums | yes | no |
| Cancel a sale | yes, from its receipt | no |
| Suppliers and purchases | yes | no |
| Backups, restore, staff | yes | no |

A cashier may change a price inside the basket, because bargaining is normal. The receipt keeps the price charged.

## How it is enforced

- `StaffPermissions` (core) wraps the product, stock and sale repositories for the signed-in person. A refused
  action throws `PermissionDeniedException` and saves nothing, even if a screen offers it by mistake. A
  cashier's product list arrives without buying prices.
- CSV import, photos and backups are only hidden from cashiers by their screens (`AppContext.canManage()`).
- `AppContextLoader.signedIn` builds the services for one person. New sales (`sale_events.performed_by`) and
  new receipts and corrections (`stock_movements.performed_by`) name them. Older rows stay empty.
- **Changer / Switch user** is refused while a basket is filled or something is being saved.

## PINs

- 4 to 8 digits; runs such as 1111 or 1234 are refused. Only a salted PBKDF2 fingerprint is stored.
- After 5 wrong PINs the person waits 1 minute, then 2, 4, 8, up to 15. Restarting does not reset this.
- The owner's recovery code is shown once. Using it gives a new PIN and a new code. The owner can also get a
  new code from Staff. Without PIN and code, nobody can open the shop as owner.
- People are disabled, never deleted, because old sales name them.

## Limits

- A PIN controls what people do inside Cella. It does not encrypt the shop folder: someone with full access to
  the computer can copy the database.
- A shop without an owner lets the first person create that account. Do this before handing over the computer.
- A cancellation the owner left unfinished waits for them, and blocks nothing at the till ([C2](SALES_SCREEN.md)).
- A stock correction the owner left unfinished blocks deliveries until the owner signs in and finishes it.
- Schema 11: older Cella versions refuse the shop and its new backups. Make a backup before updating.
