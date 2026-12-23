# Backup and restore with a real USB key (OFF-03d3)

**Status: not done yet.** Charles has no USB key, so these checks need Patrick's. The checks that need no key are done;
see [RESTORE_ACCEPTANCE.md](RESTORE_ACCEPTANCE.md).

**Use an empty key and the disposable shop below. Never a real shop.** Pulling a key out while it is being
written can damage the files on it, so keep nothing important on it.

For each check, write **OK** or what was different, and take a screenshot of the message. If a message is not
the expected one, copy its exact words.

## Prepare

1. **The version to test:** #61, #62, #63 and #64 together. Build it with `clean verify`.
2. **The shop.** From the project folder, into a new folder outside it:

   ```
   java -cp desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar docs/desktop/MakeTrialShop.java ../usb-trial-shop 40
   ```

   It makes 44 products, 3 sales, 11 stock movements and 42 photos (about 200 MB), so that a backup lasts long
   enough to pull the key out. Stock: Basmati 5 kg **37 bags**, Basmati 25 kg **10 bags**, loose rice **47.5 kg**,
   oil **18 L**. It refuses a folder that is not empty.
3. **Start Cella on it:**

   ```
   java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --data-dir ../usb-trial-shop --lang en
   ```

4. On the key, make a folder named `Cella backups`. Show hidden files in your file manager.

**What a finished backup looks like:** `cella-backup-<date>-<time>-<id>.zip`. A name ending in `.partial`, or a
folder named `.cella-backup-<id>`, is unfinished work, not a backup.

## The checks

| # | Do this | Expected | Result |
| --- | --- | --- | --- |
| **U1** | Settings → *Choose a folder…* → the key's `Cella backups` → *Create a backup* | "Backup saved: …" and "Last backup: … (today)". On the key: one new `.zip`, no `.partial`, no `.cella-backup-…` folder | |
| **U2** | As soon as U1 says "Backup saved", pull the key out **without** ejecting it. Plug it in again. *Choose a backup…* → that file, then *Cancel* | The backup is accepted: 44 products, 3 sales, 11 stock movements, 42 photos | |
| **U3** | With Settings open, pull the key out. Then *Create a backup* | "The folder … cannot be found. Plug in the USB key, or choose another folder." *Create a backup* is disabled. The "Last backup" line has not changed. No folder of that name was created on the computer's own disk | |
| **U4** | Plug the key in again (same drive letter). Open Products, then Settings. *Create a backup* | The button works again, and the backup is saved | |
| **U5** | *Create a backup*, and pull the key out while it says "Making the backup…". Do it 3 times: at once, after a few seconds, and near the end | Never "Backup saved" for a backup that was cut. The screen says that the folder cannot be found. The "Last backup" line has not changed. Products, Stock and Sales still work | |
| **U6** | After each try of U5, plug the key in and look at it. Then *Create a backup* again | Earlier `.zip` files are still there. A `.partial` file or a `.cella-backup-…` folder may be left (write down which). The new backup is saved | |
| **U7** | Copy large files onto the key until about **100 MB** is free. *Create a backup* | "Could not finish." and the system's own words for a full disk (**write them down**). No new `.zip`, no `.partial`, no `.cella-backup-…` folder. The "Last backup" line has not changed | |
| **U8** | Make room until about **300 MB** is free. *Create a backup* | As U7. It fails later, while the ZIP is written | |
| **U9** | Fill the key completely, with small files at the end. *Create a backup* | As U7. It may fail inside SQLite, so the words can be different (**write them down**) | |
| **U10** | Remove the large files. *Create a backup* | The backup is saved | |
| **U11** | Sell 1 bag of Basmati 5 kg (stock 36). *Choose a backup…* → the backup of U10 → *Restore at the next start*. Pull the key out. Close Cella and start it again | The restore works **without** the key. Basmati 5 kg is back to 37 bags and the last sale is gone. `device-id.txt` in the shop's folder has not changed | |
| **U12** | *Choose a backup…* on the key, and pull the key out while it says "Checking the backup…" | A message explains the failure. No restore is scheduled. The shop has not changed. If the check finishes before you pull the key, write that down | |
| **U13** | *Keep only the last 5*, then make backups until the key has 6 or more of this shop | Only the 5 newest `.zip` stay, and the screen says how many were deleted. Other files on the key are not touched | |
| **U14** | **Linux only, if you have it.** Choose a folder on the key, then unmount the key but leave its mount folder in place (with a folder of the same name in it). *Create a backup* | **Write down what happens.** Cella checks that the folder exists; it cannot tell that the key is no longer mounted. The backup may go to the computer's own disk. This is a known limit | |

## Already known

- **U6:** Cella does not remove leftovers of a backup that was cut when the key was pulled out. Whether it should
  is an open question for Patrick.

## Send back

The filled table, the screenshots, your system (Windows or Linux, and its version) and the key's size and format
(FAT32, exFAT or NTFS). They go into `RESTORE_ACCEPTANCE.md`.
