package cm.sji.innova.core.staff;

/** The signed-in person may not do this; only the owner may. Nothing was saved. */
public final class PermissionDeniedException extends IllegalStateException {
    public PermissionDeniedException(String action) { super("Only the owner can " + action); }
}
