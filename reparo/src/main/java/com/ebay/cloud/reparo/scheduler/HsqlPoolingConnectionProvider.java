package com.ebay.cloud.reparo.scheduler;

import java.beans.PropertyVetoException;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import javax.sql.DataSource;

import org.apache.commons.dbutils.QueryRunner;
import org.apache.commons.dbutils.handlers.BeanListHandler;
import org.apache.commons.io.IOUtils;
import org.hsqldb.Trace;
import org.quartz.SchedulerException;
import org.quartz.utils.PoolingConnectionProvider;
import com.ebay.cloud.reparo.config.PaasContext;
import com.mchange.v2.c3p0.ComboPooledDataSource;

public class HsqlPoolingConnectionProvider implements PoolingConnectionProvider {
	static String dbDriver = "org.hsqldb.jdbcDriver";
	static String dbURL = "jdbc:hsqldb:mem:quatz";
	static String dbUser = "sa";
	static String dbPassword = "";
	static int maxConnections = PaasContext.getIntProperty("Jobsched.numThreads", 100) + 5;
	static String dbValidationQuery = "SELECT 1";
	static final int DEFAULT_DB_MAX_CACHED_STATEMENTS_PER_CONNECTION = 120;
	public static final String QUARTZ_HSQLDB_SQL = "scripts/quartz_hsqldb.sql";
	private final String m_tablePrefix;

	public HsqlPoolingConnectionProvider(/* String tableFilename, */String tablePrefix)
			throws SQLException, SchedulerException {
//		super(dbDriver, dbURL, dbUser, dbPassword, maxConnections, dbValidationQuery);
		initialize(
                dbDriver, dbURL, dbUser, dbPassword,
                maxConnections, DEFAULT_DB_MAX_CACHED_STATEMENTS_PER_CONNECTION, dbValidationQuery, false, 50, 0);
		
		if (tablePrefix == null) {
			throw new IllegalArgumentException("table prefix cannot be null");
		}

		// connect to the database.
		m_tablePrefix = tablePrefix;

	}
	
	private ComboPooledDataSource datasource;
	
	/**
     * Create the underlying C3PO ComboPooledDataSource with the 
     * default supported properties.
     * @throws SchedulerException
     */
    private void initialize(
            String dbDriver,
            String dbURL,
            String dbUser,
            String dbPassword,
            int maxConnections,
            int maxStatementsPerConnection,
            String dbValidationQuery,
            boolean validateOnCheckout,
            int idleValidationSeconds,
            int maxIdleSeconds) throws SQLException, SchedulerException {
        if (dbURL == null) {
            throw new SQLException(
                    "DBPool could not be created: DB URL cannot be null");
        }

        if (dbDriver == null) {
            throw new SQLException(
                    "DBPool '" + dbURL + "' could not be created: " +
                            "DB driver class name cannot be null!");
        }

        if (maxConnections < 0) {
            throw new SQLException(
                    "DBPool '" + dbURL + "' could not be created: " +
                            "Max connections must be greater than zero!");
        }


        datasource = new ComboPooledDataSource();
        try {
            datasource.setDriverClass(dbDriver);
        } catch (PropertyVetoException e) {
            throw new SchedulerException("Problem setting driver class name on datasource: " + e.getMessage(), e);
        }
        datasource.setJdbcUrl(dbURL);
        datasource.setUser(dbUser);
        datasource.setPassword(dbPassword);
        datasource.setMaxPoolSize(maxConnections);
        datasource.setMinPoolSize(1);
        datasource.setMaxIdleTime(maxIdleSeconds);
        datasource.setMaxStatementsPerConnection(maxStatementsPerConnection);

        if (dbValidationQuery != null) {
            datasource.setPreferredTestQuery(dbValidationQuery);
            if(!validateOnCheckout)
                datasource.setTestConnectionOnCheckin(true);
            else
                datasource.setTestConnectionOnCheckout(true);
            datasource.setIdleConnectionTestPeriod(idleValidationSeconds);
        }
    }
    
    
    public ComboPooledDataSource getDataSource() {
        return datasource;
    }

    public Connection getConnection() throws SQLException {
        return datasource.getConnection();
    }
    
    public void shutdown() throws SQLException {
        datasource.close();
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
		Statement st = null;
		ResultSet rs = null;

		st = getConnection().createStatement(); // statement objects can be
												// reused with

		try {
			rs = st.executeQuery(
					"Select LOCK_NAME from " + getTablePrefix() + "LOCKS where LOCK_NAME='MISFIRE_ACCESS'");
		} catch (SQLException e) {
			if (Math.abs(e.getErrorCode()) == Trace.TABLE_NOT_FOUND) {
				return false; // table not found
			} else {
				throw e;
			}
		}
		boolean result = false;
		if (rs.next()) {
			result = true;
		}
		st.close();
		return result;
	}

	// use for SQL commands CREATE, DROP, INSERT and UPDATE
	private void update(Connection conn, String expression) throws SQLException {
		Statement st = null;
		st = conn.createStatement(); // statements

		int i = st.executeUpdate(expression); // run the query
		if (i == -1) {
			throw new SQLException("db error : " + expression);
		}

		st.close();
	}

	// use for SQL commands SELECT
	public <T> List<T> query(Class<T> T, String sql, Object... params) throws SQLException {
		return new QueryRunner().query(getConnection(), sql, new BeanListHandler<T>(T), params);
	}

	public String getTablePrefix() {
		return m_tablePrefix;
	}

	

	@Override
	public void initialize() throws SQLException {
		// TODO Auto-generated method stub
		
	}
	

}
