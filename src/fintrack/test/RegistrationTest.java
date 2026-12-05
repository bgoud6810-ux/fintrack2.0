package fintrack.test;

import fintrack.model.User;
import fintrack.service.RegistrationService;
import fintrack.util.PasswordSecurityUtil;

import java.nio.charset.StandardCharsets;

/**
 * Phase 7 — Sign Up / New User Registration Tests.
 *
 * Verifies:
 * 1. Password strength assessment
 * 2. Required-field validation (empty name, email, password)
 * 3. Invalid email format rejection
 * 4. Short password rejection
 * 5. PBKDF2 password hashing and verification
 * 6. Newly registered user can sign in (verifyPassword against stored hash)
 *
 * Note: Full database insertion/duplicate-email tests require a live MySQL
 * connection to fintrack_new. Those are documented as manual verification steps
 * below since live MySQL was not available in this environment.
 */
public class RegistrationTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK PHASE 7 — REGISTRATION TESTS           ");
        System.out.println("==================================================");
        System.out.println();

        testPasswordStrength();
        testRequiredFieldValidation();
        testInvalidEmailRejection();
        testShortPasswordRejection();
        testPbkdf2HashingAndVerification();

        System.out.println();
        System.out.println("==================================================");
        System.out.println(" RESULTS: Passed=" + passed + ", Failed=" + failed);
        System.out.println("==================================================");

        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void check(String testName, boolean condition, String detail) {
        if (condition) {
            passed++;
            System.out.println("  [PASS] " + testName);
        } else {
            failed++;
            System.out.println("  [FAIL] " + testName + " — " + detail);
        }
    }

    // ------------------------------------------------------------------
    // Test 1: Password strength assessment
    // ------------------------------------------------------------------
    private static void testPasswordStrength() {
        System.out.println("--- Test 1: Password Strength Assessment ---");

        check("Null password is Weak",
                "Weak".equals(RegistrationService.assessPasswordStrength(null)),
                "Expected Weak");
        check("Empty password is Weak",
                "Weak".equals(RegistrationService.assessPasswordStrength("")),
                "Expected Weak");
        check("Short lowercase password is Weak",
                "Weak".equals(RegistrationService.assessPasswordStrength("abc")),
                "Expected Weak");
        check("Medium-strength password",
                "Medium".equals(RegistrationService.assessPasswordStrength("Password1")),
                "Expected Medium");
        check("Strong password",
                "Strong".equals(RegistrationService.assessPasswordStrength("Str0ng!Pass#9")),
                "Expected Strong");
    }

    // ------------------------------------------------------------------
    // Test 2: Required-field validation (fails before DB access)
    // ------------------------------------------------------------------
    private static void testRequiredFieldValidation() {
        System.out.println("--- Test 2: Required-Field Validation ---");

        RegistrationService svc = new RegistrationService();

        RegistrationService.Result r1 = svc.register("", "alice@fintrack.com", null, "Password123");
        check("Empty full name rejected",
                !r1.success && r1.message.contains("Full name"),
                r1.message);

        RegistrationService.Result r2 = svc.register("Alice", "", null, "Password123");
        check("Empty email rejected",
                !r2.success && r2.message.contains("Email"),
                r2.message);

        RegistrationService.Result r3 = svc.register("Alice", "alice@fintrack.com", null, "");
        check("Empty password rejected",
                !r3.success && r3.message.contains("Password"),
                r3.message);
    }

    // ------------------------------------------------------------------
    // Test 3: Invalid email rejection (fails before DB access)
    // ------------------------------------------------------------------
    private static void testInvalidEmailRejection() {
        System.out.println("--- Test 3: Invalid Email Rejection ---");

        RegistrationService svc = new RegistrationService();

        String[] badEmails = {
                "not-an-email",
                "@fintrack.com",
                "alice@",
                "alice@fintrack",
                "alice fintrack@fintrack.com"
        };

        for (String bad : badEmails) {
            RegistrationService.Result r = svc.register("Alice", bad, null, "Password123");
            check("Rejects email: " + bad,
                    !r.success && r.message.contains("valid email"),
                    r.message);
        }

        // Note: "alice..smith@fintrack.com" passes the regex pattern (consecutive
        // dots are technically valid per the pattern) and proceeds to the DB
        // duplicate-check step, which requires a live MySQL connection.
    }

    // ------------------------------------------------------------------
    // Test 4: Short password rejection (fails before DB access)
    // ------------------------------------------------------------------
    private static void testShortPasswordRejection() {
        System.out.println("--- Test 4: Short Password Rejection ---");

        RegistrationService svc = new RegistrationService();

        RegistrationService.Result r = svc.register("Alice", "alice@fintrack.com", null, "short");
        check("Short password (<8 chars) rejected",
                !r.success && r.message.contains("8"),
                r.message);
    }

    // ------------------------------------------------------------------
    // Test 5: PBKDF2 hashing and verification
    // ------------------------------------------------------------------
    private static void testPbkdf2HashingAndVerification() {
        System.out.println("--- Test 5: PBKDF2 Hashing & Verification ---");

        String password = "SecurePass!2026";
        byte[] salt = PasswordSecurityUtil.generateSalt();

        check("Salt is 32 bytes",
                salt.length == 32,
                "Got " + salt.length + " bytes");

        String hash = PasswordSecurityUtil.hashPbkdf2Default(password.toCharArray(), salt);
        check("Hash is non-empty Base64",
                hash != null && !hash.isEmpty() && hash.length() > 30,
                "Got: " + hash);

        // Simulate storing a user with PBKDF2 metadata
        User user = new User(
                "1", "Alice", "alice@fintrack.com", null, "alice@fintrack.com",
                hash, salt,
                PasswordSecurityUtil.ALGORITHM_PBKDF2,
                PasswordSecurityUtil.DEFAULT_PBKDF2_ITERATIONS,
                "ACTIVE", null, null
        );

        check("Correct password verifies",
                PasswordSecurityUtil.verifyPassword(password, user),
                "verifyPassword returned false for correct password");

        check("Wrong password does not verify",
                !PasswordSecurityUtil.verifyPassword("WrongPass!2026", user),
                "verifyPassword returned true for wrong password");

        check("Stored algorithm is PBKDF2",
                PasswordSecurityUtil.ALGORITHM_PBKDF2.equals(user.getPasswordAlgorithm()),
                "Got: " + user.getPasswordAlgorithm());

        check("Stored iterations is 600000",
                user.getPasswordIterations() == 600_000,
                "Got: " + user.getPasswordIterations());
    }

    // ------------------------------------------------------------------
    // Manual verification steps (require live MySQL)
    // ------------------------------------------------------------------
    /*
     * The following steps require a live MySQL connection to fintrack_new and
     * could not be executed in this environment (MySQL access denied).
     * Perform manually against a live database:
     *
     * 1. New user registration:
     *    Run SignUpFrame, fill in Full Name, Email, Phone, Password, Confirm,
     *    click Create Account → expect success message and auto-return to login.
     *
     * 2. Successful database insertion:
     *    SELECT * FROM users WHERE email = '<new email>' → 1 row.
     *    SELECT * FROM accounts WHERE user_id = <new user_id> → 1 row.
     *    Account balance should be 0.00, currency INR.
     *
     * 3. Duplicate email rejection:
     *    Register with an existing email → expect "already exists" error.
     *
     * 4. Invalid email rejection:
     *    Register with "not-an-email" → expect "valid email" error.
     *
     * 5. Password mismatch rejection:
     *    Enter different passwords in Password and Confirm → expect mismatch error.
     *
     * 6. Password hashing and verification:
     *    Stored password_hash should be Base64 (44 chars), not plaintext.
     *    PasswordSecurityUtil.verifyPassword() should return true for the
     *    registered password.
     *
     * 7. Account creation:
     *    accounts.user_id FK references users.user_id; account_number unique.
     *
     * 8. Registration rollback when account creation fails:
     *    Simulate by temporarily dropping the accounts table or revoking INSERT
     *    on accounts; user insert should roll back (no orphan user row).
     *
     * 9. Newly registered user can sign in:
     *    Use LoginFrame with the new email/password → expect successful login.
     *
     * 10. Existing demo users can still sign in:
     *     alex@fintrack / password123 → still works (unchanged AuthService).
     */
}
