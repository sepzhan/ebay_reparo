package com.ebay.cloud.reparo.scheduler;

import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

import org.apache.commons.dbutils.QueryRunner;
import org.apache.commons.dbutils.handlers.BeanListHandler;
import org.apache.commons.dbutils.handlers.ScalarHandler;
import org.apache.commons.io.IOUtils;
import org.hsqldb.Trace;

import org.quartz.utils.ConnectionProvider;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class HsqlConnectionProvider implements ConnectionProvider {

	public static final String QUARTZ_HSQLDB_SQL = "scripts/quartz_hsqldb.sql";

	// private final String m_tableFilename;
	// private final File m_tableRootDir;
	private final String m_tablePrefix;

	private final Connection m_conn; // our connnection to the db - presist for
										// life of program

	@Override
	public void initialize() throws SQLException {
	}

	public HsqlConnectionProvider(/* String tableFilename, */String tablePrefix) throws SQLException {
		// if (tableFilename == null) {
		// throw new IllegalArgumentException("filename cannot be null");
		// }
		if (tablePrefix == null) {
			throw new IllegalArgumentException("table prefix cannot be null");
		}
		// m_tableFilename = tableFilename;
		// m_tableRootDir = new File(System.getProperty("user.dir", ".") +
		// "/iaassched");
		// m_tableRootDir.mkdirs(); // make sure directories exist

		// String fullPathToFile =
		// m_tableRootDir.getCanonicalPath()+"/"+m_tableFilename;

		// Load the HSQL Database Engine JDBC driver
		// hsqldb.jar should be in the class path or made part of the current
		// jar
		try {
			Class.forName("org.hsqldb.jdbcDriver");
		} catch (ClassNotFoundException e) {
			throw new RuntimeException("Expected HSQL driver class and could not find.");
		}

		// connect to the database.
		m_conn = getConnection();
		m_tablePrefix = tablePrefix;
	}

	public void initTables() throws SQLException {
		// get connection
		Connection conn = getConnection();
		try {

			// get DDL and split into individual statements
			// DdlGenerator gen = DdlFactory.getInstance();
			// String ddl = gen.getDdl(TypeEnum.HSQL, getTablePrefix());

			InputStream is = this.getClass().getClassLoader().getResourceAsStream(QUARTZ_HSQLDB_SQL);

			String ddl = IOUtils.toString(is);

			String[] ddlStmts = ddl.split(";");
			// for each statement, use update() as follows
			for (String stmt : ddlStmts) {
				update(conn, stmt);
			}
			update(conn, "COMMIT");
			update(conn, "CHECKPOINT");

		} catch (IOException e) {
			e.printStackTrace();
		} finally {
			conn.close();
		}
	}

	public boolean tablesExist() throws SQLException {
		// only throw exception if error, return true or false as appropriate
		try {
			String lockName = DBAccess.query(
					m_conn,
					"Select LOCK_NAME from " + getTablePrefix() + "LOCKS where LOCK_NAME='MISFIRE_ACCESS'",
					new ScalarHandler<String>());
			return lockName != null;
		} catch (SQLException e) {
			if (Math.abs(e.getErrorCode()) == Trace.TABLE_NOT_FOUND) {
				return false; // table not found
			} else {
				throw e;
			}
		}
	}

	// use for SQL commands CREATE, DROP, INSERT and UPDATE
	private void update(Connection conn, String expression) throws SQLException {
		int rowsUpdated = DBAccess.update(conn, expression);
		if (rowsUpdated == -1) {
			throw new SQLException("db error : " + expression);
		}
	}

	// use for SQL commands SELECT
	public <T> List<T> query(Class<T> T, String sql, Object... params) throws SQLException {
		return new QueryRunner().query(m_conn, sql, new BeanListHandler<T>(T), params);
	}

	@Override
	public Connection getConnection() throws SQLException {
		// connect to the database. This will load the db files and start the
		// database if it is not already running.
		Connection result = DriverManager.getConnection("jdbc:hsqldb:mem:quatz", // filenames
				"sa", // username
				"");
		result.setAutoCommit(false);
		return result;
	}

	@Override
	public void shutdown() throws SQLException {
		try {
			// db writes out to files and performs clean shuts down
			// otherwise there will be an unclean shutdown
			// when program ends
			int rowsUpdated = DBAccess.update(m_conn, "SHUTDOWN");
			if (rowsUpdated == -1) {
				LOG.WARN(this, "Error shutting down.  May be ok. db error : SHUTDOWN");
			}
			m_conn.close(); // if there are no other open connection
		} catch (Exception e) {
			LOG.WARN(this, "Error shutting down.  May be ok. " + e);
		}
	}

	public String getTablePrefix() {
		return m_tablePrefix;
	}

	// public void deleteFiles() {
	// File[] files = m_tableRootDir.listFiles(new FilenameFilter() {
	// @Override
	// public boolean accept(File dir, String fn) {
	// return fn.startsWith(m_tableFilename);
	// }
	//
	// });
	// for (File f : files) {
	// f.delete();
	// }
	// }
}
