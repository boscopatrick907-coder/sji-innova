package cm.sji.innova.core.staff;

import cm.sji.innova.core.customer.*;
import cm.sji.innova.core.product.Product;
import cm.sji.innova.core.product.ProductRepository;
import cm.sji.innova.core.sale.*;
import cm.sji.innova.core.stock.*;
import cm.sji.innova.core.supplier.*;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What a signed-in person may do, applied below the screens: a hidden button is a convenience, this is the
 * rule. The owner may do everything. A cashier sells, reads products and stock without buying prices, and
 * receives deliveries. Suppliers and purchases are the owner's.
 */
public final class StaffPermissions {
    private StaffPermissions() { }

    private static void ownerOnly(StaffMember member, String action) {
        if (!member.isOwner()) throw new PermissionDeniedException(action);
    }

    private static void sameShop(StaffMember member, UUID shopId) {
        if (!member.shopId().equals(shopId)) {
            throw new IllegalArgumentException("Staff member cannot access another shop's records");
        }
    }

    public static ProductRepository products(ProductRepository all, StaffMember member) {
        return new ProductRepository() {
            private List<Product> visible(List<Product> products) {
                return member.isOwner() ? products : products.stream()
                        .map(StaffPermissions::withoutBuyingPrice).toList();
            }

            @Override public void insert(Product product) throws SQLException {
                ownerOnly(member, "add products");
                all.insert(product);
            }

            @Override public Product insertAndReturn(Product product) throws SQLException {
                ownerOnly(member, "add products");
                return all.insertAndReturn(product);
            }

            @Override public Product update(Product edited) throws SQLException {
                ownerOnly(member, "edit products");
                return all.update(edited);
            }

            @Override public void setArchived(UUID shopId, UUID productId, boolean archived) throws SQLException {
                ownerOnly(member, "archive products");
                all.setArchived(shopId, productId, archived);
            }

            @Override public List<Product> findByShop(UUID shopId) throws SQLException {
                return visible(all.findByShop(shopId));
            }

            @Override public List<Product> findArchived(UUID shopId) throws SQLException {
                return visible(all.findArchived(shopId));
            }
        };
    }

    private static Product withoutBuyingPrice(Product p) {
        return new Product(p.id(), p.shopId(), p.name(), p.unitPrice(), p.createdAt(), p.updatedAt(), p.version(),
                p.modelReference(), null, p.category(), p.unit(), p.specifications(), p.familyId(), p.reference());
    }

    public static StockRepository stock(StockRepository all, StaffMember member) {
        return new StockRepository() {
            @Override public StockResult record(StockMovement movement) throws SQLException {
                if (movement.type() != StockMovement.Type.DELIVERY) ownerOnly(member, "correct stock");
                return all.record(movement);
            }

            @Override public StockLevel setMinimum(UUID shopId, UUID productId, long minimumMilli) throws SQLException {
                ownerOnly(member, "change minimum stock");
                return all.setMinimum(shopId, productId, minimumMilli);
            }

            @Override public StockLevel current(UUID shopId, UUID productId) throws SQLException {
                return all.current(shopId, productId);
            }

            @Override public List<StockLevel> list(UUID shopId) throws SQLException {
                return all.list(shopId);
            }

            @Override public List<StockMovement> history(UUID shopId, UUID productId) throws SQLException {
                return all.history(shopId, productId);
            }
        };
    }

