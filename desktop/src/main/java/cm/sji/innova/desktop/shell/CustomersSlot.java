package cm.sji.innova.desktop.shell;

import cm.sji.innova.desktop.customers.CustomersPanel;
import cm.sji.innova.desktop.customers.FilePendingRepaymentStore;

/** Connects the Customers screen to the signed-in customer's service, shop, permissions, and language. */
public final class CustomersSlot {
    private CustomersSlot() { }

    public static CustomersPanel create(AppContext context, Messages messages) {
        var pending = new FilePendingRepaymentStore(
                context.location().directory().resolve("pending-repayment.properties"));
        return new CustomersPanel(context.customers(), context.shopId(), context.canManage(), context.deviceId(),
                context.user() == null ? null : context.user().id(), pending, messages);
    }
}
