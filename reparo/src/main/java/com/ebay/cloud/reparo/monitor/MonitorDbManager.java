package com.ebay.cloud.reparo.monitor;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

public class MonitorDbManager {
	private Connection connect = null;
	
	public Connection getDBConnection(String az) throws Exception {
	    try {
	      Class.forName("com.mysql.jdbc.Driver");
	      connect = DriverManager
	    		  .getConnection("jdbc:mysql://os-mysql.vip."+az+".ebayc3.com:3306/",
	              PaasContext.getProperty("monitordb.ds.jdbcuid"), PaasContext.getProperty("monitordb.ds.jdbcpw"));
	    } catch (Exception e) {
            LOG.ERROR(MonitorDbManager.class, "Error connecting to c3 database");
            return null;
        } 
	    return connect;
	}
	
	public Map<String, Entity> getAzLevelDiagnostics() {
		List<String> azlist = PaasContext.getListProperty("monitordb.ds.az");
		if (!azlist.isEmpty() && azlist.size() > 0) {
			for (String az : azlist) {
				Connection conn = null;
				try {
					conn = getDBConnection(az);
					if (conn == null) {
						LOG.ERROR(this, "Connection object is null for az : "+ az);
						continue;
					}
					//Step1: get az level monitor details
					Map<String, Entity> diagnosticMap = getDiagnosticDetails(az, conn);
					LOG.INFO(this, "AZ level results - az : " + az);
					LOG.INFO(this, "AZ count : " + diagnosticMap.size());
					
					//Step2:sub list with fault reasons
				    if (diagnosticMap != null && diagnosticMap.size() > 0) {
				    	List<String> reasonCodes = PaasContext.getListProperty("unreachable.c3vm.reaons");
				    	Iterator iter = diagnosticMap.entrySet().iterator();
					    while (iter.hasNext()) {
					        Map.Entry pair = (Map.Entry)iter.next();
					        Entity monitorentity = (Entity)pair.getValue();
					        if (!reasonCodes.contains(monitorentity.get("fault_reason"))) {
					        	iter.remove();
					        }
					    }
					    //step3: Query nova database to get project ids
					    updateDiagnosticWithProjectId(az, conn, diagnosticMap);
					    //Step4: get Keystone authtoken 
					    String token = AuthManager.getInstance().getAuthToken();
					    //Step5: keystone api to get vpc
					    Iterator vpciter = diagnosticMap.entrySet().iterator();
					    while (vpciter.hasNext()) {
					    	Map.Entry<String, Entity> vpcpair = (Map.Entry<String, Entity>)vpciter.next();
					    	Entity vpcentity = vpcpair.getValue();
					    	String project_id = vpcentity.get("project_id");
					    	JSONObject jsonresp = getTanant(project_id, token);
					    	if (jsonresp != null && jsonresp.containsKey("tenant")) {
					    		JSONObject jsonsubresp = jsonresp.getJSONObject("tenant");
					    		if (jsonsubresp != null && jsonsubresp.containsKey("cos")) {
						    		LOG.INFO(MonitorDbManager.class, jsonsubresp.getString("cos"));
						    		vpcentity.set("cos", jsonsubresp.getString("cos"));
					    		}
					    	}
					    }
					}
				    //TODO: remove after testing in preprod
				    Iterator iter = diagnosticMap.entrySet().iterator();
				    while (iter.hasNext()) {
				        Map.Entry pair = (Map.Entry)iter.next();
				        Entity en = (Entity)pair.getValue();
				        LOG.INFO(MonitorDbManager.class, en.get("project_id"));
				        LOG.INFO(MonitorDbManager.class, en.getName());
				        LOG.INFO(MonitorDbManager.class, en.get("fault_reason"));
				        LOG.INFO(MonitorDbManager.class, en.get("ip_address"));
				        LOG.INFO(MonitorDbManager.class, en.get("failure_date"));
				        LOG.INFO(MonitorDbManager.class, en.get("ping_failed"));
				        LOG.INFO(MonitorDbManager.class, en.get("cos"));
				        
				    }
				    return diagnosticMap;
				} catch (Exception e) {
					LOG.ERROR(this, e, "Error while initializing MonitorDb connection pool");
				} finally {
					try {
						if (conn != null) {
							conn.close();
						}
					} catch (Exception e) {
						LOG.WARN(MonitorDbManager.class, "Failed to close connection to monitor db");
					}
				}
			}
		} else {
			LOG.WARN(this, "AZ list is empty from base properties file");
		}
		return null;
	}
	
