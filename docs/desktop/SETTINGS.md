# The Settings screen: backup and restore (OFF-03c2)

`cm.sji.innova.desktop.settings.SettingsPanel` is the screen where the person backs up the shop or
restores it from a backup. It has two cards, **Backup** and **Restore**, over `BackupService`
(`BACKUP.md`) and `RestorePreparation` (`RESTORE.md`). The restore itself runs at the next start
(`RESTORE_RUN.md`).

The screen has its own package and its own French and English words (`settings_fr.properties`,
`settings_en.properties`). It uses `CatalogStyle` and `FeedbackStrip` as they are.

```java
SettingsPanel settings = new SettingsPanel(location, context, messages);
settings.reload();   // when the screen is shown: reads the last backup and any scheduled restore
```

Building the screen reads nothing. `reload()` reads in the background.

## In the app (OFF-03c3)

**Settings** (*Paramètres*) is the last entry in the sidebar, with a small gear icon (`SettingsIcon`,
in this package, so the shared style file does not change). Products is still the first screen.

- `ShellPanel` builds the screen the first time the entry is opened, on the shop that is open:
  `new SettingsPanel(context.location(), context, messages)`. Building it reads nothing.
- Every time the entry is opened, `ShellPanel` calls `reload()`. If a backup or restore action is
  still running, `reload()` reads nothing and returns that action.
- When the shop is opened again (Retry after an error), the old screen goes with the old shop.
- The backup and restore services use the folder membership Cella takes at start-up, so a backup
  waits for, or refuses, the shop's other work as described in `BACKUP.md`.

![Settings opened from the sidebar, 960×600](images/settings-route-960-fr.png)

## Backup card

- **Last backup:** its date and age ("today", "yesterday", "3 days ago"), or "No backup yet."
- **Backup folder:** the folder Cella remembers (OFF-03c4a), else the last backup's folder, else "No
  folder chosen yet". *Choose a folder…* opens the system's folder dialog. The chosen folder is used at
  once and remembered for the next start, in the background. A hint says a USB key or another disk
  protects the shop if this computer's disk fails.
- **A folder that is not there** (a USB key not plugged in) is reported: "The folder *path* cannot be
  found. Plug in the USB key, or choose another folder." *Create a backup* waits until the folder is
  back (open Settings again) or another folder is chosen.
- **Create a backup** is disabled until a folder is chosen. While it runs, the screen says "Making the
  backup… Sales and stock wait until it is done." and every button is disabled. Then it says "Backup
  saved: *file name*", and the last-backup line changes to today.
- **Old backups in this folder:** every backup is kept unless the shop chooses a number (OFF-03c4c,
  below).

### The remembered folder (OFF-03c4a)

Agreed with Patrick on 14 November: Cella remembers the chosen folder in the data folder.

- `BackupSettings` keeps it in `backup-settings.properties`, in the data folder, written in one step
  (a temporary file, then an atomic move). Other settings in that file are kept, for OFF-03c4's next parts.
- It is read and written through the folder's gate, so it waits while a backup or restore holds the
  folder, and never on the Swing event thread.
- It belongs to this computer, like the device ID: **a backup does not contain it, and a restore does
  not move it.**
- A file that cannot be read, or a folder that is not a full path, counts as nothing remembered: Settings
  offers the last backup's folder, or asks.
- If the folder cannot be remembered, it is still used now: "Cella uses this folder now, but could not
  remember it for the next start." and the reason.

![A remembered folder that is not there, 960×600](images/settings-folder-missing-960-fr.png)

### The reminder (OFF-03c4b)

Agreed with Patrick on 14 November: Cella reminds the shop after 7 days without a backup
(`BackupReminder.AFTER`).

- **When:** no backup recorded; a record that cannot be read (the safe side); or a last backup 7 days
  old or more. A computer clock set back does not cause a reminder.
- **In the sidebar, from start-up.** Under the navigation, a small box says "No backup yet" or "Last
  backup 12 days ago" (French: "Aucune sauvegarde", "Sauvegarde il y a 12 jours"), then "Back up now",
  which opens Settings.
  - In the sidebar it takes no room from the screens, so the smallest window, 960×600, keeps the
    screens' layout.
  - It is one button: the keyboard reaches it, and a screen reader reads both lines.
