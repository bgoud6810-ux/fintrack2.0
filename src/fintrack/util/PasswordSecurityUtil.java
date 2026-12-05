package fintrack.util;

import fintrack.model.User;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * Enterprise cryptographic password hashing and verification utility.
 * Enforces PBKDF2-HMAC-SHA256 with 600,000 iterations for new credentials.
 * Explicitly rejects unsupported algorithms without silent fallback.
 */
public final class PasswordSecurityUtil {

    public static final String ALGORITHM_PBKDF2 = "PBKDF2WithHmacSHA256";
    public static final String ALGORITHM_SHA256_LEGACY = "SHA-256";

    public static final int DEFAULT_PBKDF2_ITERATIONS = 600_000;
    public static final int SALT_LENGTH_BYTES = 32;
    public static final int KEY_LENGTH_BITS = 256;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private PasswordSecurityUtil() {
    }

    /**
     * Generates a cryptographically secure 32-byte salt for VARBINARY(32) storage.
     */
    public static byte[] generateSalt() {
        byte[] salt = new byte[SALT_LENGTH_BYTES];
        SECURE_RANDOM.nextBytes(salt);
        return salt;
    }

    /**
     * Hashes a password using PBKDF2-HMAC-SHA256 with specified iterations and binary salt.
     *
     * @param password plain text password
     * @param salt raw 32-byte salt
     * @param iterations iteration count (minimum 600,000)
     * @return Base64 encoded hash string
     */
    public static String hashPbkdf2(char[] password, byte[] salt, int iterations) {
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("Password cannot be null or empty.");
        }
        if (salt == null || salt.length == 0) {
            throw new IllegalArgumentException("Salt cannot be null or empty.");
        }
        if (iterations <= 0) {
            throw new IllegalArgumentException("Iterations must be greater than zero.");
        }

        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS);
            SecretKeyFactory skf = SecretKeyFactory.getInstance(ALGORITHM_PBKDF2);
            byte[] hash = skf.generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new SecurityException("Cryptographic error while computing PBKDF2 hash: " + e.getMessage(), e);
        }
    }

    /**
     * Computes PBKDF2 hash using default 600,000 iterations.
     */
    public static String hashPbkdf2Default(char[] password, byte[] salt) {
        return hashPbkdf2(password, salt, DEFAULT_PBKDF2_ITERATIONS);
    }

    /**
     * Historical legacy single-pass SHA-256 hash computation.
     */
    public static String hashLegacySha256(String password, byte[] salt) {
        if (password == null || salt == null) {
            throw new IllegalArgumentException("Password and salt cannot be null.");
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            byte[] digest = md.digest(password.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new SecurityException("SHA-256 algorithm unavailable: " + e.getMessage(), e);
        }
    }

    /**
     * Verifies an entered password against a User entity's stored credentials.
     * Dispatches strictly on user's stored password_algorithm:
     * - "PBKDF2WithHmacSHA256": verifies via PBKDF2 with stored iterations and binary salt.
     * - "SHA-256": verifies via historical single-pass SHA-256.
     * - Other / Unknown: throws SecurityException without silent fallback.
     *
     * @param enteredPassword plaintext password to verify
     * @param user user entity containing stored hash, salt, algorithm, and iterations
     * @return true if password matches, false if incorrect
     * @throws SecurityException if the algorithm is unsupported or metadata is malformed
     */
    public static boolean verifyPassword(String enteredPassword, User user) {
        if (enteredPassword == null || user == null) {
            return false;
        }

        String storedHash = user.getPasswordHash();
        byte[] salt = user.getPasswordSalt();
        String algorithm = user.getPasswordAlgorithm();

        if (storedHash == null || storedHash.trim().isEmpty()) {
            throw new SecurityException("User record contains empty or null password hash.");
        }
        if (salt == null || salt.length == 0) {
            throw new SecurityException("User record contains empty or null password salt.");
        }
        if (algorithm == null || algorithm.trim().isEmpty()) {
            throw new SecurityException("User record contains undefined password algorithm.");
        }

        String trimmedAlgo = algorithm.trim();

        if (ALGORITHM_PBKDF2.equalsIgnoreCase(trimmedAlgo)) {
            int iterations = user.getPasswordIterations();
            if (iterations <= 0) {
                throw new SecurityException("Invalid iteration count (" + iterations + ") for PBKDF2.");
            }
            String computedHash = hashPbkdf2(enteredPassword.toCharArray(), salt, iterations);
            return MessageDigest.isEqual(storedHash.getBytes(StandardCharsets.UTF_8),
                    computedHash.getBytes(StandardCharsets.UTF_8));

        } else if (ALGORITHM_SHA256_LEGACY.equalsIgnoreCase(trimmedAlgo)) {
            String computedHash = hashLegacySha256(enteredPassword, salt);
            return MessageDigest.isEqual(storedHash.getBytes(StandardCharsets.UTF_8),
                    computedHash.getBytes(StandardCharsets.UTF_8));

        } else {
            // Strict security safeguard: NEVER silently fall back!
            throw new SecurityException("Unsupported or unrecognized password algorithm: '" + algorithm + "'. Verification rejected.");
        }
    }
}

