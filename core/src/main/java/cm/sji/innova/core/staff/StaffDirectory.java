package cm.sji.innova.core.staff;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

/** The people of one shop and how they sign in. Calls touch the database and are slow: keep them off the event thread. */
public interface StaffDirectory {
    /** Everyone, owner first, including people who no longer work here. */
    List<StaffMember> list(UUID shopId) throws SQLException;

    /** Creates the shop's one owner. @throws IllegalStateException if it already has one */
    OwnerAccess createOwner(UUID shopId, String name, String pin) throws SQLException;

    /** Checks a PIN. Wrong attempts are counted in the database, so restarting Cella does not reset them. */
    SignInResult signIn(UUID shopId, UUID memberId, String pin) throws SQLException;

    /** Gives the owner a new PIN and a new recovery code. @throws IllegalArgumentException if the code is wrong */
    OwnerAccess recoverOwner(UUID shopId, String recoveryCode, String newPin) throws SQLException;

    /** @throws PermissionDeniedException unless {@code ownerId} is this shop's owner; same for every method below */
    StaffMember addCashier(UUID shopId, UUID ownerId, String name, String pin) throws SQLException;

    /** Changes a cashier's PIN, or the owner's own. */
    void changePin(UUID shopId, UUID ownerId, UUID memberId, String newPin) throws SQLException;

    /** Stops a cashier signing in, or allows it again. Nobody is ever deleted: old sales name them. */
    void setActive(UUID shopId, UUID ownerId, UUID cashierId, boolean active) throws SQLException;

    /** Replaces the owner's recovery code, for example when the paper is lost. The old one stops working. */
    String newRecoveryCode(UUID shopId, UUID ownerId) throws SQLException;

    /** The recovery code exists only here: it is shown once and cannot be read back. */
    record OwnerAccess(StaffMember owner, String recoveryCode) { }

    /** Whether a PIN has 4 to 8 digits and is not one everybody tries first, such as 1111 or 1234. */
    static boolean acceptablePin(String pin) {
        if (pin == null || !pin.matches("[0-9]{4,8}")) return false;
        for (int step = -1; step <= 1; step++) {
            boolean run = true;
            for (int i = 1; i < pin.length(); i++) run &= pin.charAt(i) - pin.charAt(i - 1) == step;
            if (run) return false;
        }
        return true;
    }
}
