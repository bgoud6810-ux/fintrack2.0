package fintrack.dao.jdbc;

/**
 * Utility for converting and strictly validating numeric BIGINT identifiers
 * across the Java String domain model and MySQL BIGINT database boundary.
 *
 * Guarantees that:
 * 1. String IDs are converted to numeric BIGINT values only at the DAO boundary.
 * 2. Malformed, non-numeric, zero, negative, or overflow IDs are explicitly rejected
 *    instead of being silently converted.
 */
public final class IdConverter {

    private IdConverter() {
        // Prevent instantiation
    }

    /**
     * Converts a required String ID to a positive long BIGINT value.
     * Rejects null, blank, non-numeric, zero, negative, or overflow values.
     *
     * @param id String representation of the ID
     * @param fieldName Descriptive field name for error reporting
     * @return parsed positive long value
     * @throws IllegalArgumentException if the ID is malformed or invalid
     */
    public static long toLong(String id, String fieldName) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("Field '" + fieldName + "' cannot be null or empty.");
        }
        String trimmed = id.trim();
        try {
            long val = Long.parseLong(trimmed);
            if (val <= 0) {
                throw new IllegalArgumentException("Field '" + fieldName + "' must be a positive numeric ID (got: " + id + ").");
            }
            return val;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Field '" + fieldName + "' must be a valid numeric BIGINT (got: '" + id + "').", e);
        }
    }

    /**
     * Converts a nullable String ID to a Long BIGINT value.
     * If the ID is null or blank, returns null.
     * If non-empty, strictly validates that it is a positive numeric BIGINT.
     *
     * @param id String representation of the ID or null
     * @param fieldName Descriptive field name for error reporting
     * @return parsed positive Long value or null
     * @throws IllegalArgumentException if a non-null ID is malformed
     */
    public static Long toNullableLong(String id, String fieldName) {
        if (id == null || id.trim().isEmpty()) {
            return null;
        }
        return toLong(id, fieldName);
    }

    /**
     * Converts a numeric long BIGINT database value to String representation.
     */
    public static String toString(long id) {
        return String.valueOf(id);
    }

    /**
     * Converts a nullable Long BIGINT database value to String representation or null.
     */
    public static String toNullableString(Long id) {
        return id != null ? String.valueOf(id) : null;
    }
}

