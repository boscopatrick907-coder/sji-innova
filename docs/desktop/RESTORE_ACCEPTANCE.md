# Backup and restore acceptance (OFF-03d)

The roadmap accepts OFF-03 when Cella can "back up a shop with photos and transactions, restore into an
isolated installation, and match products, sale totals, balances, photos and recovery behavior.
Corrupt/incompatible backups must leave existing data intact." `CHARLES.md` adds evidence and device
identity, the archive, interrupted-restore, saved-request and two-process tests on Windows and Linux,
and checks by hand with a real USB key.

This page collects that evidence, in four parts:

| Part | What | Status |
| --- | --- | --- |
| d1 | The full comparison, automated: `RestoreAcceptanceTest` | #62 |
| d2 | A full disk while writing a backup and while preparing a restore: `FullDiskTest` | #63 |
| d3 | Checks by hand in the real windows | Without a USB key: done, three small problems fixed in #64. **With a USB key: not done yet** |
| **d4** | Every requirement matched to its proof | This PR |

A box in the roadmap means accepted work. This page gives the evidence; Patrick decides what is accepted.

## The result

- **Proven by automated tests, on Windows and Linux in CI:** a shop with photos, stock, sales and a cancellation
  is backed up and restored into another installation, and everything matches. Damaged, cut or newer backups
  change nothing. A Cella killed at any step of a restore comes back as the whole old shop or the whole new one.
