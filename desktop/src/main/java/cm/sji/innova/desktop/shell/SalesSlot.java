package cm.sji.innova.desktop.shell;

import cm.sji.innova.core.customer.CustomerRepository;
import cm.sji.innova.core.customer.CustomerService;
import cm.sji.innova.core.persistence.SqliteCustomerRepository;
import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteProductFamilyRepository;
import cm.sji.innova.core.product.ProductFamilyService;
import cm.sji.innova.core.staff.StaffPermissions;
import cm.sji.innova.desktop.sales.PendingCancellationStore;
import cm.sji.innova.desktop.sales.PendingCheckoutStore;
import cm.sji.innova.desktop.sales.SalesPanel;

/** Connects the Sales screen to the shell's real services, shop, device and messages. */
public final class SalesSlot {
    private SalesSlot() { }

    public static SalesPanel create(AppContext context, Messages messages) {
        var families = new ProductFamilyService(new SqliteProductFamilyRepository(
                new SqliteDatabase(context.location().databaseFile())), context.products());
        SalesPanel panel = new SalesPanel(context.sales(), context.products(), families, context.stock(),
                context.shopId(), context.deviceId(),
                new PendingCheckoutStore(context.location().pendingCheckoutFile()), messages.bundle());
        CustomerRepository customers = new SqliteCustomerRepository(new SqliteDatabase(context.location().databaseFile()));
        panel.offerCredit(new CustomerService(context.user() == null ? customers : StaffPermissions.customers(customers, context.user())));
        // A cancellation names the person who made it, so it needs a signed-in owner.
        if (context.user() != null && context.canManage()) {
            panel.allowCancelling(context.user().id(), new PendingCancellationStore(context.location().pendingCancellationFile()));
        }
        return panel;
    }
}