    public static SaleRepository sales(SaleRepository all, StaffMember member) {
        return new SaleRepository() {
            @Override public SaleResult recordSale(Sale sale) throws SQLException {
                sameShop(member, sale.shopId());
                return all.recordSale(sale);
            }

            @Override public SaleResult recordSale(Sale sale, CashSaleRequest request) throws SQLException {
                sameShop(member, request.shopId());
                return all.recordSale(sale, request);
            }

            @Override public SaleResult recordSale(Sale sale, SaleCheckoutRequest request) throws SQLException {
                sameShop(member, request.shopId());
                return all.recordSale(sale, request);
            }

            @Override public Optional<Payment> findPayment(UUID shopId, UUID saleId) throws SQLException {
                sameShop(member, shopId);
                return all.findPayment(shopId, saleId);
            }

            @Override public VoidSaleResult voidSale(VoidSaleRequest request) throws SQLException {
                sameShop(member, request.shopId());
                ownerOnly(member, "cancel sales");
                if (!request.performedBy().equals(member.id())) {
                    throw new IllegalArgumentException("A cancellation must name the person who is signed in");
                }
                return all.voidSale(request);
            }

            @Override public Optional<Sale> findById(UUID shopId, UUID saleId) throws SQLException {
                sameShop(member, shopId);
                return all.findById(shopId, saleId);
            }

            @Override public List<Sale> listByShop(UUID shopId) throws SQLException {
                sameShop(member, shopId);
                return all.listByShop(shopId);
            }

            @Override public Optional<SaleState> findStateById(UUID shopId, UUID saleId) throws SQLException {
                sameShop(member, shopId);
                return all.findStateById(shopId, saleId);
            }

            @Override public List<SaleState> listStatesByShop(UUID shopId) throws SQLException {
                sameShop(member, shopId);
                return all.listStatesByShop(shopId);
            }

            @Override public List<SaleEvent> listEvents(UUID shopId, UUID saleId) throws SQLException {
                sameShop(member, shopId);
                return all.listEvents(shopId, saleId);
            }

            @Override public List<SaleAuditRecord> listAuditRecords(UUID shopId, UUID saleId) throws SQLException {
                sameShop(member, shopId);
                return all.listAuditRecords(shopId, saleId);
            }
        };
    }

    public static CustomerRepository customers(CustomerRepository all, StaffMember member) {
        return new CustomerRepository() {
            @Override public Customer insert(Customer customer) throws SQLException {
                sameShop(member, customer.shopId());
                return all.insert(customer);
            }

            @Override public Customer update(Customer original, Customer edited) throws SQLException {
                sameShop(member, original.shopId());
                ownerOnly(member, "edit customers");
                return all.update(original, edited);
            }

            @Override public List<Customer> list(UUID shopId) throws SQLException {
                sameShop(member, shopId);
                return all.list(shopId);
            }

            @Override public Optional<Customer> find(UUID shopId, UUID customerId) throws SQLException {
                sameShop(member, shopId);
                return all.find(shopId, customerId);
            }

            @Override public long balance(UUID shopId, UUID customerId) throws SQLException {
                sameShop(member, shopId);
                return all.balance(shopId, customerId);
            }

            @Override public List<CustomerHistoryEntry> history(UUID shopId, UUID customerId) throws SQLException {
                sameShop(member, shopId);
                return all.history(shopId, customerId);
            }

            @Override public List<DebtPayment> listRepayments(UUID shopId) throws SQLException {
                sameShop(member, shopId);
                return all.listRepayments(shopId);
            }

            @Override public RepaymentResult recordRepayment(DebtPayment payment) throws SQLException {
                sameShop(member, payment.shopId());
                if (!payment.performedBy().equals(member.id())) {
                    throw new IllegalArgumentException("A repayment must name the person who is signed in");
                }
                return all.recordRepayment(payment);
            }
        };
    }

    /** Only the owner: suppliers show buying prices, which a cashier never sees. */
    public static SupplierRepository suppliers(SupplierRepository all, StaffMember member) {
        return new SupplierRepository() {
            private void allowed(UUID shopId) {
                sameShop(member, shopId);
                ownerOnly(member, "manage suppliers");
            }

            @Override public Supplier insert(Supplier supplier) throws SQLException {
                allowed(supplier.shopId());
                return all.insert(supplier);
            }

            @Override public Supplier update(Supplier original, Supplier edited) throws SQLException {
                allowed(original.shopId());
                return all.update(original, edited);
            }

            @Override public List<SupplierSummary> list(UUID shopId) throws SQLException {
                allowed(shopId);
                return all.list(shopId);
            }

            @Override public Purchase record(PurchaseRequest request) throws SQLException {
                allowed(request.shopId());
                return all.record(request);
            }

            @Override public List<Purchase> purchases(UUID shopId, UUID supplierId) throws SQLException {
                allowed(shopId);
                return all.purchases(shopId, supplierId);
            }
        };
    }
}