package cm.sji.innova.desktop.shell;

import cm.sji.innova.desktop.customers.CustomersPanel;

/** Connects the Customers screen to the signed-in customer's service, shop, permissions, and language. */
public final class CustomersSlot {
    private CustomersSlot() { }

    public static CustomersPanel create(AppContext context, Messages messages) {
        return new CustomersPanel(context.customers(), context.shopId(), context.canManage(), messages);
    }
}
