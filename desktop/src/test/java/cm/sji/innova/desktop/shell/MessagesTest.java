package cm.sji.innova.desktop.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Locale;
import org.junit.jupiter.api.Test;

class MessagesTest {
    @Test
    void everyShellKeyHasAText() {
        Messages messages = Messages.load(Locale.ENGLISH);
        for (String key : new FallbackMessages().keySet()) {
            assertFalse(messages.get(key, "x").isBlank(), key);
        }
        assertNotNull(messages.bundle());
    }

    @Test
    void placeholdersAreFilled() {
        Messages messages = Messages.load(Locale.ENGLISH);
        assertEquals(true, messages.get("shell.error.dataFolder", "C:\\data").contains("C:\\data"));
    }

    @Test
    void customerScreenHasEnglishAndFrenchLabels() {
        Messages english = Messages.load(Locale.ENGLISH);
        Messages french = Messages.load(Locale.FRENCH);
        assertEquals("Customers", english.get("shell.nav.customers"));
        assertEquals("Clients", french.get("shell.nav.customers"));
        for (String key : new String[] {"customers.title", "customers.totalOwed", "customers.add",
                "customers.edit", "customers.search", "customers.history.title",
                "customers.history.cancelled", "customers.repayment.title", "customers.repayment.amount",
                "customers.repayment.method", "customers.repayment.method.cash",
                "customers.repayment.method.momo", "customers.repayment.reference",
                "customers.repayment.review", "customers.repayment.currentDebt",
                "customers.repayment.projectedDebt", "customers.repayment.confirm",
                "customers.repayment.cancel", "customers.repayment.retry",
                "customers.repayment.refreshPending", "customers.repayment.resume",
                "customers.repayment.pendingInList", "customers.repayment.pending",
                "customers.repayment.otherPending", "customers.repayment.pendingOtherDevice",
                "customers.repayment.pendingOtherStaff", "customers.repayment.checking",
                "customers.repayment.saving", "customers.repayment.success",
                "customers.repayment.replayed", "customers.repayment.cleanupPending",
                "customers.repayment.uncertain", "customers.repayment.recoveryError",
                "customers.repayment.customerMissing", "customers.repayment.error.amount",
                "customers.repayment.error.reference", "customers.repayment.error.overDebt",
                "customers.repayment.error.review"}) {
            org.junit.jupiter.api.Assertions.assertFalse(english.get(key).isBlank(), key + " (English)");
            org.junit.jupiter.api.Assertions.assertFalse(french.get(key).isBlank(), key + " (French)");
        }
    }
}
