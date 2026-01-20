package com.sodol.dscw.settings2;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.Reader;
import java.lang.invoke.MethodHandles;
import java.math.BigDecimal;
import java.net.URL;
import java.sql.Array;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Date;
import java.sql.NClob;
import java.sql.ParameterMetaData;
import java.sql.PreparedStatement;
import java.sql.Ref;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.RowId;
import java.sql.SQLException;
import java.sql.SQLXML;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.Calendar;
import java.util.TreeMap;

/**
 * PreparedStatement wrapper that logs SQL and bound parameters before execution.
 * Parameters are captured via set* methods and logged at TRACE level on execute.
 */
public class LoggingPreparedStatement extends LoggingStatement implements PreparedStatement {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final PreparedStatement ps;
    private final String sql;
    private final TreeMap<Integer, Object> params = new TreeMap<>();

    public LoggingPreparedStatement(PreparedStatement ps, String sql) {
        super(ps);
        this.ps = ps;
        this.sql = sql;
    }

    private void logExecution() {
        if (params.isEmpty()) {
            log.trace("SQL: {}", sql);
        } else {
            log.trace("SQL: {} | params: {}", sql, params);
        }
        params.clear();
    }

    // =========================================================================
    // Execute methods - log SQL + params
    // =========================================================================

    @Override
    public boolean execute() throws SQLException {
        logExecution();
        return ps.execute();
    }

    @Override
    public ResultSet executeQuery() throws SQLException {
        logExecution();
        return ps.executeQuery();
    }

    @Override
    public int executeUpdate() throws SQLException {
        logExecution();
        return ps.executeUpdate();
    }

    @Override
    public long executeLargeUpdate() throws SQLException {
        logExecution();
        return ps.executeLargeUpdate();
    }

    @Override
    public void addBatch() throws SQLException {
        log.trace("SQL batch add: {} | params: {}", sql, params);
        params.clear();
        ps.addBatch();
    }

    // =========================================================================
    // Parameter capture methods
    // =========================================================================

    @Override
    public void setNull(int parameterIndex, int sqlType) throws SQLException {
        params.put(parameterIndex, null);
        ps.setNull(parameterIndex, sqlType);
    }

    @Override
    public void setNull(int parameterIndex, int sqlType, String typeName) throws SQLException {
        params.put(parameterIndex, null);
        ps.setNull(parameterIndex, sqlType, typeName);
    }

    @Override
    public void setBoolean(int parameterIndex, boolean x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setBoolean(parameterIndex, x);
    }

    @Override
    public void setByte(int parameterIndex, byte x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setByte(parameterIndex, x);
    }

    @Override
    public void setShort(int parameterIndex, short x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setShort(parameterIndex, x);
    }

    @Override
    public void setInt(int parameterIndex, int x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setInt(parameterIndex, x);
    }

    @Override
    public void setLong(int parameterIndex, long x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setLong(parameterIndex, x);
    }

    @Override
    public void setFloat(int parameterIndex, float x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setFloat(parameterIndex, x);
    }

    @Override
    public void setDouble(int parameterIndex, double x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setDouble(parameterIndex, x);
    }

    @Override
    public void setBigDecimal(int parameterIndex, BigDecimal x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setBigDecimal(parameterIndex, x);
    }

    @Override
    public void setString(int parameterIndex, String x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setString(parameterIndex, x);
    }

    @Override
    public void setBytes(int parameterIndex, byte[] x) throws SQLException {
        params.put(parameterIndex, x != null ? "[" + x.length + " bytes]" : null);
        ps.setBytes(parameterIndex, x);
    }

    @Override
    public void setDate(int parameterIndex, Date x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setDate(parameterIndex, x);
    }

    @Override
    public void setDate(int parameterIndex, Date x, Calendar cal) throws SQLException {
        params.put(parameterIndex, x);
        ps.setDate(parameterIndex, x, cal);
    }

    @Override
    public void setTime(int parameterIndex, Time x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setTime(parameterIndex, x);
    }

    @Override
    public void setTime(int parameterIndex, Time x, Calendar cal) throws SQLException {
        params.put(parameterIndex, x);
        ps.setTime(parameterIndex, x, cal);
    }

    @Override
    public void setTimestamp(int parameterIndex, Timestamp x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setTimestamp(parameterIndex, x);
    }

    @Override
    public void setTimestamp(int parameterIndex, Timestamp x, Calendar cal) throws SQLException {
        params.put(parameterIndex, x);
        ps.setTimestamp(parameterIndex, x, cal);
    }

    @Override
    public void setObject(int parameterIndex, Object x, int targetSqlType) throws SQLException {
        params.put(parameterIndex, x);
        ps.setObject(parameterIndex, x, targetSqlType);
    }

    @Override
    public void setObject(int parameterIndex, Object x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setObject(parameterIndex, x);
    }

    @Override
    public void setObject(int parameterIndex, Object x, int targetSqlType, int scaleOrLength) throws SQLException {
        params.put(parameterIndex, x);
        ps.setObject(parameterIndex, x, targetSqlType, scaleOrLength);
    }

    // =========================================================================
    // Stream/Reader parameters - log as descriptive strings
    // =========================================================================

    @Override
    public void setAsciiStream(int parameterIndex, InputStream x, int length) throws SQLException {
        params.put(parameterIndex, "[AsciiStream " + length + " bytes]");
        ps.setAsciiStream(parameterIndex, x, length);
    }

    @Override
    public void setAsciiStream(int parameterIndex, InputStream x, long length) throws SQLException {
        params.put(parameterIndex, "[AsciiStream " + length + " bytes]");
        ps.setAsciiStream(parameterIndex, x, length);
    }

