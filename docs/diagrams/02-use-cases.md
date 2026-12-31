# UML use-case diagram

**Scope:** what the cashier and the owner do in Cella. Snapshot: `main`, 31 December 2026, database version 13.

![Cella use cases](images/02-use-cases.svg)

A person is an actor, and an oval is a goal. The hollow arrow from the owner to the cashier means that the owner can do
everything the cashier does. A dashed `include` arrow means "always does this too": a sale always updates the stock.

Everyone signs in with a PIN first. The rights are checked in `StaffPermissions`: see [SIGN_IN.md](../desktop/SIGN_IN.md).

[SVG image](images/02-use-cases.svg), also on slide 5 of [the presentation](../defense/presentation.html) · [Diagram index](README.md)
