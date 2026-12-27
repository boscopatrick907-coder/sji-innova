# The demo shop

An invented shop, **Awa's**, for rehearsals and the defense: the 18 products of
[demo-products.csv](demo-products.csv), stock, two people, and about 55 sales over the last seven days, one of them
cancelled. Two products are running out, so the dashboard has something to warn about.

**The prices are our estimates.** Check them in a real shop and correct the CSV file: the jury knows the price of soap.

## Make it

Do it again on the **morning of the defense**: the dates are counted back from the day you make it.

```powershell
.\mvnw.cmd clean verify
java -cp desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar docs/defense/MakeDemoShop.java C:\CellaDemo
```

It refuses a folder that is not empty, so it can never touch a real shop.

## Open it

```powershell
java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --data-dir C:\CellaDemo --lang fr
```

With the installed Cella: `& "$env:LOCALAPPDATA\Cella\Cella.exe" --data-dir C:\CellaDemo --lang fr`. For a laptop
without Java, make the folder on your own computer and copy it with Cella closed.

| Person | PIN | |
| --- | --- | --- |
| Awa | 4826 | owner |
| Jean | 7391 | cashier |

These PINs are public. Never use them in a real shop.

**Between two rehearsals,** close Cella, delete `C:\CellaDemo` and make it again. A shop with too many test sales looks
strange.

Still to add by hand, if you have time: real photos of five or six products (*Produits*, then the product).