- **How it reads.** It reads the last backup in the background, through the folder's gate, with
  `BackupService.lastSuccess(location)`, which creates nothing. After a backup saved in Settings, it
  reads again and goes away.
- **In the Settings card:** "The last backup was 12 days ago. Make a new one: it protects the shop if
  this computer breaks or is lost.", or "Make a first backup: …". If the folder is not there, the card
  says that instead, because it must be fixed first.

![The reminder in the sidebar, 960×600](images/settings-reminder-960-fr.png)

![The reminder in the Settings card, 1100×720](images/settings-reminder-card-1100-fr.png)

### Keeping only the last backups (OFF-03c4c)

Agreed with Patrick on 14 November: **off unless the shop turns it on**, and the shop chooses how many.

- **Under the backup buttons:** "Old backups in this folder" and a list: *Keep every backup* (the
  default), or *Keep only the last 5*, *10*, *20* or *30*. A muted line says what the saved choice does. With *Keep
  every backup* it says "Cella deletes no backup. Choose a number to keep only the last ones." (OFF-03d3).
- **The choice is saved at once,** in the background, in `backup-settings.properties` (`BackupSettings`,
  key `keepLast`). "Saved. From the next backup, Cella keeps the last 10 backups in this folder." If it
  cannot be saved, the screen says why and shows the old choice again.
- **Nothing is deleted when the choice is made.** Old backups are deleted only right after a new backup
  was saved from this screen, in the same folder. So the shop always has a fresh, checked backup first.
- **After the backup:** "Backup saved: *file*", then "Older backups deleted from this folder: 2." A file
  that could not be deleted (open elsewhere, read-only key) is named, and kept. If the clean-up fails,
  the backup is still saved: "Old backups were not deleted: *reason*". If the folder can no longer be
  found after the backup (the USB key was pulled out), nothing is deleted, the screen says so with the
  missing-folder guidance, and *Create a backup* waits until the folder is back, as in Patrick's review
  below. That is a path check only, not proof that a USB device is mounted. While a restore is scheduled,
  nothing is deleted: "Old backups are kept while a restore is scheduled."
