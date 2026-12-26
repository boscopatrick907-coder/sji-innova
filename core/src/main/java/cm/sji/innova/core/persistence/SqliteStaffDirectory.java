package cm.sji.innova.core.persistence;

import cm.sji.innova.core.staff.PermissionDeniedException;
import cm.sji.innova.core.staff.SecretHash;
import cm.sji.innova.core.staff.SignInResult;
import cm.sji.innova.core.staff.StaffDirectory;
import cm.sji.innova.core.staff.StaffMember;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** Each change checks and writes under one write lock, so two Cella windows cannot both win. */
public final class SqliteStaffDirectory implements StaffDirectory {
    static final int ATTEMPTS = 5;
    private static final Duration LONGEST_WAIT = Duration.ofMinutes(15);
    private static final String CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";    // no 0/O, 1/I/L
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SqliteDatabase database;
    private final Clock clock;

    public SqliteStaffDirectory(SqliteDatabase database) { this(database, Clock.systemUTC()); }

    SqliteStaffDirectory(SqliteDatabase database, Clock clock) {
        this.database = Objects.requireNonNull(database, "database");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @FunctionalInterface private interface Work<T> { T run(Connection connection) throws SQLException; }

    private <T> T write(Work<T> work) throws SQLException {
        try (var connection = database.open(); var statement = connection.createStatement()) {
            statement.execute("BEGIN IMMEDIATE");
            try {
                T result = work.run(connection);
                statement.execute("COMMIT");
                return result;
            } catch (SQLException | RuntimeException failure) {
                try { statement.execute("ROLLBACK"); }
                catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        }
    }

    @Override public List<StaffMember> list(UUID shopId) throws SQLException {
        try (var connection = database.open()) { return list(connection, shopId); }
    }

    private static List<StaffMember> list(Connection connection, UUID shopId) throws SQLException {
        try (var query = connection.prepareStatement(
                "SELECT * FROM staff WHERE shop_id = ? ORDER BY role = 'owner' DESC, created_at, id")) {
            query.setString(1, shopId.toString());
            List<StaffMember> members = new ArrayList<>();
            try (var rows = query.executeQuery()) { while (rows.next()) members.add(member(rows)); }
            return List.copyOf(members);
        }
    }

    private static StaffMember member(ResultSet row) throws SQLException {
        return new StaffMember(UUID.fromString(row.getString("id")), UUID.fromString(row.getString("shop_id")),
                row.getString("name"), StaffMember.Role.valueOf(row.getString("role").toUpperCase(Locale.ROOT)),
                row.getInt("active") == 1, Instant.parse(row.getString("created_at")));
    }

    private static StaffMember find(Connection connection, UUID shopId, UUID id) throws SQLException {
        return list(connection, shopId).stream().filter(member -> member.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Nobody with this ID works in this shop"));
    }

    private static void requireOwner(Connection connection, UUID shopId, UUID id) throws SQLException {
        if (list(connection, shopId).stream().noneMatch(member -> member.isOwner() && member.id().equals(id))) {
            throw new PermissionDeniedException("manage staff");
        }
    }

    private static String checkedPin(String pin) {
        if (!StaffDirectory.acceptablePin(pin)) throw new IllegalArgumentException("The PIN is too short or too easy to guess");
        return SecretHash.of(pin);
    }

    @Override public OwnerAccess createOwner(UUID shopId, String name, String pin) throws SQLException {
        String pinHash = checkedPin(pin);
        String code = newCode();
        String codeHash = SecretHash.of(plain(code));
        return write(connection -> {
            if (list(connection, shopId).stream().anyMatch(StaffMember::isOwner)) {
                throw new IllegalStateException("This shop already has an owner");
            }
            return new OwnerAccess(insert(connection, shopId, name, StaffMember.Role.OWNER, pinHash, codeHash), code);
        });
    }

    @Override public StaffMember addCashier(UUID shopId, UUID ownerId, String name, String pin) throws SQLException {
        String pinHash = checkedPin(pin);
        return write(connection -> {
            requireOwner(connection, shopId, ownerId);
            return insert(connection, shopId, name, StaffMember.Role.CASHIER, pinHash, null);
        });
    }

    private StaffMember insert(Connection connection, UUID shopId, String name, StaffMember.Role role,
                               String pinHash, String codeHash) throws SQLException {
        var member = new StaffMember(UUID.randomUUID(), shopId, name, role, true, clock.instant());
        // People pick their name on the sign-in page, so two must never look the same there.
        if (list(connection, shopId).stream().anyMatch(other -> other.name().equalsIgnoreCase(member.name()))) {
            throw new IllegalArgumentException("Someone in this shop already has this name");
        }
        try (var insert = connection.prepareStatement(
                "INSERT INTO staff (id, shop_id, name, role, pin_hash, recovery_hash, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            insert.setString(1, member.id().toString());
            insert.setString(2, shopId.toString());
            insert.setString(3, member.name());
            insert.setString(4, role.name().toLowerCase(Locale.ROOT));
            insert.setString(5, pinHash);
            insert.setString(6, codeHash);
            insert.setString(7, member.createdAt().toString());
            insert.executeUpdate();
        }
        return member;
    }

    @Override public SignInResult signIn(UUID shopId, UUID memberId, String pin) throws SQLException {
        return write(connection -> {
            StaffMember member = find(connection, shopId, memberId);
            if (!member.active()) throw new PermissionDeniedException("let this person sign in again");
            String hash;
            int failures;
            Instant lockedUntil;
            try (var query = connection.prepareStatement("SELECT pin_hash, failed_attempts, locked_until FROM staff WHERE id = ?")) {
                query.setString(1, memberId.toString());
                try (var row = query.executeQuery()) {
                    row.next();
                    hash = row.getString(1);
                    failures = row.getInt(2);
                    lockedUntil = row.getString(3) == null ? null : Instant.parse(row.getString(3));
                }
            }
            Instant now = clock.instant();
            // A wait longer than any Cella sets means the computer's clock was corrected: do not trust it.
            if (lockedUntil != null && now.isBefore(lockedUntil) && !lockedUntil.isAfter(now.plus(LONGEST_WAIT))) {
                return new SignInResult.Locked(Math.max(1, Duration.between(now, lockedUntil).toSeconds()));
            }
            if (SecretHash.matches(pin, hash)) {
                attempts(connection, memberId, 0, null);
                return new SignInResult.SignedIn(member);
            }
            failures++;
            if (failures < ATTEMPTS) {
                attempts(connection, memberId, failures, null);
                return new SignInResult.WrongPin(ATTEMPTS - failures);
            }
            // One minute, then two, four, eight, up to fifteen.
            Duration wait = Duration.ofMinutes(1L << Math.min(4, failures - ATTEMPTS));
            if (wait.compareTo(LONGEST_WAIT) > 0) wait = LONGEST_WAIT;
            attempts(connection, memberId, failures, now.plus(wait));
            return new SignInResult.Locked(wait.toSeconds());
        });
    }

    private static void attempts(Connection connection, UUID memberId, int failures, Instant lockedUntil) throws SQLException {
        try (var update = connection.prepareStatement("UPDATE staff SET failed_attempts = ?, locked_until = ? WHERE id = ?")) {
            update.setInt(1, failures);
            update.setString(2, lockedUntil == null ? null : lockedUntil.toString());
            update.setString(3, memberId.toString());
            update.executeUpdate();
        }
    }

    @Override public OwnerAccess recoverOwner(UUID shopId, String recoveryCode, String newPin) throws SQLException {
        String pinHash = checkedPin(newPin);
        String code = newCode();
        String codeHash = SecretHash.of(plain(code));
        return write(connection -> {
            StaffMember owner = list(connection, shopId).stream().filter(StaffMember::isOwner).findFirst()
                    .orElseThrow(() -> new IllegalStateException("This shop has no owner yet"));
            try (var query = connection.prepareStatement("SELECT recovery_hash FROM staff WHERE id = ?")) {
                query.setString(1, owner.id().toString());
                try (var row = query.executeQuery()) {
                    row.next();
                    if (!SecretHash.matches(plain(recoveryCode), row.getString(1))) {
                        throw new IllegalArgumentException("Wrong recovery code");
                    }
                }
            }
            setCode(connection, owner.id(), codeHash);
            setPin(connection, owner.id(), pinHash);
            return new OwnerAccess(owner, code);
        });
    }

    @Override public void changePin(UUID shopId, UUID ownerId, UUID memberId, String newPin) throws SQLException {
        String pinHash = checkedPin(newPin);
        write(connection -> {
            requireOwner(connection, shopId, ownerId);
            setPin(connection, find(connection, shopId, memberId).id(), pinHash);
            return null;
        });
    }

    @Override public String newRecoveryCode(UUID shopId, UUID ownerId) throws SQLException {
        String code = newCode();
        String codeHash = SecretHash.of(plain(code));
        return write(connection -> {
            requireOwner(connection, shopId, ownerId);
            setCode(connection, ownerId, codeHash);
            return code;
        });
    }

    private static void setCode(Connection connection, UUID ownerId, String codeHash) throws SQLException {
        try (var update = connection.prepareStatement("UPDATE staff SET recovery_hash = ? WHERE id = ?")) {
            update.setString(1, codeHash);
            update.setString(2, ownerId.toString());
            update.executeUpdate();
        }
    }

    private static void setPin(Connection connection, UUID memberId, String pinHash) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement("UPDATE staff SET pin_hash = ? WHERE id = ?")) {
            update.setString(1, pinHash);
            update.setString(2, memberId.toString());
            update.executeUpdate();
        }
        attempts(connection, memberId, 0, null);
    }

    @Override public void setActive(UUID shopId, UUID ownerId, UUID cashierId, boolean active) throws SQLException {
        write(connection -> {
            requireOwner(connection, shopId, ownerId);
            if (find(connection, shopId, cashierId).isOwner()) throw new IllegalArgumentException("The owner always keeps access");
            try (var update = connection.prepareStatement("UPDATE staff SET active = ? WHERE id = ?")) {
                update.setInt(1, active ? 1 : 0);
                update.setString(2, cashierId.toString());
                update.executeUpdate();
            }
            attempts(connection, cashierId, 0, null);
            return null;
        });
    }

    private static String newCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) code.append('-');
            code.append(CODE_LETTERS.charAt(RANDOM.nextInt(CODE_LETTERS.length())));
        }
        return code.toString();
    }

    /** The code as it is checked: case, spaces and dashes do not matter when typing it back. */
    private static String plain(String code) {
        return code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }
}
