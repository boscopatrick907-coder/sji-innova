# Patrick: receipts, installer and the final demo

## My tasks

Do them in this order. Change `[ ]` to `[x]` when one is merged or done. Details are below.

- [ ] **Today:** give Jean Pascal access to the GitHub project
- [ ] **Today:** write the defense date in [README.md](README.md)
- [x] **P2** Windows installer: see [how to get it](../desktop/INSTALLER.md). Still to do by hand: try it on two laptops
- [ ] **P1** Receipt layout *(wait for Jean Pascal's J3)*
- [ ] **P3** Print button and shop name *(wait for Charles's C1 and Willy's W1)*
- [ ] **P4** Freeze, final test and rehearsals, with everyone

Updated 26 December 2026. Read [the team plan](README.md) first.

**Your track in one sentence:** Cella prints a receipt, installs like a normal Windows program, and the demo works
every time.

| Shard | Branch | Starts |
| --- | --- | --- |
| P2 Windows installer | `release/windows-installer` | today, **first** |
| P1 Receipt layout | `receipts/layout` | after **Jean Pascal's J3** |
| P3 Print button and shop name | `receipts/print` | after **Charles's C1** and **Willy's W1** |
| P4 Freeze, test, rehearse | `main` | after everyone's Leg 3 |

You also give Jean Pascal access to the repository today, merge pull requests, keep the handoffs moving and write the defense date in the team plan.

## P1 — Receipt layout

- Jean Pascal's `ReceiptText` (J3) gives the lines of text. Your class in the same package,
  `cm.sji.innova.desktop.receipt`, draws them as a `Printable`.
- Two widths: 80 mm till paper and A4. Shop name, receipt number, date and time, lines, total, payment, *Merci*.
- Use only saved values, never today's catalogue price. No buying price. A cancelled sale prints **ANNULÉE** clearly.
- Test by drawing it into an image: long names, 30 lines on several pages, large amounts, French accents.
- Do not touch `SaleDetailsPanel` yet: Charles is working there.

## P2 — Windows installer

- `jpackage` ships with JDK 21 and must run on Windows. Start with `--type app-image`: a folder with `Cella.exe` and
  its own Java. Zip it. **That zip is already enough for the defense.**
- Then try `--type exe` (it also needs the WiX tool). Name, icon, version, desktop shortcut.
- Add it to GitHub Actions on `windows-latest`, started by hand, so the file can be downloaded.
- Check on a PC **without Java**: install, open, sell, close, reopen, uninstall. The shop's data must stay.

## P3 — Print button and shop name (relay from Charles)

- **Imprimer** on the receipt page and after a saved sale, using the normal Windows print dialog.
  "Microsoft Print to PDF" gives a PDF, so no printer is needed for the demo.
- Shop name and phone in Settings, owner only. Use schema **13**, after Willy's 12.
- A printing error must never look like a failed sale: the sale is already saved.

## P4 — Freeze, test, rehearse (everyone)

- [ ] No new features. Tag the version: `git tag v1.0-defense`.
- [ ] Install it on the demo laptop **and** a second laptop. Same version, same demo shop.
- [ ] Jean Pascal repeats [his Windows test](JEAN_PASCAL.md) on the final version.
- [ ] Do [the USB checklist](../desktop/USB_CHECKLIST.md) once on real Windows, with a disposable shop.
- [ ] Prepare a demo shop: Jean Pascal's 15 products, with photos added, a week of sales, 3 customers with debts.
- [ ] Back up the demo shop to a USB key, so you can reset between rehearsals.
- [ ] Update the slides: edit `docs/defense/presentation.html`, open it in Chrome or Edge, print to PDF with background
      graphics on. Move finished work from slide 11 to slide 4 and update the test count.
- [ ] Record a 3-minute video of the demo, in case the laptop fails.
- [ ] Rehearse five times with a timer. In two of them, someone interrupts with questions.
- [ ] Ask one real shop owner to try it. One true sentence from them is stronger than any slide.

## Questions only you can answer

- The defense date, how long you have, and in which language.
- Are AI tools allowed, and must you declare them? Ask the organisers now. Our answer is in the study guide: be open.
- Interviews: Jean Pascal does one (J4). Can you, Charles and Willy each do one more? The jury will ask.

## You must be able to explain

1. Why offline first, and why a desktop program and not a website?
2. What are the two modules, `core` and `desktop`, and why separate them?
3. Why SQLite and not MySQL on the shop's computer?
4. What is not built yet, and why did you choose this order?
5. What exactly did AI do, and how do you know the code is correct?

The answers are in [the study guide](../defense/STUDY_GUIDE.md).
