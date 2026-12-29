# Copying a shop to MySQL

Cella works with **SQLite**, a file on the shop's computer, so a shop can sell without internet and without
installing a database. The `mysql` module copies a shop to **MySQL 8** for reading, reports and the future online part.

- It is a separate program. The desktop application does not use MySQL, and nothing in the SQLite code changed.
- The shop's file is opened **read-only**.
- The previous copy of the shop is replaced in **one transaction**. If something fails, it stays complete.
- Before saving, it compares the number of rows, the money and the stock on both sides.
- It is a copy, **not a synchronization**: changes made in MySQL never come back to the shop.
- PIN codes and the recovery code are never copied. Photos and the import history are not copied either.

Tables: [schema.sql](../../mysql/src/main/resources/cm/sji/innova/mysql/schema.sql) (16 tables, with primary keys,
foreign keys and checks). Code: `MySqlCopy`. Tests: `MySqlCopyTest`.

## Use it

1. Start MySQL 8.0.16 or later. Close Cella, or at least finish the sale in progress.
2. Build: `./mvnw package` (Windows: `mvnw.cmd package`).
3. Run it with the shop's folder. It asks for the MySQL password:

```
java -jar mysql/target/innova-mysql-0.1.0-SNAPSHOT.jar <shop folder>
```

It uses the user `root` and creates the database `cella` on this computer. To change that, set `CELLA_MYSQL_URL`,
`CELLA_MYSQL_USER` and `CELLA_MYSQL_PASSWORD`.

## Queries to show

Money is a whole number of FCFA. Quantities are thousandths: 1.5 kg is 1500. Dates are in UTC, so add 1 hour for Douala.

Sales of each day, without the cancelled ones:

```sql
SELECT DATE(s.created_at + INTERVAL 1 HOUR) AS day, COUNT(*) AS sales, SUM(s.total_amount) AS total
FROM sales s
LEFT JOIN sale_events v ON v.sale_id = s.id AND v.type = 'voided'
WHERE v.id IS NULL
GROUP BY day ORDER BY day;
```

The five products that sell best:

```sql
SELECT i.product_name, SUM(i.quantity_milli) / 1000 AS quantity, SUM(i.subtotal) AS total
FROM sale_items i
LEFT JOIN sale_events v ON v.sale_id = i.sale_id AND v.type = 'voided'
WHERE v.id IS NULL
GROUP BY i.product_id, i.product_name ORDER BY total DESC LIMIT 5;
```

What each customer owes. The debt is calculated, never stored:

```sql
SELECT c.name,
       COALESCE((SELECT SUM(s.total_amount) FROM sale_payments p JOIN sales s ON s.id = p.sale_id
                 LEFT JOIN sale_events v ON v.sale_id = s.id AND v.type = 'voided'
                 WHERE p.customer_id = c.id AND v.id IS NULL), 0)
     - COALESCE((SELECT SUM(d.amount) FROM debt_payments d WHERE d.customer_id = c.id), 0) AS debt
FROM customers c ORDER BY debt DESC;
```

What was bought from each supplier:

```sql
SELECT f.name, COUNT(p.id) AS purchases, COALESCE(SUM(p.total_amount), 0) AS total
FROM suppliers f LEFT JOIN purchases p ON p.supplier_id = f.id
GROUP BY f.id, f.name ORDER BY total DESC;
```

Products to buy again:

```sql
SELECT reference, name, current_stock_milli / 1000 AS stock, min_stock_milli / 1000 AS minimum, unit
FROM products WHERE archived_at IS NULL AND min_stock_milli > 0 AND current_stock_milli <= min_stock_milli;
```

## Test it

The tests that need MySQL are skipped without a test database. The Linux check on GitHub always runs them. By hand, use an
**empty test database**, never a real one:

```
CELLA_TEST_MYSQL_URL=jdbc:mysql://localhost:3306/cella_test?createDatabaseIfNotExist=true
CELLA_TEST_MYSQL_USER=root
CELLA_TEST_MYSQL_PASSWORD=...
```