- **What may be deleted** (`BackupRetention`, see `BACKUP.md`): only files directly in that folder, with
  exactly a backup's name, that pass the same full check a restore makes, whose name holds their own
  backup ID, and that this computer made of this shop. **Never:** the newest ones it keeps, the last
  backup the shop recorded (even if the computer's clock was wrong), a copy of a kept backup, another
  shop's or another computer's backups, files it cannot check, copies under another name, unfinished
  `.partial` files, sub-folders, or anything in the data folder (pre-restore backups, old generations,
  a prepared restore).
- **A settings file that cannot be read, or a number that is not offered,** counts as *Keep every backup*:
  nothing is deleted by mistake.

![Every backup kept, 960×600](images/settings-keep-all-960-fr.png)

![Keeping only the last backups, 960×600](images/settings-keep-960-fr.png)

![After a backup that deleted two old ones, 1100×720](images/settings-keep-done-1100-fr.png)

## Restore card

| State | The card shows | Buttons |
| --- | --- | --- |
| Nothing chosen | "Replace this shop with a backup." | *Choose a backup…* |
| Checking | "Checking the backup… The shop is not changed." | all disabled |
| A backup chosen | Shop (this shop, or another shop with its ID), the backup's date, products, sales, stock movements, photos (each counted once, although it is kept with its thumbnail), and set-aside files if any. Warning: "Records made after this backup will be replaced. Two computers must not keep working on copies of the same shop." For another shop's backup, first: "This backup is of another shop. After the restore, this computer works on that shop." | *Restore at the next start*, *Cancel* |
| Scheduled | The same summary, and "A restore is scheduled. Close Cella and open it again to restore the backup made on *date*." | *Cancel the restore* |
| Scheduled, but its note cannot be read | "The scheduled restore cannot be read. Cancel it, then choose the backup again." | *Cancel the restore* |

- *Choose a backup…* calls `prepare`: the file is copied, checked and unpacked under `restore/`. The shop
  does not change.
- *Restore at the next start* calls `schedule`. *Cancel* calls `discard`, and *Cancel the restore* calls
  `cancelScheduled` (both say "Nothing was changed").
- Showing the screen again keeps a chosen backup that was not yet confirmed.

## Refusals, in the shop's words

| Refusal | What the screen says |
| --- | --- |
| Another Cella has the shop open | "Another Cella has this shop open. Close it, then try again." |
| A delivery, sale or import in progress | "A delivery, sale or import is in progress. Finish it, then try again." |
| The folder is busy (another maintenance) | "Cella is busy. Try again in a moment." |
| `REQUEST_PENDING` | "A saved request is waiting: *files*. Finish or retry it first." |
| `EVIDENCE_UNRESOLVED` | "Set-aside files are waiting for a decision: *files*." |
| `PHOTO_CHANGED` | "A photo is missing: *files*." |
| `DESTINATION_REFUSED` | "Choose a folder outside the shop's data folder, ideally on a USB key or another disk." |
| `CHECK_FAILED` while backing up | "The backup did not pass its check. Nothing was saved; try again." |
| `CHECK_FAILED` while choosing a backup | "This file is not a Cella backup that can be used." and the reason |
| `UPGRADE_FAILED`, `STAGED_CHECK_FAILED` | "This backup could not be brought up to date." / "The checked copy of this backup cannot be used.", and the reason |
| `ALREADY_SCHEDULED` | "A restore is already scheduled. Cancel it first." |
| `STAGING_CHANGED` | "The prepared restore changed. Choose the backup again." |
| `NOTE_DAMAGED` | "The scheduled restore cannot be read. Cancel it, then choose the backup again." |
| `FOLDER_UNSUPPORTED` | "This data folder cannot record a restore safely." |
| Anything else | "Could not finish." and the reason |

The next success removes an earlier refusal.

## Threads

- Every read and every action runs in a background worker, through the `SettingsPanel.Actions`
  interface. The screen only builds and updates components on the Swing event thread.
- While one piece of work runs, every button is disabled, and `reload()` reads nothing and returns that
  work.
- `ServiceActions`, the real `Actions`, makes `BackupService` and `RestorePreparation` fresh for each piece
  of work, in the worker. They pass through the folder's gate and maintenance (`DATA_FOLDER.md`), so a
  backup waits for, or refuses, the shop's other work as described in `BACKUP.md`.

## Style

- Two `CatalogStyle.surface` cards in a 720px column (`widthLimited`), in `scrollContent`, so small windows
  scroll.
- Titles at 28 and 20, text at 14, hints in `MUTED`. Messages in `FeedbackStrip` (info, success, warning,
  error).
- Long messages wrap at 600 screen pixels. The width is written in `pt`, because Swing's HTML counts one
  `px` as 1.3 pixels.
- Every message also sets its label's accessible name to the plain words, for screen readers and tests.
- The components are built in the panel. The work is in `Actions`. So the approved style can be applied
  later without touching backup or restore.

![Restore card with another shop's backup, 1100×720](images/settings-restore-other-shop.png)

![A refused backup, 1100×720](images/settings-backup-refused.png)

![French, 960×600, scrolled to the restore buttons](images/settings-960-fr.png)

![French, 1600×1000](images/settings-1600-fr.png)

## Tests

**`SettingsPanelTest` (22).** Most tests give the screen fake actions that fail if they are called on the
Swing event thread. The last test uses the shop's own services on a disposable shop.

| Test | Checks |
| --- | --- |
| `buildingTheScreenReadsNothingAndReloadingShowsTheLastBackupAndItsFolder` | Nothing read until `reload()`; "3 days ago"; the last backup's folder offered |
| `withNoBackupYetAFolderMustBeChosenFirst` | "No backup yet", *Create a backup* disabled until a folder is chosen |
| `aBackupRunsOffTheSwingThreadWithEveryActionDisabledThenShowsItsResult` | The running message, every button disabled, `reload()` reads nothing meanwhile, then "Backup saved" and "today" |
| `aRefusedBackupSaysWhyInTheShopsWords` | Another Cella, an operation running, a saved request, set-aside files, a folder inside the data folder |
| `aBackupOfAnotherShopShowsWhatItHoldsAndBothWarningsThenIsScheduledThenCancelled` | The summary and both warnings, then scheduled, then cancelled |
| `aPreparedRestoreCanBeDiscardedAndABackupOfThisShopHasNoShopWarning` | One warning only; *Cancel* discards the copy |
| `aFileThatCannotBeRestoredIsRefusedWithItsReasonAndNothingIsScheduled` | `CHECK_FAILED` and `ALREADY_SCHEDULED` explained; the next success clears the refusal |
| `aScheduledRestoreThatCannotBeReadIsShownWithAWayToCancelIt` | A damaged note: the message and *Cancel the restore*; the last backup still shown |
| `reloadingKeepsAChosenBackupAndStillShowsTheLastBackupWhenTheRestoreStateCannotBeRead` | A read error is explained, the last backup is shown, the chosen backup stays |
| `everyWordIsInFrenchAndInEnglishWithTheSamePlaceholders` | Same keys, none blank, same number of `{0}`; the French screen |
| `theRememberedFolderIsOfferedFirstAndAChosenFolderIsRememberedOffTheSwingThread` | The remembered folder before the last backup's; a new choice is remembered |
| `aRememberedFolderThatIsNotThereIsReportedAndNoBackupStartsUntilItIsBack` | The warning, *Create a backup* disabled, then enabled when the folder is back |
| `aFolderThatCannotBeRememberedIsStillUsedNow` | The message, and the folder is used |
| `onTheShopsOwnServicesABackupIsMadeThenARestoreIsScheduledAndCancelled` | A real backup on a "USB key"; after a restart, a new screen offers the remembered folder; then that backup chosen, scheduled and cancelled |

**`BackupSettingsTest` (6, OFF-03c4a and c4c)** uses a disposable shop folder.

| Test | Checks |
| --- | --- |
| `nothingIsRememberedUntilAFolderIsChosenThenItIsKeptWithTheOtherSettings` | Nothing, then the folder as a full path after reading again; other settings kept; no temporary file left; a new choice replaces the old |
| `aSettingsFileThatCannotBeReadCountsAsNoFolder` | Blank, relative, bad escape, bad character, no folder line, a folder in the file's place |
| `readingAndRememberingWaitWhileABackupOrRestoreHoldsTheFolder` | Nothing written during maintenance; done after it |
| `everyBackupIsKeptUntilTheShopChoosesANumberAndOnlyAnOfferedNumberCounts` | Off by default; 10 saved and read again; back to every backup; the folder kept; 1, 7, 0, -5, 100, words, blank and a bad escape count as off; spaces around an offered number are fine; a number not offered is refused and nothing is written (OFF-03c4c) |
| `neverOnTheSwingThread` | All four refuse the Swing thread |
| `theSettingsBelongToThisComputerABackupDoesNotHoldThemAndARestoreDoesNotMoveThem` | Not in a real backup; not in the restore's list of moved files |

**`BackupReminderTest` (4, OFF-03c4b).**

| Test | Checks |
| --- | --- |
| `dueWithNoBackupOrOneSevenDaysOldButNotBefore` | No backup, 7 days and 30 days: due; just under 7 days and a clock set back: not |
| `theCardWordsSayHowOldTheLastBackupIsInBothLanguages` | Nothing when recent; the first-backup and "12 days ago" sentences, in English and French |
| `theReminderReadsOffTheSwingThreadShowsWhenDueAndOpensSettings` | Building reads nothing; hidden until read; reads off the Swing thread; its words; it opens Settings; hidden after a recent backup |
| `inFrenchAndWhenTheRecordCannotBeReadItAsksForABackup` | An unreadable record: "Aucune sauvegarde"; the French words for an old backup |

`SettingsPanelTest` also has `theCardRemindsAfterSevenDaysWithoutABackupAndASavedBackupTellsTheWindow`:
the card's reminder, the window told after a saved backup, and not after a refused one.

**Keeping only the last backups (OFF-03c4c):** four more `SettingsPanelTest` tests (22 in all, with the
two review tests and the OFF-03d3 test below), and `BackupRetentionTest` (8) in `BACKUP.md`.

| Test | Checks |
| --- | --- |
| `theNumberOfBackupsToKeepIsShownThenSavedOffTheSwingThreadAndTheOldChoiceComesBackIfItCannotBeSaved` | *Keep every backup* before reading; the saved 10 after; the five choices, the list's name and the hint; 20 then every backup saved in the background with their messages; the hint follows the saved choice; a failed save is explained, the old choice comes back, and showing it saves nothing |
| `afterEachBackupTheOlderOnesAreDeletedOnlyWhenTheShopChoseANumberAndTheScreenSaysWhatHappened` | After each backup, the clean-up with the folder and the number; the messages for deleted, not deleted, a scheduled restore and nothing to delete; a failed clean-up still shows the backup saved and tells the window; with every backup kept, no clean-up |
| `onTheShopsOwnServicesTheChoiceIsRememberedAndTheNextBackupDeletesTheOldestOne` | A disposable shop with 5 real backups: *Keep only the last 5* is saved in this computer's settings; the next backup deletes only the oldest, keeps the new one and says so; after a restart the choice is shown again |
| `aKeyPulledOutRightAfterTheBackupKeepsTheBackupDeletesNothingAndSaysTheFolderCannotBeFound` | On the shop's own services, the "key" is moved away between the backup and the clean-up: the backup is saved and the window told; nothing deleted, the folder not created again, the missing-folder message, *Create a backup* disabled. Once it is back, the next backup deletes the two oldest |

**`SettingsRouteTest` (3, OFF-03c3 and c4b)** opens the real `ShellPanel` on a disposable shop, with the
folder membership Cella takes at start-up.

| Test | Checks |
| --- | --- |
| `theSettingsEntryOpensTheScreenOnTheShopsOwnBackupAndRestoreServices` | Products first; the five entries in order; nothing built before Settings is opened; then "No backup yet". A real backup and a scheduled restore show when the entry is opened again, on the same screen; its *Cancel the restore* reaches the shop's restore service |
| `inFrenchTheEntryAndScreenAreFrenchAndOpeningTheShopAgainBuildsANewScreen` | The French entries and screen; after the shop is opened again, the old screen is gone and a new one is built |
| `theBackupReminderShowsInTheSidebarFromStartUpOpensSettingsAndGoesAfterABackup` | From start-up, in the sidebar, Products still first; it opens Settings with the remembered folder; a real backup from the screen makes it go away |

## Not yet

- **The start page's restore messages** (OFF-03b3b), on `ShellPanel`.
- A chosen backup that is never confirmed or cancelled keeps its copy in `restore/`.
- Old backups are deleted only after a backup made from this screen; there is no timer.
- Deciding about set-aside files from this screen.
- The file dialogs are Swing's `JFileChooser`; the tests use a fake one.

## Review: destination changes while Settings is open

A chosen folder remains the active choice in this Settings window even if saving the preference
failed; reopening the route does not silently switch back to an older folder. The existing warning
still explains that the choice may not survive an application restart.

The production backup action uses `BackupService.createInExistingFolder`: it never recreates a
missing destination. If a chosen folder disappears after the screen loaded (or while waiting for
maintenance), the action fails, shows the missing-folder guidance and disables backup until the
folder is chosen or checked again. A lost folder does not create a new last-success record.
The general service `create` still supports explicitly creating a new destination for its callers.

Whatever stops a backup or the clean-up after it, a folder that is gone is reported as gone (OFF-03d3).
SQLite writes its own copy of the database on the key, and reports a key pulled out at that moment in its own
words ("disk I/O error"); the screen asks for the key instead. If the folder is still there, for example on a
full key, the failure is shown as it is.
`aKeyPulledOutWhileTheDatabaseIsCopiedAsksForTheKeyButAnotherDatabaseFailureIsShownAsItIs` checks both, with a
database failure made by the test, not with a real key.

These are path-availability checks, not proof that a USB device is mounted: a filesystem may leave
an existing mount directory behind. Actual USB removal/reconnection remains a manual acceptance check.


Reminder review: overlapping background checks apply only the latest result, so an old result cannot
bring a warning back after a new backup clears it. This does not add a periodic timer or replace the
startup and post-backup checks already specified above.

The sidebar brand uses its labels' natural heights and smaller gaps in the compact window, leaving
room for the entire reminder and its action. The layout regression checks that the parent container
does not clip the button at 960×600, including after resizing from a wider window.

**In every window, with any number of entries.** Since the logins, the owner has six entries, and their name takes
room at the bottom. In a window maximised on a 1366×768 screen, the reminder was cut (left). `ShellPanel.doLayout` now
calculates the room instead of using a fixed height: first the empty space and the two lines at the bottom go, then
the entries get closer, never under 30 pixels (right). A seventh entry, such as the customers page, fits too.

![The menu before and after, in a window maximised on a 1366×768 screen](images/sidebar-before-after-1366-fr.png)

`everyEntryTheReminderAndTheUserFitInEveryWindowEvenWithOneMoreEntry` checks this for window heights from 553 to 900
pixels inside the title bar, in both widths of the menu, with six and seven entries, in French and English.
