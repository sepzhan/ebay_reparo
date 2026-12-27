package com.ebay.cloud.reparo.net;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.TimerTask;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.jolbox.bonecp.BoneCP;
import com.jolbox.bonecp.BoneCPConfig;
import com.jolbox.bonecp.Statistics;

public class NetDbConnPool {

	/**
	 * @see <a href= "http://jolbox.com/index.html?page=http://jolbox.com/benchmarks.html">BoneCP</a>
	 */
	private static BoneCP connectionPool = null;

	private static NetDbConnPool s_instance = null;

	public static NetDbConnPool getInstance() {
		if (s_instance == null) {
			try {
				s_instance = new NetDbConnPool();
			} catch (Throwable t) {
				return null;
			}
		}
		return s_instance;
	}

	public Connection getConnection() {
        if (connectionPool == null) {
            return null;
        }

		try {
			return connectionPool.getConnection();
		} catch (SQLException e) {
			LOG.ERROR(this, e, "Error Occured While Returning Connection");
			return null;
		}
	}

	private NetDbConnPool() throws Exception {
		try {
			init();
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error Occured While Initializing NetDb Connection Pool");
		}
	}

	public String showConnections() {
        if (connectionPool == null) {
            return null;
        }
		Statistics stats = connectionPool.getStatistics();
		return "# Of Free Connections : " + stats.getTotalFree() + ", # of Leased Connections: " + stats.getTotalLeased();
	}

	@SuppressWarnings("unused")
	private TimerTask t = new TimerTask() {
		@Override
		public void run() {
			LOG.DEBUG(this, showConnections());
		}
	};

	private void init() throws Exception {
		try {
			Class.forName("com.mysql.jdbc.Driver");
			BoneCPConfig config = new BoneCPConfig();
			config.setJdbcUrl(PaasContext.getProperty("netdb.ds.jdbcurl"));
			config.setUsername(PaasContext.getProperty("netdb.ds.jdbcuid"));
			config.setPassword(PaasContext.getProperty("netdb.ds.jdbcpw"));
			config.setMinConnectionsPerPartition(5);
			config.setMaxConnectionsPerPartition(Integer.parseInt(PaasContext.getProperty("netdb.ds.connsize", "10")));

			connectionPool = new BoneCP(config);

			LOG.DEBUG(this, "Succesfully Initialized NetDb Connection Pool. MinConnections: " + 
                config.getMinConnectionsPerPartition() + 
                ", MaxConnections: " + config.getMaxConnectionsPerPartition());
			LOG.DEBUG(this, showConnections());
		} catch (Exception e) {
			throw e;
		}
	}

}
