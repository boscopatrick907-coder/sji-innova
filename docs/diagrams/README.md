# Cella UML and database diagrams

Snapshot: `main`, 31 December 2026, database version 13. They were read from the code and from a real shop's database. The slides use a shorter version of 01, 02, 03, 06
and 07.

| Diagram | What it explains |
| --- | --- |
| [Architecture](01-architecture.md) | The modules `desktop`, `core` and `mysql`, and where the data is |
| [Use cases](02-use-cases.md) | What the cashier and the owner can do |
| [Domain classes](03-domain-classes.md) | The main objects: sale, payment, customer, product, purchase |
| [Services and repositories](04-services-repositories.md) | Which class calls which, and where rights are checked |
| [Sequence: receive stock](05-stock-sequence.md) | How a delivery changes the stock |
| [Sequence: a sale](06-sale-sequence.md) | From the button to the disk, and after a power cut |
| [Database](07-database-current.md) | The 20 tables and their links |
| [October idea for a bigger database](08-database-target.md) | History only. It was not built |

## Read the notation

- **Class diagram:** a filled diamond is "made of", a hollow triangle is "a kind of", a dashed arrow is "uses".
- **Sequence diagram:** read from top to bottom. `alt` shows different endings, and `loop` repeats.
- **Database diagram:** `PK` is the primary key, `FK` a link to another table, and the crow's foot means "many".

## Change one

GitHub draws the Mermaid diagrams in the pages. Change the page **and** its file in `sources/`, then make the image again:

```sh
npx -p @mermaid-js/mermaid-cli mmdc -i docs/diagrams/sources/07-database-current.mmd -o docs/diagrams/images/07-database-current.svg -b white
```

The use-case image is an SVG file, edited directly.
