# Team plan: from logins to the defense

Updated 27 December 2026. Four people, four tracks, one relay. This replaces all earlier assignments.

| Person | Track | Brief | Defends |
| --- | --- | --- | --- |
| Patrick | Receipt printing, Windows installer, final demo | [PATRICK.md](PATRICK.md) | Architecture, choices, what comes next |
| Charles (Takou) | Cancel a sale, then choose the payment method | [CHARLES.md](CHARLES.md) | How a sale is saved, crashes, cancellation |
| Willy | Customers, credit and Mobile Money | [WILLY.md](WILLY.md) | Database, stock, debts, permissions |
| Jean Pascal | Receipt text, sales export for Excel | [JEAN_PASCAL.md](JEAN_PASCAL.md) | The problem, testing, runs the demo |

Everyone also reads [the defense study guide](../defense/STUDY_GUIDE.md). Emmanuel's files
describe earlier work; Patrick decides whether to add a fifth track.

## How it works: shards and relay

A **shard** is one small piece of work: one branch, one pull request, one owner. A **relay handoff** is where a
shard cannot start until another person's shard is merged. Everything else runs in parallel.

```text
            Leg 1 (start today)       Leg 2                       Leg 3                    Leg 4 (together)
Charles     C1 cancel page ─────────► C2 cancel survives crash ─► C3 payment at checkout ─┐
                  │                                                 ▲                      │
                  └──────────────► (P3 needs C1)                    │                      ├─► freeze, test,
Willy       W1 credit in core ──────► W2 customers page ──► W3 repayments ► W4 totals ─────┤   rehearse
                  └─────────────────────────────────────────────────┘ (C3 needs W1)        │
Patrick     P2 Windows installer ───► P1 receipt layout ──────────► P3 print button ───────┤
                                      ▲ (P1 needs J1)                                      │
J. Pascal   J1 receipt text ────────► J2 file for Excel ──────────► J3 export button ──────┘
```

| Handoff | Waits for | Why |
| --- | --- | --- |
| C3 | W1 merged | The checkout needs Willy's `Payment` type |
| P3 | C1 and W1 merged | C1 changes the same page; W1 takes database version 12 before Patrick takes the next one |
| P1 | J1 merged | Patrick draws the lines that `ReceiptText` returns |
| W3 | W2 merged | Repayments live on the customer page |
| W4 | C3 merged | Totals need real credit sales to check |
| Leg 4 | C1–C3, W1–W4, P1–P3, J1–J3 | Only fixes after this |

**When you finish a shard:** merge it, then tell the next person in the group chat: *"W1 is merged. C3 can start."*
If a handoff is late by more than two days, tell Patrick. Do not build on someone's unmerged branch.

**Fair for everyone:** each person makes their own commits from their own account and explains their own work. If
J1 is not merged one week before the freeze, Patrick helps Jean Pascal finish it together, on one screen. Nobody does
another person's shard in their name.

## Time

The defense date is not written down yet. Patrick fills it in here: **Defense: ____**. Then count back:

- **Last 5 days:** no new code. Fixes, rehearsal and slides only.
- **Week before that:** Leg 3.
- **Everything earlier:** Legs 1 and 2.

If time runs out, cut in this order: W4, C2's restart recovery, the installer (use the zip), Mobile Money. Never cut
C1, W1–W3 or rehearsal. A smaller demo that works beats a larger one that fails.

## Shared rules

1. Start every shard from the latest `main` on a new branch. Never force-push, never work on `main`.
2. **Database versions are reserved.** Credit is **12** and suppliers are **13**. Patrick takes **14** (shop name).
   Nobody else changes the database. If yours is ready first, wait or agree to swap.
3. Files several people touch: `messages_fr.properties`, `messages_en.properties`, `ShellPanel.java`. Add your
   lines in one block at the end, and pull `main` before you push.
4. Money is whole FCFA (`long`). Quantities are thousandths (`long`). Never `double`.
5. Sales, movements and payments are only added, never edited or deleted.
6. Database work never runs on the Swing event thread. Use `SwingWorker`.
7. Rules go in `core`, not only in a button. Extend `StaffPermissions` for each new action.
8. A shard is done when `clean verify` passes, Windows and Linux checks are green, both languages are filled in,
   and **you can explain it without your AI** (see your brief).

## Start your AI tool

Open the repository folder in your tool and paste this, changing the name and the shard:

> Read docs/team/README.md, docs/team/CONTEXT.md and docs/team/CHARLES.md. We are doing shard C1 only.
> Look at the real code before changing it. First explain your plan in simple words and wait for my OK.
> Work in small steps with tests. At the end, show what you tested, what you did not, and quiz me with
> 5 questions about the code. Do not push or merge until I ask.

## Commands

You need Git and JDK 21 (`java -version` and `javac -version` both show 21). In your existing folder:

```sh
git status                          # unfinished work? commit it first
git switch main
git pull --ff-only origin main
git switch -c sales/cancel-page     # the branch name in your brief
```

Build and test, then run with a throw-away shop:

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress clean verify
java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --data-dir ./data/test-shop
```

On Linux or macOS use `./mvnw`. Never test on a real shop's folder.
