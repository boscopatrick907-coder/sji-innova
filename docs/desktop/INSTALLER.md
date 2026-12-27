# Installing Cella on Windows (P2)

Cella for Windows contains its own Java, so the shop installs nothing else. Two files are made:

| File | Use |
| --- | --- |
| `Cella-<version>-installer.exe` | Installs Cella for the current Windows user, without an administrator, with a shortcut on the desktop and in the Start menu |
| `Cella-<version>-portable.zip` | Extract it and open `Cella\Cella.exe`. Nothing is installed. **Keep this one on a USB key for the defense** |

## Get the files

On GitHub: **Actions → Windows installer → Run workflow**. When it is finished, open the run and download
**Cella-Windows** at the bottom of the page. The button appears once the workflow is in `main`.

Or on a Windows PC with JDK 21 (the installer also needs WiX 3; `-PortableOnly` does not):

```powershell
.\mvnw.cmd clean verify
.\release\build-windows.ps1 -Version 0.9.1 -PortableOnly
```

The files are in `desktop\target\release`.

## Install

1. Open the installer. Windows may show **"Windows protected your PC"**, because Cella is not signed: a signing
   certificate costs money every year. Click *More info*, then *Run anyway*. Do this **before** the defense.
2. Open Cella from the desktop.

**A new version:** back up first, close Cella, then run the new installer. Its version must be higher than the old one.

**The shop's data** is in `%APPDATA%\Cella`, not with the program. Updating or uninstalling Cella never deletes it. To
move a shop to another computer, use a backup.

## What is checked

The workflow runs all the tests, makes both files on Windows, hides every other Java, then runs
`release/check-windows.ps1`: install, desktop shortcut, start with French dates, open a shop, close, open it again,
uninstall, and the data is still there.

**Not checked there, so do it by hand once:** the Windows warning above, a real sale in the installed Cella, an upgrade
from an older version, and a second laptop.

## Good to know

- `jdk.localedata` must stay in the module list of `build-windows.ps1`. Without it, dates and amounts are not French, and
  nothing else complains. The start-up check (`--smoke-test`) now refuses such a Java.
- The upgrade code in the same file must never change, or a new version installs beside the old one.
- The icon is `release/cella.ico`; the window uses the PNG files in the `icon` resources.
