package cm.sji.innova.desktop.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cm.sji.innova.core.customer.Customer;
import cm.sji.innova.core.persistence.SqliteDatabase;
import cm.sji.innova.core.persistence.SqliteStaffDirectory;
import cm.sji.innova.core.staff.PermissionDeniedException;
import cm.sji.innova.core.staff.StaffMember;
import cm.sji.innova.desktop.BackgroundWork;
import cm.sji.innova.desktop.customers.CustomersPanel;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CustomersShellIntegrationTest {
    @TempDir Path directory;

    @AfterEach void finishBackgroundWork() throws Exception { BackgroundWork.finish(); }

    @Test void cashierCanAddButCannotEditThroughSignedInAppContext() throws Exception {
        AppContext shop = AppContextLoader.load(new LocalAppData(directory.resolve("shop")));
        SqliteStaffDirectory staff = new SqliteStaffDirectory(new SqliteDatabase(shop.location().databaseFile()));
        StaffMember owner = staff.createOwner(shop.shopId(), "Awa", "4826").owner();
        StaffMember cashier = staff.addCashier(shop.shopId(), owner.id(), "Jean", "7391");
        AppContext ownerContext = AppContextLoader.signedIn(shop, owner);
        AppContext cashierContext = AppContextLoader.signedIn(shop, cashier);

        Customer customer = ownerContext.customers().create(shop.shopId(), "Nadia", null);
        Customer addedByCashier = cashierContext.customers().create(shop.shopId(), "Aminata", "690000001");
        assertEquals("Aminata", cashierContext.customers().find(shop.shopId(), addedByCashier.id()).orElseThrow().name());
        assertThrows(PermissionDeniedException.class,
                () -> cashierContext.customers().edit(customer, "Nadia M.", null));
        assertEquals("Nadia M.", ownerContext.customers().edit(customer, "Nadia M.", null).name());
    }

    @Test void ownerClientsRouteShowsEightVisibleEntriesAt960By600() throws Exception {
        AppContext shop = AppContextLoader.load(new LocalAppData(directory.resolve("shop")));
        StaffMember owner = new SqliteStaffDirectory(new SqliteDatabase(shop.location().databaseFile()))
                .createOwner(shop.shopId(), "Awa", "4826").owner();
        AppContext ownerContext = AppContextLoader.signedIn(shop, owner);
        AtomicReference<ShellPanel> shellRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            ShellPanel shell = new ShellPanel(Messages.load(Locale.FRENCH), shop.location(),
                    () -> ownerContext, () -> { });
            shell.showMain(ownerContext);
            shell.setSize(960, 600);
            shell.doLayout();
            layoutChildren(shell);
            JList<?> navigation = find(shell, JList.class);
            assertNotNull(navigation);
            assertEquals(8, navigation.getModel().getSize());
            assertTrue(java.util.stream.IntStream.range(0, navigation.getModel().getSize())
                    .mapToObj(index -> navigation.getModel().getElementAt(index).toString())
                    .anyMatch("Clients"::equals));
            Rectangle allRows = navigation.getCellBounds(0, navigation.getModel().getSize() - 1);
            assertNotNull(allRows);
            assertTrue(allRows.y + allRows.height <= navigation.getHeight(),
                    "All owner navigation entries must fit inside the visible navigation at 960x600");
            shell.selectScreen("customers");
            shellRef.set(shell);
        });

        ShellPanel shell = shellRef.get();
        shell.customersReady().toCompletableFuture().get(10, TimeUnit.SECONDS);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("customers", shell.selectedScreenId());
            assertNotNull(find(shell, CustomersPanel.class));
        });
    }

    private static void layoutChildren(Container parent) {
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) {
                container.doLayout();
                layoutChildren(container);
            }
        }
    }

    private static <T extends Component> T find(Component root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                T found = find(child, type);
                if (found != null) return found;
            }
        }
        return null;
    }
}