	public static Map<String, Entity> updateDiagnosticWithProjectId(String az, Connection conn, Map<String, Entity> diagnosticMap) {
		LOG.INFO(MonitorDbManager.class, "current size of map after sublisting fault reasons - "+diagnosticMap.size());
		StringBuilder query = new StringBuilder("SELECT project_id, uuid FROM "+az+"_nova.instances where uuid in (");
		PreparedStatement ps = null;
		ResultSet result = null;
		try {
			if (diagnosticMap != null && diagnosticMap.size() > 0) {
				Iterator iter = diagnosticMap.entrySet().iterator();
			    while (iter.hasNext()) {
			        Map.Entry pair = (Map.Entry)iter.next();
			        String uuid = pair.getKey().toString();
			        if (uuid != null) {
						query.append("'"+uuid+"'");
						if (iter.hasNext()) {
							query.append(", ");
						}
					}
			    }
				
				query.append(")");
				LOG.INFO(MonitorDbManager.class, "VPC query : " + query.toString());
	
				ps = conn.prepareStatement(query.toString());
				result = ps.executeQuery();
				while (result.next()) {
					String uuid = result.getString("uuid");
					String project_id = result.getString("project_id");
					Entity monitorEntity = diagnosticMap.get(uuid);
					monitorEntity.set("project_id", project_id);
				}
			} else {
				LOG.ERROR(MonitorDbManager.class, "AZ Diagnostics monitor db results is null");
				return null;
			}
		} catch (Exception e) {
			LOG.ERROR(MonitorDbManager.class, "Failed to query nova db to get vpc details");
			return null;
		} finally {
			try {
				if (result != null) {
					result.close();
				}
			} catch (Exception e) {
				LOG.WARN(MonitorDbManager.class, "Failed to close connection to monitor db");
				return null;
			}
		}
		return diagnosticMap;
	}
	
	public static Map<String, Entity> getDiagnosticDetails(String az, Connection conn) {
		Map<String,Entity> diagnosticMap = new HashMap<String, Entity>();
		PreparedStatement ps = null;
		ResultSet rs = null;
		try {
			StringBuilder query = new StringBuilder("SELECT id, ip_address, uuid, ping_failed, fault_reason, MAX(created_at) as failure_date FROM "); 
				query.append(az+"_monitor.diagnostics where ping_failed='True' GROUP BY ip_address");
			ps = conn.prepareStatement(query.toString());
			rs = ps.executeQuery();
			while (rs.next()) {
				String uuid = rs.getString("uuid");
				if (uuid != null) {
					Entity entity = new Entity(Entity.MONITOR_SERVICE, "Diagnostics", rs.getString("uuid"));
					entity.set("ip_address", rs.getString("ip_address"));
					entity.set("id", Integer.toString(rs.getInt("id")));
					entity.set("ping_failed", rs.getString("ping_failed"));
					entity.set("fault_reason", rs.getString("fault_reason"));
					entity.set("failure_date", rs.getString("failure_date"));
					
					diagnosticMap.put(uuid, entity);
				}
			}
		} catch (Exception e) {
			LOG.ERROR(MonitorDbManager.class, "Failed to query diagnostics details from monitor db");
			return null;
		} finally {
			try {
				if (rs != null) {
					rs.close();
				}
			} catch (Exception e) {
				LOG.WARN(MonitorDbManager.class, "Failed to close connection to monitor db");
				return null;
			}
		}
		return diagnosticMap;
	}
    
    public JSONObject getTanant(String tenantid, String authToken) throws Exception {
    	String url = PaasContext.getProperty("keystone.auth.url",
    		"https://os-identity.vip.ebayc3.com:443/v2.0/tenants/");
    	url = url + tenantid;
    	StringEntity httpEntity = null;
    	final JSONObject request = new JSONObject();
    	if (request != null) {
    		httpEntity = new StringEntity(request.toString(), "UTF-8");
    		httpEntity.setContentType("application/json");
    	}

    	try {
    		NetworkResponse resp = NetworkUtil.performPaas(url, httpEntity,
    			OpType.GET, null, null, null, authToken, null,
    			NetworkUtil.NOVA_TIMEOUT, null);
    		if (resp == null) {
    			return null;
    		}
    		String respBody = resp.getBody();
    		if (!StringUtils.isBlank(respBody)) {
    			return JSONObject.fromObject(respBody);
    		}
    	} catch (Exception se) {
    		throw se;
    	}
    	return null;
    }
}

