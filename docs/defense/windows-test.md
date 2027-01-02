# Cella tested by hand on Windows

Each of us does this once on their own PC, 20 minutes, with the installed Cella and a **new test shop**, never a real
one. Write what you **really** saw. A failure you find is a success for the team. Leave a cell empty if you did not test.

| # | Do this | Expected | Patrick | Charles | Willy | Jean Pascal |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Install Cella and open it from the desktop | It opens without Java | | OK | | |
| 2 | Create the owner | A recovery code is shown once | | OK | | |
| 3 | Import `demo-products.csv` | 18 products appear | | OK | | |
| 4 | Receive 10 of one product, sell 2 | Stock shows 8, and the sale is in the history | | OK | | |
| 5 | Double-click *Encaisser* | The question opens, and no sale is saved yet | | | | |
| 6 | Cancel the sale (owner) | Stock shows 10 again | | OK | | |
| 7 | Close Cella, open it again | It asks for a PIN, and nothing is lost | | OK | | |
| 8 | Add a cashier, switch to them | No *Paramètres*, no buying price, no cancel button | | OK | | |
| 9 | Type a wrong PIN 5 times | It makes you wait | | | | |
| 10 | Make a backup (owner) | It succeeds, and the file exists | | OK | | |
| 11 | Turn Wi-Fi off and sell | The sale works | | OK | | |
| 12 | Make the window small | Nothing important is hidden | | | | |
| 13 | Open a receipt, click *Imprimer le reçu*, choose *Microsoft Print to PDF* (0.9.8 or later) | The PDF shows the products, the total and the payment | | | | |

| | Patrick | Charles | Willy | Jean Pascal |
| --- | --- | --- | --- | --- |
| Date, Windows version, screen size | | 31 Dec 2026, Windows 10 Pro, 1366 x 768 | | |
| Problems found | | The installer closes without a message; The Start menu folder is called "Unknown" | | |
