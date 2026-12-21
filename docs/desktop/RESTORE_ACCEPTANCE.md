# Backup and restore acceptance (OFF-03d)

The roadmap accepts OFF-03 when Cella can "back up a shop with photos and transactions, restore into an
isolated installation, and match products, sale totals, balances, photos and recovery behavior.
Corrupt/incompatible backups must leave existing data intact." `CHARLES.md` adds evidence and device
identity, the archive, interrupted-restore, saved-request and two-process tests on Windows and Linux,
and checks by hand with a real USB key.

This file collects that evidence, in four parts:

| Part | What | Status |
| --- | --- | --- |
| d1 | The full comparison, automated: `RestoreAcceptanceTest` | #62 |
| **d2** | A full disk while writing a backup and while preparing a restore: `FullDiskTest` | This PR |
| d3 | Checks by hand with a real USB key and the real windows | Later |
| d4 | Every acceptance item mapped to its tests, CI runs and hand checks | Last |

## The full comparison (OFF-03d1)

`desktop/src/test/java/cm/sji/innova/desktop/backup/RestoreAcceptanceTest.java` uses a real shop in a
disposable folder, joined to it as a running Cella. It changes no production code.

### The shop

Patrick's example, with every unit tracked separately:

| Product | Unit | Price | Threshold | In | Out |
| --- | --- | --- | --- | --- | --- |
| Riz › Basmati 5 kg (photo) | bag | 4 500 | 10 bags | 40 delivered | 3 sold (REC-1); 2 sold (REC-3), then back when REC-3 is cancelled |
| Riz › Basmati 25 kg (photo) | bag | 21 000 | 3 bags | 12 delivered | 1 torn (counted correction "Sac déchiré"); 1 sold (REC-2) |
| Riz › Riz local en vrac | kg | 600 | 50 kg | 50 kg delivered | 2.5 kg sold (REC-1) |
| Huile 1 L | litre | 1 200 | none | 20 L delivered; 1 L by another computer | 2 L sold (REC-2) |

- **Receipts:** REC-1 and REC-2 paid; REC-3 cancelled ("Erreur de caisse").
- **Set-aside file:** the 1 L delivery from another computer was recorded, but its request file was set
  aside. The shop decided it is "already recorded", so the backup is allowed and carries the file with
  its decision.

### The figures, worked out by hand

The test checks them in the shop that was backed up **and** in the restored one:

| Figure | By hand | Value |
| --- | --- | --- |
| Basmati 5 kg | 40 − 3 − 2 + 2 | **37 bags** |
| Basmati 25 kg | 12 − 1 − 1 | **10 bags** |
| Loose rice | 50 − 2.5 | **47.5 kg**, at or under its 50 kg threshold: the only low item |
| Oil | 20 + 1 − 2 | **19 L** |
| REC-1 | 3 × 4 500 + 2.5 × 600 | **15 000 FCFA**, paid |
| REC-2 | 21 000 + 2 × 1 200 | **23 400 FCFA**, paid |
| REC-3 | 2 × 4 500 | **9 000 FCFA**, cancelled |
| Paid in all | 15 000 + 23 400 | **38 400 FCFA** |
| Stock movements | 5 deliveries + 1 correction + 5 sale lines + 1 cancelled line | **12** |

### The three tests

| Test | Checks |
| --- | --- |
| `restoredOnAnotherComputerTheShopMatchesFieldByFieldAndTheHandWorkedFiguresAndWorkGoesOn` | **An isolated installation:** a new data folder with its own empty shop and device ID. Settings' summary before the restore: another shop, 4 products, 3 receipts, 12 movements, 2 photos with their thumbnails. After the restart, read through Cella's own services, every field must be equal to the shop that was backed up: products, the Riz family, balances and thresholds, every movement with the computer that made it, receipts with their lines, totals and cancellation, audit records, photo records, and every photo and thumbnail, byte for byte. The hand-worked figures hold. **Identity:** the shop ID comes from the backup; the computer keeps its own device ID. **Recovery:** the set-aside file comes back inactive, with its decision, and nothing waits for a decision. No saved request comes back, and neither does the other computer's last-backup record. The empty shop that was there is kept aside with a pre-restore backup. **Work goes on:** a sale and a delivery on the new computer, then its own backup, which names the shop and the new computer |
| `aDamagedTruncatedNewerOrForeignFileLeavesTheOtherInstallationExactlyAsItWas` | Another installation with its own shop. A backup with one byte changed, one cut in half, one from a newer Cella, and a file that is not a backup are each refused. Nothing is scheduled, the next start does nothing, and **every file of that installation is unchanged, byte for byte**, and so is its shop |
| `restoredOnTheSameComputerTheShopGoesBackToTheBackupAndLaterSalesStayWithTheOldShop` | After the backup, another sale (REC-9) and a delivery. A restore on the same computer brings the shop back exactly as it was backed up, keeps the device ID, and does not contain REC-9. REC-9 is kept with the old shop, set aside in `restore/<id>/old/`: restore returns records to the backup's date and never pretends to recover later sales |

