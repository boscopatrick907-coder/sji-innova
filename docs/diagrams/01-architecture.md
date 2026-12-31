# Application architecture

**Scope:** The three modules and where the data is. Snapshot: `main`, 31 December 2026, database version 13.

```mermaid
flowchart LR
    subgraph PC["The shop's computer, without internet"]
        UI["desktop<br/>Swing and FlatLaf screens"]
        SV["core: services<br/>products, stock, sales,<br/>customers, suppliers"]
        PM["core: StaffPermissions<br/>owner or cashier"]
        RP["core: Sqlite repositories<br/>the only SQL"]
        DB[("SQLite<br/>cella.db, version 13")]
        CP["mysql<br/>copy program, run by hand"]
        UI --> SV --> PM --> RP --> DB
        DB -. "read-only" .-> CP
    end
    MY[("MySQL 8<br/>copy for reports")]
    CP --> MY
```

A screen never talks to the database. It asks a service, `StaffPermissions` checks the person, and a repository runs the
SQL. Everything on the left works without internet.

The `mysql` program is separate. It copies the shop when someone runs it, and nothing comes back: see
[MYSQL.md](../backend/MYSQL.md). An online part, a phone page and a WhatsApp assistant are ideas for later, not code.

[SVG image](images/01-architecture.svg) · [Editable Mermaid source](sources/01-architecture.mmd) · [Diagram index](README.md)
