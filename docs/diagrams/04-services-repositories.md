# UML service and repository class diagram

**Scope:** Who calls whom. Methods are shortened. Snapshot: `main`, 31 December 2026, database version 13.

```mermaid
classDiagram
    direction LR
    class ProductService {
        create(...) Product
        update(...) Product
        archive(shopId, productId) void
        list(shopId) List
    }
    class ProductRepository {
        <<interface>>
    }
    class SqliteProductRepository
    ProductService --> ProductRepository
    ProductRepository <|.. SqliteProductRepository
    SqliteProductRepository --> SqliteDatabase
    StaffPermissions ..> ProductRepository : wraps
    class StockService {
        receive(...) StockResult
        adjust(...) StockResult
        setMinimum(...) StockLevel
        history(shopId, productId) List
    }
    class StockRepository {
        <<interface>>
    }
    class SqliteStockRepository
    StockService --> StockRepository
    StockRepository <|.. SqliteStockRepository
    SqliteStockRepository --> SqliteDatabase
    StaffPermissions ..> StockRepository : wraps
    class SaleService {
        makeSale(...) SaleResult
        voidSale(...) VoidSaleResult
        listSaleStates(shopId) List
    }
    class SaleRepository {
        <<interface>>
    }
    class SqliteSaleRepository
    SaleService --> SaleRepository
    SaleRepository <|.. SqliteSaleRepository
    SqliteSaleRepository --> SqliteDatabase
    StaffPermissions ..> SaleRepository : wraps
    class CustomerService {
        create(...) Customer
        balance(shopId, customerId) long
        recordRepayment(...) RepaymentResult
    }
    class CustomerRepository {
        <<interface>>
    }
    class SqliteCustomerRepository
    CustomerService --> CustomerRepository
    CustomerRepository <|.. SqliteCustomerRepository
    SqliteCustomerRepository --> SqliteDatabase
    StaffPermissions ..> CustomerRepository : wraps
    class SupplierService {
        create(...) Supplier
        buy(...) Purchase
        purchases(shopId, supplierId) List
    }
    class SupplierRepository {
        <<interface>>
    }
    class SqliteSupplierRepository
    SupplierService --> SupplierRepository
    SupplierRepository <|.. SqliteSupplierRepository
    SqliteSupplierRepository --> SqliteDatabase
    StaffPermissions ..> SupplierRepository : wraps
    SaleService --> ProductRepository : reads prices
    class SqliteDatabase {
        SCHEMA_VERSION = 13
        open() Connection
        initialize() void
    }
    class StaffPermissions {
        products(all, member)
        stock(all, member)
        sales(all, member)
        customers(all, member)
        suppliers(all, member)
    }
```

A service depends on an **interface**, not on SQLite, so a rule can be tested with another repository.
`StaffPermissions` gives back the same interface with checks around it: a cashier who tries to cancel a sale is refused
there, even if a screen forgot to hide the button. A purchase and a sale change the stock inside their own transaction.

[SVG image](images/04-services-repositories.svg) · [Editable Mermaid source](sources/04-services-repositories.mmd) · [Diagram index](README.md)
