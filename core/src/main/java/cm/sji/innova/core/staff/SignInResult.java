package cm.sji.innova.core.staff;

/** The answer to one PIN attempt. */
public sealed interface SignInResult {
    record SignedIn(StaffMember member) implements SignInResult { }
    record WrongPin(int attemptsLeft) implements SignInResult { }
    /** Too many wrong PINs: even the right one is refused until the wait is over. */
    record Locked(long secondsLeft) implements SignInResult { }
}
