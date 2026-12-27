package com.ebay.cloud.reparo.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import org.apache.commons.dbutils.QueryRunner;
import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.dbutils.handlers.BeanListHandler;
import org.apache.commons.dbutils.handlers.ScalarHandler;
import com.ebay.cloud.reparo.net.NetDbConnPool;
import com.ebay.cloud.reparo.util.LOG;

public class DBAccess {
	private static Callable<Connection> retrieveConnection;

	public static void setRetrieveConnection(Callable<Connection> retrieveConnection) {
		DBAccess.retrieveConnection = retrieveConnection;
	}

	private static Connection getConnection() throws Exception {
		if (retrieveConnection != null) {
			return retrieveConnection.call();
		}
		return DBManager.getInstance().getConnection();
	}
	
	private static Connection getConnectionNewDB() throws Exception {
		Connection conn = DBManagerNewDB.getInstance().getConnection();
		if(conn!=null) {
			conn.setAutoCommit(true);
		}
		return conn;
	}

	private static Connection getConnectionNetDB() throws Exception {
		NetDbConnPool pool = NetDbConnPool.getInstance();
		return pool == null ? null : pool.getConnection();
	}

	public static int update(String sql, Object... params) {
		int rowsUpdated = 0;
		Connection conn = null;
		try {
			conn = getConnection();
			rowsUpdated = update(conn, sql, params);
		}  catch (Exception e) {
			LOG.ERROR(DBAccess.class, e,e.getMessage());
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					LOG.ERROR(DBAccess.class,e,"exception when update sql data");
				}
			}
		}
		return rowsUpdated;
	}
	
	public static int updateNewDB(String sql, Object... params) {
		int rowsUpdated = 0;
		Connection conn = null;
		try {
			conn = getConnectionNewDB();
			rowsUpdated = update(conn, sql, params);
		}  catch (Exception e) {
			LOG.ERROR(DBAccess.class, e,e.getMessage());
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					LOG.ERROR(DBAccess.class,e,"exception when update sql data");
				}
			}
		}
		return rowsUpdated;
	}
	
	
	public static int updateNewDB2(String sql) {
		int rowsUpdated = 0;
		Connection connection = null;
		Statement batchStmt = null;
		try {
			connection = getConnectionNewDB();			
			connection.setAutoCommit(true);
			batchStmt = connection.createStatement();
			rowsUpdated = batchStmt.executeUpdate(sql);		
			//connection.commit();				
		} catch (Exception e) {				
			LOG.ERROR(DBAccess.class, e,e.getMessage());
		} finally {
			if (null != connection) {
				try {
					connection.close();
				} catch (SQLException ignore) {
				}
			}
			if (null != batchStmt) {
				try {
					batchStmt.close();
				} catch (SQLException ignore) {
				}
			}
		}
		return rowsUpdated;
	}

	public static int update(Connection conn, String sql, Object... params) throws SQLException {
		return new QueryRunner().update(conn, sql, params);
	}

	public static Number insertAndReturnGeneratedKey(String sql, Object... params) throws Exception {
		Connection conn = null;
		try {
			conn = getConnection();
			return new QueryRunner().insert(conn, sql, new ScalarHandler<Number>(), params);
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					LOG.ERROR(DBAccess.class, e, "exception when closing insert connection");
				}
			}
		}
	}

	public static int[] batch(String sql, Object[][] params) {
		int[] rowsUpdated = new int[0];
		Connection conn = null;
		try {
			conn = getConnection();
			rowsUpdated = batch(conn, sql, params);
		} catch (Exception e) {
			LOG.ERROR(DBAccess.class, e, e.getMessage());
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					LOG.ERROR(DBAccess.class, e, "exception when batch update sql data");
				}
			}
		}
		return rowsUpdated;
	}

	public static int[] batchNewDB(String sql, Object[][] params) {
		int[] rowsUpdated = new int[0];
		Connection conn = null;
		try {
			conn = getConnectionNewDB();
			rowsUpdated = batch(conn, sql, params);
		} catch (Exception e) {
			LOG.ERROR(DBAccess.class, e, e.getMessage());
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					LOG.ERROR(DBAccess.class, e, "exception when batch update sql data");
				}
			}
		}
		return rowsUpdated;
	}

	public static int[] batch(Connection conn, String sql, Object[][] params) throws SQLException {
		return new QueryRunner().batch(conn, sql, params);
	}

	public static <T> List<T> query(Class<T> T, String sql, Object... params) {
		List<T> resultSet = new ArrayList<T>();
		Connection conn = null;
		try {
			conn = getConnection();
			resultSet = query(T, conn, sql, params);
		} catch (SQLException e) {
			e.printStackTrace();
		} catch (Exception e) {
			e.printStackTrace();
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					e.printStackTrace();
				}
			}
		}
		return resultSet;
	}

	public static <T> T query(ResultSetHandler<T> handler, String sql, Object... params) {
		T resultSet = null;
		Connection conn = null;
		try {
			conn = getConnection();
			resultSet = query(conn, sql, handler, params);
		} catch (SQLException e) {
			e.printStackTrace();
		} catch (Exception e) {
			e.printStackTrace();
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					e.printStackTrace();
				}
			}
		}
		return resultSet;
	}
	
	
	public static <T> List<T> queryNewDB(Class<T> T, String sql, Object... params) {
		List<T> resultSet = new ArrayList<T>();
		Connection conn = null;
		try {
			conn = getConnectionNewDB();
			resultSet = query(T, conn, sql, params);
		} catch (SQLException e) {
			LOG.INFO(DBAccess.class,e,"exception when queryNewDB data"+ e.getMessage());
			e.printStackTrace();
		} catch (Exception e) {
			LOG.INFO(DBAccess.class,e,"exception when queryNewDB data"+ e.getMessage());
			e.printStackTrace();
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					LOG.INFO(DBAccess.class,e,"exception when queryNewDB close connection"+ e.getMessage());
					e.printStackTrace();
				}
			}
		}
		return resultSet;
	}

	public static <T> T queryNewDB(ResultSetHandler<T> handler, String sql, Object... params) {
		T resultSet = null;
		Connection conn = null;
		try {
			conn = getConnectionNewDB();
			resultSet = query(conn, sql, handler, params);
		} catch (SQLException e) {
			LOG.INFO(DBAccess.class, e, "exception when queryNewDB data" + e.getMessage());
			e.printStackTrace();
		} catch (Exception e) {
			LOG.INFO(DBAccess.class, e, "exception when queryNewDB data" + e.getMessage());
			e.printStackTrace();
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					LOG.INFO(DBAccess.class, e, "exception when queryNewDB close connection" + e.getMessage());
					e.printStackTrace();
				}
			}
		}
		return resultSet;
	}

	public static <T> T queryNetDB(ResultSetHandler<T> handler, String sql, Object... params) {
		Connection conn = null;
		try {
			conn = getConnectionNetDB();
			if (conn == null) {
				return null;
			}
			return query(conn, sql, handler, params);
		} catch (SQLException e) {
			LOG.ERROR(DBAccess.class, e, "exception when queryNetDB data" + e.getMessage());
		} catch (Exception e) {
			LOG.ERROR(DBAccess.class, e, "exception when queryNetDB data" + e.getMessage());
		} finally {
			if (conn != null) {
				try {
					conn.close();
				} catch (SQLException e) {
					LOG.ERROR(DBAccess.class, e, "exception when queryNetDB close connection" + e.getMessage());
				}
			}
		}
		return null;
	}

	public static <T> List<T> query(Class<T> T, Connection conn, String sql, Object... params) throws SQLException {
		return new QueryRunner().query(conn, sql, new BeanListHandler<T>(T), params);
	}

	public static <T> T query(Connection conn, String sql, ResultSetHandler<T> handler, Object... params) throws SQLException {
		return new QueryRunner().query(conn, sql, handler, params);
	}
}