- **Checked by hand in the real app, on Windows 10:** a backup, a restore and a restart, in French and English.
- **Still open:** a real USB key ([USB_CHECKLIST.md](USB_CHECKLIST.md)), and the points under
  [Not covered](#not-covered).

## Every requirement and its proof

**Proven** means that an automated test or a check by hand shows it. **Partly** says what is missing. Test names
are `Class.test`. Each runs in the Windows and Linux builds of the PR that adds it; all of them run in one CI build
once the four PRs are merged.

### The roadmap's acceptance

| Requirement | Proof | Status |
| --- | --- | --- |
| Restore a shop with photos and transactions into an isolated installation, and match products, sale totals, balances, photos and recovery behavior | `RestoreAcceptanceTest.restoredOnAnotherComputerTheShopMatchesFieldByFieldAndTheHandWorkedFiguresAndWorkGoesOn` | Proven |
| Corrupt or incompatible backups leave existing data intact | `RestoreAcceptanceTest.aDamagedTruncatedNewerOrForeignFileLeavesTheOtherInstallationExactlyAsItWas`, `RestorePreparationTest.aFileThatIsNotAGoodBackupIsRefusedAndLeavesNothingBehind` | Proven |

### The roadmap's nine points for OFF-03

| # | Requirement | Proof | Status |
| --- | --- | --- | --- |
| 1 | Create and restore from Settings, with destination, progress, result and last backup time | `SettingsPanelTest.aBackupRunsOffTheSwingThreadWithEveryActionDisabledThenShowsItsResult`, `SettingsPanelTest.onTheShopsOwnServicesABackupIsMadeThenARestoreIsScheduledAndCancelled`, `SettingsRouteTest.theSettingsEntryOpensTheScreenOnTheShopsOwnBackupAndRestoreServices`; hand checks 1 to 3. Progress is a message, not a percentage | Proven |
| 2 | A versioned format with a consistent snapshot, photos, shop identity, manifest and checksums | `BackupServiceTest.aBackupHoldsTheSnapshotTheShopIdThePhotosAndTheDecidedEvidenceEachWithItsChecksum`, `BackupArchiveTest.aBackupFromANewerCellaIsRefused`; the format is in `BACKUP.md` | Proven |
| 3 | Unfinished requests: captured safely, or the backup is blocked with instructions | Blocked: `BackupServiceTest.noBackupWhileARequestIsSavedAndTheRequestIsNamed`, `BackupServiceTest.noBackupWhileASetAsideFileHasNoDecisionThenItWorksOnceDecided`, `BackupServiceTest.noBackupWhileAnOperationIsInProgressOrTheImportScreenIsOpen`, `SettingsPanelTest.aRefusedBackupSaysWhyInTheShopsWords` | Proven |
| 4 | Coordinate with every local writer; a supported SQLite snapshot | SQLite's `VACUUM INTO` while the folder is held: `BackupServiceTest.aBackupChangesNothingInTheShopAndNormalWorkGoesOnAfterwards`, `BackupServiceTest.aSaleCommittedJustBeforeACrashIsInTheNextBackup`, `DataFolderCoordinatorTest.productPhotoAndThresholdWritesWaitDuringMaintenanceAndGoOnAfterwards`, `DataFolderCoordinatorTest.maintenanceHoldsEveryOperationLeaseUntilItEnds` | Proven |
| 5 | Reminders, retention, and a USB or external destination | `BackupReminderTest.dueWithNoBackupOrOneSevenDaysOldButNotBefore`, `BackupRetentionTest.theNewestBackupsOfThisShopFromThisComputerAreKeptAndTheOlderOnesDeletedOldestFirst`, `SettingsPanelTest.theRememberedFolderIsOfferedFirstAndAChosenFolderIsRememberedOffTheSwingThread` | **Partly:** no real USB key yet |
| 6 | Check paths, format, version, checksums and the database before a restore; unpack aside; keep the current data until the end | `BackupArchiveTest.unsafeOrDuplicateNamesAreRefused`, `BackupArchiveTest.aChangedByteIsRefused`, `BackupArchiveTest.aDatabaseThatDoesNotMatchItsManifestIsRefused`, `RestorePreparationTest.aBackupIsCopiedCheckedUnpackedAndSummarisedWithoutChangingTheShop`, `RestoreInstallerTest.aScheduledRestoreReplacesTheShopAndKeepsTheOldOneAside` | Proven |
| 7 | Every window and process stops writing; the shop and date are shown; a pre-restore backup is made | `RestoreInstallerTest.anotherOpenCellaStopsARestoreAtStartUpUntilItCloses`, `SettingsPanelTest.aBackupOfAnotherShopShowsWhatItHoldsAndBothWarningsThenIsScheduledThenCancelled`, `RestoreInstallerTest.aScheduledRestoreReplacesTheShopAndKeepsTheOldOneAside`; hand checks 2 and 3 | Proven |
| 8 | Shop and operation identity; device identity on the same or another computer; no request duplicated between copies | `RestoreInstallerTest.aBackupOfAnotherShopBringsThatShopButThisComputerKeepsItsDeviceId`, `RestoreInstallerTest.setAsideFilesOfTheBackupStayInactiveAndTheOldShopsGoAside`; a backup never holds a saved request (point 3). Cella warns that two computers must not keep working on copies of one shop; it cannot prevent it | Proven |
| 9 | Say that a restore goes back to the backup's date; promise no later sale | `RestoreAcceptanceTest.restoredOnTheSameComputerTheShopGoesBackToTheBackupAndLaterSalesStayWithTheOldShop`, `SettingsPanelTest.aPreparedRestoreCanBeDiscardedAndABackupOfThisShopHasNoShopWarning`; hand check 3 | Proven |

### Charles's brief (`CHARLES.md`)

| Requirement | Proof | Status |
| --- | --- | --- |
| The full comparison: products, photos, stock, sales and cancellations, evidence, device identity | `RestoreAcceptanceTest` (3 tests), described below | Proven |
| Archive, interrupted-restore, pending-work and two-process tests, on Windows and Linux | `BackupArchiveTest`, `RestoreInstallerTest`, `BackupServiceTest`, `DataFolderCoordinatorTest`; see [Builds](#builds) | Proven |
| Retention: off by default | `BackupSettingsTest.everyBackupIsKeptUntilTheShopChoosesANumberAndOnlyAnOfferedNumberCounts` | Proven |
| Retention: corrupt or foreign archives are left alone | `BackupRetentionTest.everyFileThatIsNotSurelyAnOldBackupOfThisShopFromThisComputerIsLeftAlone` | Proven |
| Retention: an unavailable destination, and failures during the clean-up | `BackupRetentionTest.aFolderThatIsNoLongerThereIsRefusedAndNothingIsDeleted`, `BackupRetentionTest.aBackupThatCannotBeDeletedIsReportedAndKeptAndTheOthersAreStillDeleted` | Proven |
| Retention: never the last valid backup, a pre-restore backup, an old generation or a scheduled restore | `BackupRetentionTest.theLastRecordedBackupIsKeptEvenWithAnOlderDateAndACopyOfAKeptBackupIsKeptWithItButNotCountedTwice`, `BackupRetentionTest.afterARealRestoreThePreRestoreBackupAndTheOldGenerationInTheDataFolderAreNeverTouched`, `BackupRetentionTest.nothingIsDeletedWhileARestoreIsScheduledOrUnderWay` | Proven |
| Native UI checks | [Checks by hand](#checks-by-hand-off-03d3) on Windows 10 | **Partly:** not on Linux |
| Real USB removal and reconnection | [USB_CHECKLIST.md](USB_CHECKLIST.md) | **Open** |

### The design's review checklist (`BACKUP_RESTORE.md`)

| Requirement | Proof | Status |
| --- | --- | --- |
| All production file and database access takes part in the folder's ownership | `DataFolderCoordinatorTest`, `DatabaseGateTest`, `BackupServiceTest.lastBackupMetadataWaitsForFolderMaintenance`, `RestorePreparationTest.readingAScheduledRestoreWaitsForFolderMaintenance`, `BackupSettingsTest.readingAndRememberingWaitWhileABackupOrRestoreHoldsTheFolder`, `EvidenceServiceTest.recordingADecisionWaitsDuringMaintenanceThenGoesOn` | Proven for today's writers. No test can prove it for code written later |
| An idle second process prevents maintenance; a failure to take ownership changes nothing | `DataFolderCoordinatorTest.anIdleCellaElsewhereStopsMaintenanceAndThisOneCarriesOnNormally`, `BackupServiceTest.noBackupWhileAnotherCellaHasTheShopOpen`, `RestoreInstallerTest.withNothingScheduledNothingHappensButAnotherOpenCellaStopsARestoreBeforeAnythingMoves` | Proven |
| Pending work and evidence are checked again under ownership; a rename is not a decision | `RestoreInstallerTest.aSavedRequestAnUndecidedSetAsideFileOrAFailedPreRestoreBackupStopsItBeforeAnythingMoves`, `BackupServiceTest.noBackupWhileASetAsideFileHasNoDecisionThenItWorksOnceDecided` | Proven |
| Only an archive read back and checked gets a final name and a success record | `BackupServiceTest.aBackupKilledJustBeforeItsFinalNameLeavesNoBackupAndNoSuccessRecord`, `BackupServiceTest.aBackupThatCannotTakeItsFinalNameLeavesNoNewBackupAndKeepsTheLastSuccessRecord`, `FullDiskTest.aFullKeyWhileCheckingTheBackupItWroteIsNotTakenForAFailedCheck` | Proven |
| Preparing or upgrading never changes the active shop before ownership and the pre-restore backup | `RestorePreparationTest.aBackupIsCopiedCheckedUnpackedAndSummarisedWithoutChangingTheShop`, `RestorePreparationTest.aBackupFromAnOlderCellaIsBroughtUpToDateInTheCopyOnly` | Proven |
| A durable journal handles a kill between any two moves | `RestoreInstallerTest.aCellaKilledAfterAnyStepComesBackAsTheWholeOldShopOrTheWholeNewOne` | Proven for a killed process, not for a power cut |
| Old WAL/SHM files never go with the restored database; old committed data stays recoverable | `RestoreInstallerTest.aLogLeftBesideTheOldDatabaseGoesAsideWithItAndComesBackWithIt`, `RestoreInstallerTest.aSaleCommittedByACrashedCellaIsKeptWithTheOldShop` | Proven |
| Windows and Linux tests cover normal, failed and killed processes, and end without orphan readers | [Builds](#builds) | **Partly:** one start-page test sometimes ends with a late reader, see [Builds](#builds) |

### The design's crash acceptance

| Requirement | Proof | Status |
| --- | --- | --- |
| Kill a real process at every move, journal phase and the final commit; restart without editing files; a coherent old or new shop | `RestoreInstallerTest.aCellaKilledAfterAnyStepComesBackAsTheWholeOldShopOrTheWholeNewOne` | Proven |
| The device policy, no active request restored, evidence kept | `RestoreInstallerTest.aBackupOfAnotherShopBringsThatShopButThisComputerKeepsItsDeviceId`, `RestoreInstallerTest.setAsideFilesOfTheBackupStayInactiveAndTheOldShopsGoAside`, `RestoreInstallerTest.aCellaStartingAfterACrashInTheMiddleOfARestorePutsTheOldShopBackBeforeReadingItsIdentity` | Proven |
| No duplicate business writes | The kill test compares every restored item with its fingerprint; `RestoreAcceptanceTest` compares every sale and movement | Proven |
| Recovery repeated after a second kill | `RestoreInstallerTest.aCellaKilledWhilePuttingTheOldShopBackIsRecoveredAgain` | Proven |
| Full disk | `FullDiskTest` (4 tests): writing a backup and preparing a restore | **Partly:** a full disk during the pre-restore backup at start-up, and during SQLite's own copy, is not tested |
| A failed pre-restore backup | `RestoreInstallerTest.aSavedRequestAnUndecidedSetAsideFileOrAFailedPreRestoreBackupStopsItBeforeAnythingMoves` | Proven |
| A checksum failure | `BackupArchiveTest.aChangedByteIsRefused`, `RestoreInstallerTest.changedPreparedFilesOrADamagedNoteOrJournalStopItBeforeAnythingMoves` | Proven |
| A migration failure | `RestorePreparationTest.anUpgradeThatFailsLeavesNothingBehindAndChangesNothing` | Proven |
| An unavailable target | `SettingsPanelTest.aBackupFolderDisconnectedAfterLoadingMustNotBeRecreated`, `SettingsPanelTest.aKeyPulledOutWhileTheDatabaseIsCopiedAsksForTheKeyButAnotherDatabaseFailureIsShownAsItIs`, with a folder that goes away | **Partly:** no real USB key yet |

## Builds

Each build runs `clean verify` and the packaged app's checks on Windows and Linux.

| PR | Commit | Windows and Linux |
| --- | --- | --- |
| #61 Keep only the last backups | `457f2ce` | [green](https://github.com/boscopatrick907-coder/sji-innova/actions/runs/46392736468) |
| #62 The full comparison | `bd89f02` | [green](https://github.com/boscopatrick907-coder/sji-innova/actions/runs/46401940775) |
| #63 A full disk | `545c1de` | [green](https://github.com/boscopatrick907-coder/sji-innova/actions/runs/51115525462) |
| #64 The Settings fixes | `7d93194` | [green](https://github.com/boscopatrick907-coder/sji-innova/actions/runs/51139724963) |

**The four PRs together,** merged on one Windows computer without conflicts: all 495 tests passed (106 core, 389
desktop) on 22 December. CI tests them together when they are merged into `main`.

**A test that sometimes fails at its clean-up:** `ShellPanelTest.failureShowsTheErrorPageAndMainPageCanFollowAfterRetry`
(the start page, not backup or restore). On 30 November and on 22 December, on a busy computer, its checks passed,
then its temporary folder could not be deleted because something wrote there late. Run again, it passes. It has not
failed in the CI builds above.

## Checks by hand (OFF-03d3)

In the real app on Windows 10, screen 1366×768, with #61, #62 and #63 together, on 22 December 2026. The disposable
shop comes from [MakeTrialShop.java](MakeTrialShop.java): 4 products, 3 sales, 11 stock movements, 2 photos. After
each check, the files were compared on the disk.

| Check | Result |
| --- | --- |
| **1.** In French: choose a folder, make a backup | "Sauvegarde enregistrée", "(aujourd'hui)", and the reminder goes. One ZIP on the disk; its SHA-256 is the one Cella recorded; nothing unfinished left. The folder is remembered after a restart |
| **2.** In French, at 960×600: restore that backup, restart | The card, its message and its button fit. After the restart, every database table and every photo is the same as in the backup. The old shop is kept aside with its own pre-restore backup. The device ID has not changed. No sale had been made in between, so check 3 repeats it with one |
| **3.** In English, at 960×600: a sale of 6 bags after the backup (stock 10 → 4), restore, restart | Stock is back to **10** and the sales history shows REC-1, REC-2 and REC-3 only. The later sale is kept in the old shop, set aside, and in its pre-restore backup. Everything else as in check 2 |

Charles did checks 1 and 2, and the start of check 3. From the sale's confirmation on, check 3 was clicked in the same
window by a desktop-control tool, at Charles's request.

![A restore scheduled, 960×600](images/restore-check-scheduled-960-en.jpg)

![The sales history after the restore: the later sale is gone](images/restore-check-history-en.jpg)

**Found and fixed in #64:** the restore card counted each photo twice (the pictures above are from before the fix);
the hint under *Keep every backup* spoke of deleting; a key lost while SQLite copies the database was not reported as
lost (found by reading the code, not seen in the app).

**Found in other screens, not changed:** in French, Stock writes "47.5" where Sales writes "47,5"; at 960×600, the
basket's lines are hidden while Sales asks if the cash was received.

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
success record. The real check is by hand with a nearly full USB key (`USB_CHECKLIST.md`, U7 to U9).

## Not covered

- **A real USB key:** pulled out, plugged in again, nearly full, full. [USB_CHECKLIST.md](USB_CHECKLIST.md) lists the
  checks and what to expect.
- **A key that is no longer mounted, but whose folder still exists** (possible on Linux): Cella checks that the folder
  exists. It cannot tell that the key is gone, and does not say whether a folder is on another disk.
- **A real power cut.** Files are forced to the disk before each rename, but that is not proof of power-loss
  durability.
- **A full disk** during SQLite's own copy of the database, and during the pre-restore backup at start-up.
- **Free space** is not checked before a backup starts.
- **The start page** does not say that a restore ran or was undone; the log does (OFF-03b3b, waiting for Patrick).
- **Leftovers:** a killed backup can leave a `.partial` file or a `.cella-backup-…` folder on the key. Old shops and
  pre-restore backups stay in `restore/`. Nothing removes them.
- **The native windows on Linux.** CI runs the automated tests there.