The restore runs the way Cella runs it: Settings prepares and schedules it (`RestorePreparation`), then
`RestoreInstaller.atStart()` runs at the next start, before the shop is opened. The real start-up path,
`DesktopApplication.openShop`, is already covered by `RestoreInstallerTest`.

### Rules broken on purpose

Each rule of the production code below was broken alone, and `RestoreAcceptanceTest` caught it:

- the device ID moves with the shop (caught on the new computer and on the same one);
- the photos are not restored;
- the set-aside files are not restored;
- the decisions are left out of the backup;
- a refused file leaves its copy behind;
- the shop ID is not restored;
- a backup from a newer Cella is let through by the archive check.

The test caught the first 6. The seventh is still refused by the restore's upgrade step, so the
installation stays unchanged, which is what this test checks; `BackupArchiveTest.aBackupFromANewerCellaIsRefused`
catches that rule itself.

## A full disk (OFF-03d2)

A backup writes a ZIP on the key, then checks it there. Preparing a restore copies the chosen backup into
the data folder, then unpacks it. Each of these big writes can meet a full disk or USB key.

**Fixed here:** `BackupArchive` used to report every failure while reading a backup as "the backup cannot be
used". So a disk that filled up while a restore was being prepared made Settings say **"This file is not a
Cella backup that can be used"**, and while checking a new backup on the key, "The backup did not pass its
check". Now a failure to write the copy is thrown as it is. Settings then says "Could not finish." followed
by the system's own words, for example "There is not enough space on the disk". The backup itself is not
blamed.

**How it is tested:** a small hook, `Writing`, opens the files that a backup or a restore writes. It is
package-private, and the real one is `Files.newOutputStream`. `FullDiskTest` gives it a fake disk with a few
bytes left, shared by every file it opens. A write that does not fit writes what fits, then fails with
Windows' words, as a real full disk does.

| Test | Checks |
| --- | --- |
| `aFullKeyWhileWritingTheBackupLeavesNothingBehindAndKeepsTheLastBackupRecord` | After a good backup, the next one meets a full key while writing its ZIP: the disk's own failure, no new backup, no part file, no work folder, the last-backup record still names the earlier backup, the shop unchanged. With room again, a sale and a backup work |
| `aFullKeyWhileCheckingTheBackupItWroteIsNotTakenForAFailedCheck` | Room for the ZIP, not for the copy it checks: the disk's own failure, not "failed its check"; nothing left on the key; the record unchanged |
| `aFullDiskWhileCopyingTheChosenBackupLeavesNothingAndChangesNothing` | The copy of the chosen backup fails: the disk's own failure; nothing scheduled; nothing left in `restore/`; every other file of the shop unchanged, byte for byte |
| `aFullDiskWhileUnpackingIsNotTakenForADamagedBackupAndLeavesNothing` | Room for the copy, not for what it holds: the disk's own failure, **not "not a Cella backup"**; nothing left; the shop unchanged. With room again, the same backup is prepared |

**Rules broken on purpose,** each alone; `FullDiskTest` caught every one:

- a full disk while unpacking is called a bad backup;
- a failed write of the copy is not told apart from a bad backup;
- the ZIP is not written through the hook;
- the ZIP's check is not written through the hook;
- a failed backup leaves its part file;
- a failed backup leaves its work folder;
- a failed preparation leaves its copy;
- the chosen file is not copied through the hook;
- the backup is not unpacked through the hook.

**Not simulated:** SQLite's own copy of the database (`VACUUM INTO`) on the key writes outside Java's
streams. If the key fills up there, SQLite reports an error and the backup stops the way any failure does:
its work folder is removed, nothing gets a backup's final name, and no success is recorded. The kill drill
in `BackupServiceTest` shows that even a Cella killed at that moment leaves no finished backup and no
success record. The real check is by hand with a nearly full USB key (d3).

## Already covered by earlier PRs

These run in CI on Windows and Linux with every build. d4 will map each one to the acceptance items.

- **Archives:** `BackupArchiveTest` (changed bytes, unlisted or missing entries, unsafe names, newer
  Cella, mismatched database, damaged manifest).
- **Preparing a restore:** `RestorePreparationTest` (bad files leave nothing, the chosen file read once,
  older backups upgraded in the copy only, a failed upgrade, scheduling, cancelling).
- **Interrupted restore:** `RestoreInstallerTest` (a real Cella killed after every step, a restore put
  back again after a second kill, a crash before the shop's identity is read, another open Cella).
- **Saved requests and two Cellas:** `BackupServiceTest` and `DataFolderCoordinatorTest`.
- **An unavailable USB key:** `SettingsPanelTest` (Patrick's review of #59).

## Not covered yet

- The real USB key and the real windows (d3), and the complete mapping (d4).
- A full disk during SQLite's own copy of the database is checked by hand only (d3).
- A real power cut: a forced file sync before each rename is not proof of power-loss durability.