    @Override
    public void setAsciiStream(int parameterIndex, InputStream x) throws SQLException {
        params.put(parameterIndex, "[AsciiStream]");
        ps.setAsciiStream(parameterIndex, x);
    }

    @Override
    @Deprecated
    public void setUnicodeStream(int parameterIndex, InputStream x, int length) throws SQLException {
        params.put(parameterIndex, "[UnicodeStream " + length + " bytes]");
        ps.setUnicodeStream(parameterIndex, x, length);
    }

    @Override
    public void setBinaryStream(int parameterIndex, InputStream x, int length) throws SQLException {
        params.put(parameterIndex, "[BinaryStream " + length + " bytes]");
        ps.setBinaryStream(parameterIndex, x, length);
    }

    @Override
    public void setBinaryStream(int parameterIndex, InputStream x, long length) throws SQLException {
        params.put(parameterIndex, "[BinaryStream " + length + " bytes]");
        ps.setBinaryStream(parameterIndex, x, length);
    }

    @Override
    public void setBinaryStream(int parameterIndex, InputStream x) throws SQLException {
        params.put(parameterIndex, "[BinaryStream]");
        ps.setBinaryStream(parameterIndex, x);
    }

    @Override
    public void setCharacterStream(int parameterIndex, Reader reader, int length) throws SQLException {
        params.put(parameterIndex, "[CharacterStream " + length + " chars]");
        ps.setCharacterStream(parameterIndex, reader, length);
    }

    @Override
    public void setCharacterStream(int parameterIndex, Reader reader, long length) throws SQLException {
        params.put(parameterIndex, "[CharacterStream " + length + " chars]");
        ps.setCharacterStream(parameterIndex, reader, length);
    }

    @Override
    public void setCharacterStream(int parameterIndex, Reader reader) throws SQLException {
        params.put(parameterIndex, "[CharacterStream]");
        ps.setCharacterStream(parameterIndex, reader);
    }

    @Override
    public void setNCharacterStream(int parameterIndex, Reader value, long length) throws SQLException {
        params.put(parameterIndex, "[NCharacterStream " + length + " chars]");
        ps.setNCharacterStream(parameterIndex, value, length);
    }

    @Override
    public void setNCharacterStream(int parameterIndex, Reader value) throws SQLException {
        params.put(parameterIndex, "[NCharacterStream]");
        ps.setNCharacterStream(parameterIndex, value);
    }

    // =========================================================================
    // LOB parameters
    // =========================================================================

    @Override
    public void setRef(int parameterIndex, Ref x) throws SQLException {
        params.put(parameterIndex, "[Ref]");
        ps.setRef(parameterIndex, x);
    }

    @Override
    public void setBlob(int parameterIndex, Blob x) throws SQLException {
        params.put(parameterIndex, "[Blob]");
        ps.setBlob(parameterIndex, x);
    }

    @Override
    public void setBlob(int parameterIndex, InputStream inputStream, long length) throws SQLException {
        params.put(parameterIndex, "[Blob " + length + " bytes]");
        ps.setBlob(parameterIndex, inputStream, length);
    }

    @Override
    public void setBlob(int parameterIndex, InputStream inputStream) throws SQLException {
        params.put(parameterIndex, "[Blob]");
        ps.setBlob(parameterIndex, inputStream);
    }

    @Override
    public void setClob(int parameterIndex, Clob x) throws SQLException {
        params.put(parameterIndex, "[Clob]");
        ps.setClob(parameterIndex, x);
    }

    @Override
    public void setClob(int parameterIndex, Reader reader, long length) throws SQLException {
        params.put(parameterIndex, "[Clob " + length + " chars]");
        ps.setClob(parameterIndex, reader, length);
    }

    @Override
    public void setClob(int parameterIndex, Reader reader) throws SQLException {
        params.put(parameterIndex, "[Clob]");
        ps.setClob(parameterIndex, reader);
    }

    @Override
    public void setNClob(int parameterIndex, NClob value) throws SQLException {
        params.put(parameterIndex, "[NClob]");
        ps.setNClob(parameterIndex, value);
    }

    @Override
    public void setNClob(int parameterIndex, Reader reader, long length) throws SQLException {
        params.put(parameterIndex, "[NClob " + length + " chars]");
        ps.setNClob(parameterIndex, reader, length);
    }

    @Override
    public void setNClob(int parameterIndex, Reader reader) throws SQLException {
        params.put(parameterIndex, "[NClob]");
        ps.setNClob(parameterIndex, reader);
    }

    @Override
    public void setArray(int parameterIndex, Array x) throws SQLException {
        params.put(parameterIndex, "[Array]");
        ps.setArray(parameterIndex, x);
    }

    @Override
    public void setURL(int parameterIndex, URL x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setURL(parameterIndex, x);
    }

    @Override
    public void setRowId(int parameterIndex, RowId x) throws SQLException {
        params.put(parameterIndex, x);
        ps.setRowId(parameterIndex, x);
    }

    @Override
    public void setNString(int parameterIndex, String value) throws SQLException {
        params.put(parameterIndex, value);
        ps.setNString(parameterIndex, value);
    }

    @Override
    public void setSQLXML(int parameterIndex, SQLXML xmlObject) throws SQLException {
        params.put(parameterIndex, "[SQLXML]");
        ps.setSQLXML(parameterIndex, xmlObject);
    }

    // =========================================================================
    // Other PreparedStatement methods - delegate
    // =========================================================================

    @Override
    public void clearParameters() throws SQLException {
        params.clear();
        ps.clearParameters();
    }

    @Override
    public ResultSetMetaData getMetaData() throws SQLException {
        return ps.getMetaData();
    }

    @Override
    public ParameterMetaData getParameterMetaData() throws SQLException {
        return ps.getParameterMetaData();
    }
}
