package com.ebay.cloud.reparo.db;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

import java.sql.Connection;
import org.apache.tomcat.jdbc.pool.DataSource;
import org.apache.tomcat.jdbc.pool.PoolProperties;

public class DBManagerNewDB {
	private static DBManagerNewDB s_instance = null;
	private static Initializable s_initializable = null;

    private DataSource m_datasource = null;

	public static DBManagerNewDB getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(DBManagerNewDB.class, Thread.currentThread().getStackTrace(),
                "DBManager New is not initialized!");
		}
		return s_instance;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
                    try {
					    s_instance = new DBManagerNewDB();
                    } catch (Exception e) {
                        throw new RuntimeException("Failure initializing DB Manager New", e);
                    }
				}

				protected void shutdown(final InitializationContext context) {
                    if (s_instance != null) {
                        s_instance.shutdown();
                    }
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}
    // use for test
	public static void setInstance(DBManagerNewDB ins){
		s_instance = ins;
	}
	public DBManagerNewDB() throws Exception {
        if (PaasContext.getBooleanProperty("dbmanager.enable", false)) {
            PoolProperties p = new PoolProperties();
            p.setUrl(PaasContext.getProperty("Jobsched.ds2.jdbcurl"));
            p.setDriverClassName(PaasContext.getProperty("Jobsched.ds.jdbcdriver"));
            p.setUsername(PaasContext.getProperty("Jobsched.ds2.jdbcuid"));
            p.setPassword(PaasContext.getProperty("Jobsched.ds2.jdbcpw"));
            p.setJmxEnabled(PaasContext.getBooleanProperty("Jobsched.ds.JmxEnable", false));
            p.setTestWhileIdle(PaasContext.getBooleanProperty("Jobsched.ds.TestWhileIdle", false));
            p.setTestOnBorrow(PaasContext.getBooleanProperty("Jobsched.ds.TestOnBorrow", true));
            p.setValidationQuery(PaasContext.getProperty("Jobsched.ds.jdbcvalidate", "SELECT 1"));
            p.setTestOnReturn(PaasContext.getBooleanProperty("Jobsched.ds.TestOnReturn", false));
            p.setMaxActive(PaasContext.getIntProperty("dbmanager.maxActive", 20));
            p.setMinIdle(PaasContext.getIntProperty("dbmanager.minIdle", 4));
            p.setInitialSize(PaasContext.getIntProperty("dbmanager.initialSize", 10));
            p.setMaxWait(PaasContext.getIntProperty("dbmanager.maxWait", 10000));
            p.setRemoveAbandonedTimeout(1800);
            p.setMinEvictableIdleTimeMillis(30000);
            p.setValidationInterval(30000);
            p.setTimeBetweenEvictionRunsMillis(30000);
            p.setLogAbandoned(true);
            p.setRemoveAbandoned(true);
            p.setJdbcInterceptors(
                "org.apache.tomcat.jdbc.pool.interceptor.ConnectionState;"+
                "org.apache.tomcat.jdbc.pool.interceptor.StatementFinalizer");
            m_datasource = new DataSource();
            m_datasource.setPoolProperties(p);
		    LOG.INFO(this, "DB Manager New initialized.");
        } else {
            LOG.INFO(this, "DB Manager New is not enabled.");
        }
	}

    public boolean isEnabled() {
        return (m_datasource != null);
    }

    public Connection getConnection() throws Exception {
        if (m_datasource != null) {
        	Connection conn = m_datasource.getConnection();
        	if(conn!=null) {
        		conn.setAutoCommit(true);
        	}
            return conn;
        }
        throw new Exception("DB Manager New not enabled.");
    }   

    public void shutdown() {
        try {
            if (m_datasource != null) {
                m_datasource.close();
                m_datasource = null;
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure stopping new db service.");
        }
    }
}
