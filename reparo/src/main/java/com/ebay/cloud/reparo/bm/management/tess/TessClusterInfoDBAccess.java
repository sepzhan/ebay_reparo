package com.ebay.cloud.reparo.bm.management.tess;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class TessClusterInfoDBAccess {
	public static String InsertOrUpdateComputeNode(TessComputeNode node){
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("INSERT INTO tess_computenodes_new (fqdn, name, az, cluster, environment, dedicated, failure_domain, nodepool, asset) "
        		+ "VALUES('"+node.getFqdn()+"', '"+node.getName()+"', '"+node.getAz()+"', '"+node.getCluster()+"', '"+node.getEnvironment()+"', "
        		+ "'"+node.getDedicated()+"', '"+node.getFailure_domain()+"', '"+node.getNodepool()+"', '"+node.getAsset()+"') ON DUPLICATE KEY UPDATE "
        		+ "fqdn='"+node.getFqdn()+"', name='"+node.getName()+"', az='"+node.getAz()+"', cluster='"+node.getCluster()+"', "
        		+ "environment='"+node.getEnvironment()+"', dedicated='"+node.getDedicated()+"', failure_domain='"+node.getFailure_domain()+"', nodepool='"+node.getNodepool()+"'");
        return  stringBuilder.toString();     
    }
	
	public static TessComputeNode getClusterByAsset(String assetId){
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("select az, cluster, fqdn, dedicated, asset from tess_computenodes_new where asset='"+assetId+"'");
        List<TessComputeNode> result = null;
        try {
            result = DBAccess.query(TessComputeNode.class,stringBuilder.toString());
        } catch (Exception e) {
            LOG.ERROR(TessClusterInfoDBAccess.class, "get cluster error for asset "+assetId+". "+e.getMessage());
            
        }
        if(result!=null && result.size()>0) {
        	return result.get(0);        	
        } else {
        	LOG.ERROR(TessClusterInfoDBAccess.class, "Tess cluster not found for "+assetId);
        }
        return null;        
    }
	
	public static Map<String, TessComputeNode> getAll(){
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("select * from tess_computenodes_new");         
        Map<String, TessComputeNode> result = new HashMap<String, TessComputeNode>();
        try {
        	List<TessComputeNode> tcnList = DBAccess.query(TessComputeNode.class,stringBuilder.toString());
            if(tcnList!=null) {
            	for(TessComputeNode tcn: tcnList) {            		
            		if(tcn!=null && StringUtils.isNotBlank(tcn.getAsset())){
            			result.put(tcn.getAsset().toLowerCase(), tcn);         
            		}
            	}            	
            }
        } catch (Exception e) {
            LOG.ERROR(TessClusterInfoDBAccess.class, "get all testcomputenode error. "+e.getMessage());            
        }
        
        return result;        
    }

    public static TessComputeNode getClusterByAssetAndFqdn(String assetId, String fqdn){
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("select az, cluster, fqdn, dedicated, asset from tess_computenodes_new where asset='"+assetId+"'");
        if(StringUtils.isNotBlank(fqdn)){
            stringBuilder.append(" and fqdn like '%"+fqdn+"%'");
        }
        List<TessComputeNode> result = null;
        try {
            result = DBAccess.query(TessComputeNode.class,stringBuilder.toString());
        } catch (Exception e) {
            LOG.ERROR(TessClusterInfoDBAccess.class, "get cluster error for asset "+assetId+". "+e.getMessage());
        }
        if(result!=null && result.size()>0) {
            return result.get(0);
        } else {
            LOG.ERROR(TessClusterInfoDBAccess.class, "Tess cluster not found in DB for "+assetId+", "+fqdn);
        }
        return null;
    }

}
