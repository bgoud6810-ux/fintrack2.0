package fintrack.dao.jdbc;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;

/**
 * Common JDBC parameter mapping and result set parsing utilities.
 * Handles SQL NULL values cleanly and safely.
 */
public final class JdbcUtils {

    private JdbcUtils() {
    }

    public static void setNullableLong(PreparedStatement ps, int paramIndex, Long value) throws SQLException {
        if (value == null) {
            ps.setNull(paramIndex, Types.BIGINT);
        } else {
            ps.setLong(paramIndex, value);
        }
    }

    public static Long getNullableLong(ResultSet rs, String columnLabel) throws SQLException {
        long val = rs.getLong(columnLabel);
        return rs.wasNull() ? null : val;
    }

    public static void setNullableString(PreparedStatement ps, int paramIndex, String value) throws SQLException {
        if (value == null) {
            ps.setNull(paramIndex, Types.VARCHAR);
        } else {
            ps.setString(paramIndex, value);
        }
    }

    public static void setNullableTimestamp(PreparedStatement ps, int paramIndex, LocalDateTime ldt) throws SQLException {
        if (ldt == null) {
            ps.setNull(paramIndex, Types.TIMESTAMP);
        } else {
            ps.setTimestamp(paramIndex, Timestamp.valueOf(ldt));
        }
    }

    public static LocalDateTime getNullableLocalDateTime(ResultSet rs, String columnLabel) throws SQLException {
        Timestamp ts = rs.getTimestamp(columnLabel);
        return ts != null ? ts.toLocalDateTime() : null;
    }
}

