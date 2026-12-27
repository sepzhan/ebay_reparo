package com.ebay.cloud.reparo.util;

import java.io.IOException;
import java.io.Writer;
import java.text.DateFormat;
import java.text.DecimalFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.alerts.Alert;
import com.ebay.cloud.reparo.db.alerts.AlertAccess;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.MessagingIndex;
import com.ebay.cloud.reparo.index.ReportsIndex;
import com.ebay.cloud.reparo.index.TicketIndex;
import com.ebay.cloud.reparo.ipmi.IPMIOperationAudit;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;


public class Chart {

    public static void chartMaintenance(final String source, Writer out, int height)
        throws IOException {
        IndexManager indexManager = IndexManager.getInstance();
        if (!indexManager.hasIndex(source, IndexManager.REPORTS_INDEX)) {
            return;
        }
        ReportsIndex reports = (ReportsIndex)indexManager.getIndex(source,
            IndexManager.REPORTS_INDEX);
        if (reports == null && reports.getList() == null) {
            return;
        }

        long utcdelta = Chart.getLocalToUtcDelta();
        StringBuilder assets = new StringBuilder();
        StringBuilder maintenance = new StringBuilder();
        for (Entity report : reports.getList()) {
            if (assets.length() > 0) {
                assets.append(",");
                maintenance.append(",");
            }
            long utc = 0;
            try {
                Date dutc = DateUtil.parse(report.getName());
                utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
            } catch (Exception dpe) {
                //ignore
            }
            assets.append("[" + utc).append(",");
            assets.append(report.get("assets")).append("]");
            float mpercent = 0f;
            try {
                mpercent = (float)(((Integer.parseInt(report.get("maintenance_managed"))) /
                    (float)(Integer.parseInt(report.get("assets")))) * 100);
            } catch (Exception nfe) {
                //ignore
            }
            maintenance.append("[" + utc).append(",");
            maintenance.append(String.format("%.2f", mpercent)).append("]");
        }

        out.write("<div id='reportMaint' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportMaint').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {zoomType: 'xy' },");
        out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'datetime' },");
        out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#89A54E' } },");
        out.write("  title: { text: 'Assets', style: { color: '#89A54E' } }, min: 0 },");
        out.write(" {title: { text: 'Maintenance', style: { color: '#4572A7' } },");
        out.write("  labels: { format: '{value}%', style: { color: '#4572A7' } }, opposite: true, min: 0 }],");
        out.write("series: [{ name: 'Maintenance', color: '#4572A7', type: 'column', yAxis: 1,");
        out.write("  data: [");
        out.write(maintenance.toString());
        out.write("],},");
        out.write(" {name: 'Assets', color: '#89A54E', type: 'spline',");
        out.write("  data: [");
        out.write(assets.toString());
        out.write("], }]");
        out.write("});\n});\n</script>\n");
    }
    
    
    public static void chartBfTrend(final String source, String rackid, Writer out, int height) throws IOException {
        String[] years = {"2018","2019","2020","2021","2022","2023","2024"};
		Map<String,Integer> yCount = new HashMap<String,Integer>();
		for(String y: years) {
			yCount.put(y, 0);
		}
		
		String sql = "SELECT SUBSTRING(date_failed,1,4) as start_date, count(*) as enabled FROM reparodb2.reparo_breakfix_replacement_history where rack_id=? group by start_date order by start_date";
		List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql, rackid);
		for (PSUBlackList tr : list) {
			String start = tr.getStart_date();
			int count = tr.getEnabled();
			yCount.put(start, count);
		}
        
        long utcdelta = Chart.getLocalToUtcDelta();
        StringBuilder breakfixes = new StringBuilder();
        
        for (String y : years) {
            if (breakfixes.length() > 0) {
            	breakfixes.append(",");                
            }
            long utc = 0;
            try {
                Date dutc = DateUtil.parse(y+"-01-01");
                utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
            } catch (Exception dpe) {
                //ignore
            }
            breakfixes.append("[" + utc).append(",");
            breakfixes.append(yCount.get(y)).append("]");            
        }
        String rackid1= rackid.replaceAll(":", "").replaceAll("-", "");
        
        out.write("<div id='bfTrend_"+rackid1+"' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#bfTrend_"+rackid1+"').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {zoomType: 'xy' },");
        out.write("legend: {enabled:false},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'datetime' },");
        out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#89A54E' } },");
        out.write("  title: { text: 'Count', style: { color: '#89A54E' } }, min: 0 },");
        out.write(" {title: { text: null, style: { color: '#4572A7' } },");
        out.write("  labels: {enabled: false, format: '{value}%', style: { color: '#4572A7' } }, opposite: true, min: 0 }],");
        out.write("series: [{ name: 'Count', color: '#4572A7', type: 'column', yAxis: 1,");
        out.write("  data: [");
        out.write(breakfixes.toString());
        out.write("], dataLabels: {enabled: true,y: 20,color: '#FFFFFF', align: 'center'}},");
        out.write(" {name: 'Count', color: '#89A54E', type: 'spline',");
        out.write("  data: [");
        out.write(breakfixes.toString());
        out.write("], }]");
        out.write("});\n});\n</script>\n");
        
        /*
        out.write("<div id='bfTrend_"+rackid1+"' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#bfTrend_"+rackid1+"').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {zoomType: 'xy' },");
        out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'datetime', dateTimeLabelFormats:{ year: '%Y'}},");
        out.write("yAxis: { labels: { format: '{value}', style: { color: '#89A54E' } },");
        out.write("  title: { text: 'Hardware Replaced', style: { color: '#89A54E' } }, min: 0 },");        
        out.write("series: [{ name: 'Replace Count', color: '#4572A7', type: 'column', yAxis: 1,");
        out.write("  data: [");
        out.write(breakfixes.toString());
        out.write("],}]");
        out.write("});\n});\n</script>\n");*/
    }
    
    public static void chartMaintenanceWarmCache(final String source, Writer out, int height)
            throws IOException {
            IndexManager indexManager = IndexManager.getInstance();
            if (!indexManager.hasIndex(source, IndexManager.REPORTS_INDEX)) {
                return;
            }
            ReportsIndex reports = (ReportsIndex)indexManager.getIndex(source,
                IndexManager.REPORTS_INDEX);
            if (reports == null && reports.getList() == null) {
                return;
            }

            long utcdelta = Chart.getLocalToUtcDelta();
            StringBuilder assets = new StringBuilder();
            StringBuilder maintenance = new StringBuilder();
            for (Entity report : reports.getList()) {
            	if (Integer.parseInt(report.get("maintenance_warmcache")) == 0) {
                    continue;
                }
                if (assets.length() > 0) {
                    assets.append(",");
                    maintenance.append(",");
                }
                long utc = 0;
                try {
                    Date dutc = DateUtil.parse(report.getName());
                    utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
                } catch (Exception dpe) {
                    //ignore
                }
                assets.append("[" + utc).append(",");
                assets.append(Integer.parseInt(report.get("assets")) - Integer.parseInt(report.get("servers"))).append("]");
                float mpercent = 0f;
                try {
                    mpercent = (float)Integer.parseInt(report.get("maintenance_warmcache")) /
                        (float)(Integer.parseInt(report.get("assets")) - Integer.parseInt(report.get("servers"))) * 100;
                } catch (Exception nfe) {
                    //ignore
                }
                maintenance.append("[" + utc).append(",");
                maintenance.append(String.format("%.2f", mpercent)).append("]");
            }

            out.write("<div id='reportMaintW' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
            out.write("<script type='text/javascript'>\n");
            out.write("$(function () {\n");
            out.write("$('#reportMaintW').highcharts({\n");
            out.write("title: {text:''},");
            out.write("chart: {zoomType: 'xy' },");
            out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
            out.write("tooltip: {shared: true },");
            out.write("xAxis: { type: 'datetime' },");
            out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#89A54E' } },");
            out.write("  title: { text: 'Assets', style: { color: '#89A54E' } }, min: 0 },");
            out.write(" {title: { text: 'Maintenance', style: { color: '#4572A7' } },");
            out.write("  labels: { format: '{value}%', style: { color: '#4572A7' } }, opposite: true, min: 0 }],");
            out.write("series: [{ name: 'Maintenance', color: '#4572A7', type: 'column', yAxis: 1,");
            out.write("  data: [");
            out.write(maintenance.toString());
            out.write("],},");
            out.write(" {name: 'Assets', color: '#89A54E', type: 'spline',");
            out.write("  data: [");
            out.write(assets.toString());
            out.write("], }]");
            out.write("});\n});\n</script>\n");
        }
    
    public static void chartMaintenanceServer(final String source, Writer out, int height)
            throws IOException {
            IndexManager indexManager = IndexManager.getInstance();
            if (!indexManager.hasIndex(source, IndexManager.REPORTS_INDEX)) {
                return;
            }
            ReportsIndex reports = (ReportsIndex)indexManager.getIndex(source,
                IndexManager.REPORTS_INDEX);
            if (reports == null && reports.getList() == null) {
                return;
            }

            long utcdelta = Chart.getLocalToUtcDelta();
            StringBuilder assets = new StringBuilder();
            StringBuilder maintenance = new StringBuilder();
            for (Entity report : reports.getList()) {
            	if (Integer.parseInt(report.get("maintenance_warmcache")) == 0) {
                    continue;
                }
                if (assets.length() > 0) {
                    assets.append(",");
                    maintenance.append(",");
                }
                long utc = 0;
                try {
                    Date dutc = DateUtil.parse(report.getName());
                    utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
                } catch (Exception dpe) {
                    //ignore
                }
                assets.append("[" + utc).append(",");
                assets.append(report.get("servers")).append("]");
                float mpercent = 0f;
                try {
                    mpercent = (float)((((Integer.parseInt(report.get("maintenance_managed"))) - (Integer.parseInt(report.get("maintenance_warmcache")))) /
                        (float)(Integer.parseInt(report.get("servers")))) * 100);
                } catch (Exception nfe) {
                    //ignore
                }
                maintenance.append("[" + utc).append(",");
                maintenance.append(String.format("%.2f", mpercent)).append("]");
            }

            out.write("<div id='reportMaintS' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
            out.write("<script type='text/javascript'>\n");
            out.write("$(function () {\n");
            out.write("$('#reportMaintS').highcharts({\n");
            out.write("title: {text:''},");
            out.write("chart: {zoomType: 'xy' },");
            out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
            out.write("tooltip: {shared: true },");
            out.write("xAxis: { type: 'datetime' },");
            out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#89A54E' } },");
            out.write("  title: { text: 'Assets', style: { color: '#89A54E' } }, min: 0 },");
            out.write(" {title: { text: 'Maintenance', style: { color: '#4572A7' } },");
            out.write("  labels: { format: '{value}%', style: { color: '#4572A7' } }, opposite: true, min: 0 }],");
            out.write("series: [{ name: 'Maintenance', color: '#4572A7', type: 'column', yAxis: 1,");
            out.write("  data: [");
            out.write(maintenance.toString());
            out.write("],},");
            out.write(" {name: 'Assets', color: '#89A54E', type: 'spline',");
            out.write("  data: [");
            out.write(assets.toString());
            out.write("], }]");
            out.write("});\n});\n</script>\n");
        }
    
    
    public static void chartOfflineLom(final String source, Writer out, int height, boolean isWarmCache)
            throws IOException {
	    	Map<String, String> dateMap = null;
	        try {
	        	dateMap = (Map<String, String>)CacheManager.getInstance().get("lomstatus.offline.history."+(isWarmCache?"warmcache":"prod"));
	        	if(dateMap==null || dateMap.size()==0) {
	        		dateMap = IPMIStatusAccess.getOfflineLomStatus(isWarmCache); 
	        		if(dateMap!=null && dateMap.size()>0) {
	        			CacheManager.getInstance().set("lomstatus.offline.history."+(isWarmCache?"warmcache":"prod"), dateMap, 3600*1);
	        		}
	        	}
	        }catch(Exception ignore) {}
            
            ArrayList<String> sortedDates = new ArrayList<String>(dateMap.keySet());
	        Collections.sort(sortedDates);
            long utcdelta = Chart.getLocalToUtcDelta();
            StringBuilder assets = new StringBuilder();
            StringBuilder offline = new StringBuilder();
            for (String date : sortedDates) {            	
                if (assets.length() > 0) {
                    assets.append(",");
                    offline.append(",");
                }
                long utc = 0;
                try {
                    Date dutc = DateUtil.parse(date);
                    utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
                } catch (Exception dpe) {
                    //ignore
                }
                assets.append("[" + utc).append(",");
                String counts = dateMap.get(date);
                String[] countArray = counts.split("__");
                int total = Integer.parseInt(countArray[0]) + Integer.parseInt(countArray[1]);
                int unping = Integer.parseInt(countArray[1]);
                assets.append(total).append("]");
                float mpercent = 0f;
                try {
                    mpercent = (float)unping /
                        (float)(total) * 100;
                } catch (Exception nfe) {
                    //ignore
                }
                offline.append("[" + utc).append(",");
                offline.append(String.format("%.2f", mpercent)).append("]");
            }

            out.write("<div id='reportBmcOfflineW"+isWarmCache+"' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
            out.write("<script type='text/javascript'>\n");
            out.write("$(function () {\n");
            out.write("$('#reportBmcOfflineW"+isWarmCache+"').highcharts({\n");
            out.write("title: {text:''},");
            out.write("chart: {zoomType: 'xy' },");
            out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
            out.write("tooltip: {shared: true },");
            out.write("xAxis: { type: 'datetime' },");
            out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#89A54E' } },");
            out.write("  title: { text: 'Assets', style: { color: '#89A54E' } }, min: 0 },");
            out.write(" {title: { text: 'BMC Offline', style: { color: '#4572A7' } },");
            out.write("  labels: { format: '{value}%', style: { color: '#4572A7' } }, opposite: true, min: 0 }],");
            out.write("series: [{ name: 'BMC Offline', color: '#4572A7', type: 'column', yAxis: 1,");
            out.write("  data: [");
            out.write(offline.toString());
            out.write("],},");
            out.write(" {name: 'Assets', color: '#89A54E', type: 'spline',");
            out.write("  data: [");
            out.write(assets.toString());
            out.write("], }]");
            out.write("});\n});\n</script>\n");
        }
    
    
    
    public static void chartOfflinePSU(final String source, Writer out, int height, boolean isWarmCache)
            throws IOException {
    	
    		Map<String, Integer> dateMap = new HashMap<String, Integer>();
    		Integer total = 0;
    		
    		try {
    			if(isWarmCache) {
    				dateMap = (Map<String, Integer>)CacheManager.getInstance().get("psustatus.warm.history.data");
    				total = (Integer)CacheManager.getInstance().get("psustatus.warm.history.total");
    			}else {
    				dateMap = (Map<String, Integer>)CacheManager.getInstance().get("psustatus.prod.history.data");
    				total = (Integer)CacheManager.getInstance().get("psustatus.prod.history.total");
    			}
    			
    			if(dateMap==null || dateMap.size()==0 || total==null || total==0) {
    				Calendar calendar = Calendar.getInstance();		    	
    		    	calendar.add(Calendar.DAY_OF_MONTH, -1);
    		    	String date = DateUtil.formatLocal(calendar.getTime()).substring(0,10);								
    	    		String endDate = date+" 23:59:59";
    	    		
    	    		calendar = Calendar.getInstance();		    	
    		    	calendar.add(Calendar.DAY_OF_MONTH, -31);
    		    	date = DateUtil.formatLocal(calendar.getTime()).substring(0,10);
    	    		String startDate = date+" 00:00:00";
    	    		
    	    		StorageManager faultyStorageManager = StorageFactory.createStorageManager();
    	    		Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(null, Arrays.asList("sensor"), Arrays.asList("PSU"), null, startDate, endDate, FAULTY_ALERTS_QUERY_TYPE.ALL);
    	    		
    	    		if(eMap!=null && eMap.size()>0) {  
    	    			
    	    			final HashMap<String, Boolean> assetTypeMap = new HashMap<String, Boolean>();
        		  		final HashMap<String, Boolean> assetStatusMap = new HashMap<String, Boolean>();
        		  		
        		  		Integer warmTotal = 0;
        		  		Integer prodTotal = 0;
        		  		
    		        	EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
    			  	  		      "asset*", 999999, true);
    		  			if(result!=null && result.getTotalNum()>0) {
    		  		      for(Entity en : result.getResult()) {
    		  		    	String assetid = en.get("assetid");
    		  		        if(StringUtils.isNotBlank(assetid)){
    		  		        	boolean isWC = StringUtils.equalsIgnoreCase(en.get("computetype"),"Warm Cache");
    		  		      		assetTypeMap.put(assetid, isWC);
    		  		      		boolean isSeedetail = StringUtils.equalsIgnoreCase(en.get("healthstatus"),"seedetail");
    		  		      		if(!isSeedetail) {
    		  		      			isSeedetail = StringUtils.equalsIgnoreCase(en.get("capacitysubstate"),"techrefresh");
    		  		      		}
    		  		      		assetStatusMap.put(assetid, isSeedetail);
    		  		      		if(!isSeedetail) {
		  		      				if(isWC) {
		  		      					warmTotal++;
		  		      				}else {
		  		      					prodTotal++;
		  		      				}
		  		      			}	  		      			
    		  		      	}
    		  		      }
    		  			}
    		  			
    		  			Map<String, Integer> prodDateMap = new HashMap<String, Integer>();
    		  			Map<String, Integer> warmDateMap = new HashMap<String, Integer>();
    		  			
    		  			
    		  			for(EventAlert eAlert : eMap.values()){
        	    			List<FaultyAlert> faultyAlerts = eAlert.getFaultyAlerts();
        	    			String target = eAlert.getTarget();	    				    				    					               
        	    			if(assetStatusMap.containsKey(target) && assetStatusMap.get(target)) {		                			
                    			continue;
                    		}		                		          		      		
        		                
          		      		if((assetTypeMap.containsKey(target) && assetTypeMap.get(target))) {
	          		      		for(FaultyAlert fAlert : faultyAlerts){					
	        						String d = fAlert.getCreateTime().substring(0,10);        						
	        						if(warmDateMap.containsKey(d)) {
	        							warmDateMap.put(d, warmDateMap.get(d)+1);
	        						}else {
	        							warmDateMap.put(d, 1);
	        						}
	        						break;
	        					}
          		      		}else {
	        					for(FaultyAlert fAlert : faultyAlerts){					
	        						String d = fAlert.getCreateTime().substring(0,10);        						
	        						if(prodDateMap.containsKey(d)) {
	        							prodDateMap.put(d, prodDateMap.get(d)+1);
	        						}else {
	        							prodDateMap.put(d, 1);
	        						}
	        						break;
	        					}
          		      		}
        	    		}
    		  			
    		  			if(isWarmCache) {
    		  				dateMap = warmDateMap;
    		  				total = warmTotal;
    		  			}else {
    		  				dateMap = prodDateMap;
    		  				total = prodTotal;
    		  			}
    		  			if(warmDateMap.size()>0) {
    		  				CacheManager.getInstance().set("psustatus.warm.history.data", warmDateMap, 3600*12);
    		  			}
    		  			
    		  			if(prodDateMap.size()>0) {
    		  				CacheManager.getInstance().set("psustatus.prod.history.data", prodDateMap, 3600*12);
    		  			}
    		  			
    		  			if(warmTotal>0) {
    		  				CacheManager.getInstance().set("psustatus.warm.history.total", warmTotal, 3600*12);
    		  			}
    		  			
    		  			if(prodTotal>0) {
    		  				CacheManager.getInstance().set("psustatus.prod.history.total", prodTotal, 3600*12);
    		  			}
    		  			
    		  			
    	    		}
    	    		
    	    		
    			}
    			
    			
    		}catch(Exception ignore) {}
		
    		Map<String, String> dateMap2 = null;    		
	        try {
	        	if(isWarmCache) {
	        		dateMap2 = (Map<String, String>)CacheManager.getInstance().get("lomstatus.offline.warm.history");
	        	}else {	        	
	        		dateMap2 = (Map<String, String>)CacheManager.getInstance().get("lomstatus.offline.prod.history");
	        	}
	        	if(dateMap2==null || dateMap2.size()==0) {
	        		dateMap2 = IPMIStatusAccess.getOfflineLomStatus(isWarmCache); 
	        		if(dateMap2!=null && dateMap2.size()>0) {
	        			if(isWarmCache) {
	        				CacheManager.getInstance().set("lomstatus.offline.warm.history", dateMap2, 3600*1);
	        			}else {
	        				CacheManager.getInstance().set("lomstatus.offline.prod.history", dateMap2, 3600*1);
	        			}
	        		}
	        	}
	        }catch(Exception ignore) {}
	        
            ArrayList<String> sortedDates = new ArrayList<String>(dateMap.keySet());
	        Collections.sort(sortedDates);
            long utcdelta = Chart.getLocalToUtcDelta();
            StringBuilder assets = new StringBuilder();
            StringBuilder offline = new StringBuilder();
            for (String date : sortedDates) {            	
                if (assets.length() > 0) {
                    assets.append(",");
                    offline.append(",");
                }
                long utc = 0;
                try {
                    Date dutc = DateUtil.parse(date);
                    utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
                } catch (Exception dpe) {
                    //ignore
                }
                assets.append("[" + utc).append(",");
                Integer count = dateMap.get(date);
                
                if(dateMap2!=null && dateMap2.size()>0) {
	                String counts = dateMap2.get(date);
	                if(StringUtils.isNotBlank(counts)) {
		                String[] countArray = counts.split("__");
		                total = Integer.parseInt(countArray[0]) + Integer.parseInt(countArray[1]);
	                }
                }
                assets.append(total).append("]");
                float mpercent = 0f;
                try {
                    mpercent = (float)count /
                        (float)(total) * 100;
                } catch (Exception nfe) {
                    //ignore
                }
                offline.append("[" + utc).append(",");
                offline.append(String.format("%.2f", mpercent)).append("]");
            }

            out.write("<div id='reportPsuOfflineW"+isWarmCache+"' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
            out.write("<script type='text/javascript'>\n");
            out.write("$(function () {\n");
            out.write("$('#reportPsuOfflineW"+isWarmCache+"').highcharts({\n");
            out.write("title: {text:''},");
            out.write("chart: {zoomType: 'xy' },");
            out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
            out.write("tooltip: {shared: true },");
            out.write("xAxis: { type: 'datetime' },");
            out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#89A54E' } },");
            out.write("  title: { text: 'Assets', style: { color: '#89A54E' } }, min: 0 },");
            out.write(" {title: { text: 'PSU Offline', style: { color: '#4572A7' } },");
            out.write("  labels: { format: '{value}%', style: { color: '#4572A7' } }, opposite: true, min: 0 }],");
            out.write("series: [{ name: 'PSU Offline', color: '#4572A7', type: 'column', yAxis: 1,");
            out.write("  data: [");
            out.write(offline.toString());
            out.write("],},");
            out.write(" {name: 'Assets', color: '#89A54E', type: 'spline',");
            out.write("  data: [");
            out.write(assets.toString());
            out.write("], }]");
            out.write("});\n});\n</script>\n");
        }
    
    

    public static void chartDays(final String source, Writer out, int height)
        throws IOException {
        IndexManager indexManager = IndexManager.getInstance();
        if (!indexManager.hasIndex(source, IndexManager.REPORTS_INDEX)) {
            return;
        }
        ReportsIndex reports = (ReportsIndex)indexManager.getIndex(source,
            IndexManager.REPORTS_INDEX);
        if (reports == null && reports.getList() == null) {
            return;
        }

        long utcdelta = Chart.getLocalToUtcDelta();
        StringBuilder daysSacheck = new StringBuilder();
        StringBuilder daysManaged = new StringBuilder();
        StringBuilder daysUnregistered = new StringBuilder();
        for (Entity report : reports.getList()) {
            if (daysSacheck.length() > 0) {
                daysSacheck.append(",");
                daysManaged.append(",");
                daysUnregistered.append(",");
            }
            long utc = 0;
            try {
                Date dutc = DateUtil.parse(report.getName());
                utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
            } catch (Exception dpe) {
                //ignore
            }
            daysSacheck.append("[" + utc).append(",");
            daysSacheck.append(report.get("days_sacheck")).append("]");
            daysManaged.append("[" + utc).append(",");
            daysManaged.append(report.get("days_managed")).append("]");
            daysUnregistered.append("[" + utc).append(",");
            daysUnregistered.append(report.get("days_unregistered")).append("]");
        }

        out.write("<div id='reportDays' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportDays').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {zoomType: 'xy' },");
        out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'datetime' },");
        out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#990033' } },");
        out.write("  title: { text: ''}, min: 0},");
        out.write(" { labels: { format: '{value}', style: { color: '#457A7' } },");
        out.write("  title: { text: ''}, min: 0},");
        out.write(" { labels: { format: '{value}', style: { color: '#89A54E' } },");
        out.write("  title: { text: ''}, min: 0}],");
        out.write("series: [{ name: 'Maintenance', color: '#4572A7', type: 'spline',");
        out.write("  data: [");
        out.write(daysManaged.toString());
        out.write("],},");
        out.write(" {name: 'Bootstrapping', color: '#89A54E', type: 'spline',");
        out.write("  data: [");
        out.write(daysUnregistered.toString());
        out.write("],},");
        out.write(" {name: 'SACHECK', color: '#990033', type: 'spline',");
        out.write("  data: [");
        out.write(daysSacheck.toString());
        out.write("],}]");
        out.write("});\n});\n</script>\n");
    }

    public static void chartBreakfix(final String source, Writer out, int height)
        throws IOException {
        IndexManager indexManager = IndexManager.getInstance();
        if (!indexManager.hasIndex(source, IndexManager.REPORTS_INDEX)) {
            return;
        }
        ReportsIndex reports = (ReportsIndex)indexManager.getIndex(source,
            IndexManager.REPORTS_INDEX);
        if (reports == null && reports.getList() == null) {
            return;
        }

        long utcdelta = Chart.getLocalToUtcDelta();
        StringBuilder breakfixHealthy = new StringBuilder();
        StringBuilder breakfixJobs = new StringBuilder();
        StringBuilder breakfixCompleted = new StringBuilder();
        for (Entity report : reports.getList()) {
            if (breakfixHealthy.length() > 0) {
                breakfixHealthy.append(",");
                breakfixJobs.append(",");
                breakfixCompleted.append(",");
            }
            long utc = 0;
            try {
                Date dutc = DateUtil.parse(report.getName());
                utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
            } catch (Exception dpe) {
                //ignore
            }
            breakfixHealthy.append("[" + utc).append(",");
            breakfixHealthy.append(report.get("marked_healthy")).append("]");
            breakfixJobs.append("[" + utc).append(",");
            breakfixJobs.append(report.get("breakfix_jobs")).append("]");
            breakfixCompleted.append("[" + utc).append(",");
            breakfixCompleted.append(report.get("breakfix_completed")).append("]");
        }

        out.write("<div id='reportBreakfix' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportBreakfix').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {zoomType: 'xy' },");
        out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'datetime' },");
        out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#990033' } },");
        out.write("  title: { text: ''}, min: 0 },");
        out.write(" { labels: { format: '{value}', style: { color: '#457A7' } },");
        out.write("  title: { text: ''}, min: 0 },");
        out.write(" { labels: { format: '{value}', style: { color: '#89A54E' } },");
        out.write("  title: { text: ''}, min: 0 }],");
        out.write("series: [{ name: 'Remediated', color: '#4572A7', type: 'spline',");
        out.write("  data: [");
        out.write(breakfixCompleted.toString());
        out.write("],},");
        out.write(" {name: 'Marked Healthy', color: '#89A54E', type: 'spline',");
        out.write("  data: [");
        out.write(breakfixHealthy.toString());
        out.write("],},");
        out.write(" {name: 'Breakfix Jobs', color: '#990033', type: 'spline',");
        out.write("  data: [");
        out.write(breakfixJobs.toString());
        out.write("],}]");
        out.write("});\n});\n</script>\n");
    }

    public static void chartTickets(final String source, Writer out, int height)
        throws IOException {
        IndexManager indexManager = IndexManager.getInstance();
        if (!indexManager.hasIndex(source, IndexManager.REPORTS_INDEX)) {
            return;
        }
        ReportsIndex reports = (ReportsIndex)indexManager.getIndex(source,
            IndexManager.REPORTS_INDEX);
        if (reports == null && reports.getList() == null) {
            return;
        }

        long utcdelta = Chart.getLocalToUtcDelta();
        StringBuilder ticketsTrace = new StringBuilder();
        StringBuilder ticketsJira = new StringBuilder();
        for (Entity report : reports.getList()) {
            if (ticketsTrace.length() > 0) {
                ticketsTrace.append(",");
                ticketsJira.append(",");
            }
            long utc = 0;
            try {
                Date dutc = DateUtil.parse(report.getName());
                utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
            } catch (Exception dpe) {
                //ignore
            }
            ticketsTrace.append("[" + utc).append(",");
            ticketsTrace.append(report.get("trace_tickets")).append("]");
            ticketsJira.append("[" + utc).append(",");
            ticketsJira.append(report.get("jira_tickets")).append("]");
        }

        out.write("<div id='reportTickets' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportTickets').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {zoomType: 'xy' },");
        out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'datetime' },");
        out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#FF9933' } },");
        out.write("  title: { text: ''}, min: 0 },");
        out.write(" { labels: { format: '{value}', style: { color: '#9933FF' } },");
        out.write("  title: { text: ''}, min: 0 }],");
        out.write("series: [{ name: 'Breakfix Tickets', color: '#9933FF', type: 'spline',");
        out.write("  data: [");
        out.write(ticketsTrace.toString());
        out.write("],},");
        out.write(" {name: 'Jira Tickets', color: '#FF9933', type: 'spline',");
        out.write("  data: [");
        out.write(ticketsJira.toString());
        out.write("],}]");
        out.write("});\n});\n</script>\n");
    }

    
    
    private static class countSKUBreakfix implements Runnable {
		private final Map<String, Integer> skuTotalMap;
		private final Map<String, Integer> skuTicketedMap;
		private final Map<String, Integer> skuHWTicketedMap;

		private final Entity s;

		public countSKUBreakfix(Entity s, Map<String, Integer> skuTotalMap, Map<String, Integer> skuTicketedMap, Map<String, Integer> skuHWTicketedMap) {
			this.s = s;
			this.skuTotalMap = skuTotalMap;
			this.skuTicketedMap = skuTicketedMap;
			this.skuHWTicketedMap = skuHWTicketedMap;
		}

		@Override
		public void run() {
			try {
				boolean ticketed = false; 
				boolean hwticketed = false; 
				String assetid = s.getName();
				String sku = s.get(StateConstants.SKU);
				synchronized (skuTotalMap){
					Integer c = skuTotalMap.get(sku);
					if(c==null) {
						c=0;
					}
					c++;
					skuTotalMap.put(sku, c);
				}
				if (s.contains(StateConstants.TICKET_ID) && SnowClient.isSnowSCTicket(s.get(StateConstants.TICKET_ID))) {
					ticketed = true;
				}else {
					List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetid);
		            if(null != tickets && !tickets.isEmpty()){
		            	for(Entity ticket : tickets){
		            		if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))){
	            				String re = ticket.get("resolution");
	            				if(StringUtils.containsIgnoreCase(re, "Replaced")) {
	            					hwticketed = true;
	            				}
            					ticketed = true;
		            		}
		            	}
		            }
				}
				if(ticketed) {
					synchronized(skuTicketedMap) {
						Integer tc = skuTicketedMap.get(sku);
						if(tc==null) {
							tc=0;
						}
						tc++;
						skuTicketedMap.put(sku, tc);
					}
				}
				
				if(hwticketed) {
					synchronized(skuHWTicketedMap) {
						Integer tc = skuHWTicketedMap.get(sku);
						if(tc==null) {
							tc=0;
						}
						tc++;
						skuHWTicketedMap.put(sku, tc);
					}
				}

			} catch (Exception e) {
				e.printStackTrace();
			}
		}

	}
    
    
    public static void chartSkuFailure(final String source, Writer out, int height, final boolean hwOnly) throws IOException {
    	HashMap<String, Float> skuFailureRateMap = null;
    	HashMap<String, Float> skuHWFailureRateMap = null;
    	try {
	    	skuFailureRateMap = (HashMap)CacheManager.getInstance().get("chart_skuFailureRateMap");
			skuHWFailureRateMap = (HashMap)CacheManager.getInstance().get("chart_skuHWFailureRateMap");
    	}catch(Exception ignore) {}
    	
    	if(skuFailureRateMap==null || skuHWFailureRateMap==null) {
    		Map<String, Integer> skuTotalMap = new HashMap<String, Integer> ();
    		Map<String, Integer> skuTicketedMap = new HashMap<String, Integer> ();
    		Map<String, Integer> skuHWTicketedMap = new HashMap<String, Integer> ();
	    	
	    	ExecutorService executor = PaasContext.newFixedThreadPool(50, 30000);
			EntityResult result = IndexManager.getInstance().find("eBay",
	                "asset*", 999999, true);
			if (result != null && result.getResult() != null) {
				for (Entity s : result.getResult()) {
					executor.submit( new countSKUBreakfix(s, skuTotalMap, skuTicketedMap, skuHWTicketedMap));
				}
			}
			try {
				executor.shutdown();
				executor.awaitTermination(300, TimeUnit.SECONDS);
			} catch (Exception ex) {
				ex.printStackTrace();
			}
			skuFailureRateMap = new HashMap<String, Float> ();
			skuHWFailureRateMap = new HashMap<String, Float> ();
			for(String sku: skuTotalMap.keySet()){
				if(sku!=null && !sku.equalsIgnoreCase("n/a") && !sku.equalsIgnoreCase("BD1G1-HP-SE1170S-CFG")) {
					Integer fc = skuTicketedMap.get(sku);
					Integer hwfc = skuHWTicketedMap.get(sku);
					Integer tc = skuTotalMap.get(sku);
					if(fc!=null && tc!=null && fc>=0 && tc>0) {
						skuFailureRateMap.put("'"+sku+"'", (float)fc*100/tc);
					}
					if(hwfc!=null && tc!=null && hwfc>=0 && tc>0) {
						skuHWFailureRateMap.put("'"+sku+"'", (float)hwfc*100/tc);
					}
				}
				
			}
			if(skuFailureRateMap.size()>0 && skuHWFailureRateMap.size()>0) {
				CacheManager.getInstance().set("chart_skuFailureRateMap", skuFailureRateMap, 3600*24);
				CacheManager.getInstance().set("chart_skuHWFailureRateMap", skuHWFailureRateMap, 3600*24);
			}
    	}
		
        out.write("<br/>");
        out.write("<div id='reportSkuHwFault"+hwOnly+"' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportSkuHwFault"+hwOnly+"').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {type: 'column' },");
        out.write("legend: {enabled: false},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'category' },");
        out.write("yAxis: [{ labels: { format: '{value}%', style: { color: '#0000CC' } },");
        out.write("  title: { text: ''}, min: 0 }],");
        out.write("series: [{ name: '"+(hwOnly?"HWFault rate":"Breakfix rate")+"', color: '#9933FF',");
        out.write("  data: [");
        out.write(flattenFMap(hwOnly?skuHWFailureRateMap:skuFailureRateMap));
        out.write("],}]");
        out.write("});\n});\n</script>\n");
    }

    @lombok.Generated
    public static void chartJobs(final String source, Writer out,
        EntityResult report, int height) throws IOException {

        long utcdelta = Chart.getLocalToUtcDelta();
        HashMap<String, Integer> jobMap = new HashMap<String, Integer>();
        for (Entity entity : report.getResult()) {
            long utc = 0;
            try {
                Date dutc = DateUtil.parse(entity.get("date"));
                if (dutc != null) {
                    utc = ((long)((dutc.getTime() - utcdelta) / (24 * 3600000))) * (24*3600000);
                }
            } catch (Exception dpe) {
                //ignore
            }
            if (jobMap.containsKey(Long.toString(utc))) {
                Integer num = jobMap.get(Long.toString(utc));
                num++;
                jobMap.put(Long.toString(utc), num);
            } else {
                jobMap.put(Long.toString(utc), new Integer(1));
            }
        }

        out.write("<br/>");
        out.write("<div id='reportJobs' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportJobs').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {zoomType: 'xy' },");
        out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'datetime' },");
        out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#0000CC' } },");
        out.write("  title: { text: ''}, min: 0 }],");
        out.write("series: [{ name: 'Jobs', color: '#9933FF', type: 'spline',");
        out.write("  data: [");
        out.write(flattenMap(jobMap));
        out.write("],}]");
        out.write("});\n});\n</script>\n");
    }

    public static void incrementMap(Map<String, Integer> map, String field) {
        Integer i = map.get(field.trim());
        if (i == null) {
            i = new Integer(1);
        } else {
            i++;
        }
        map.put(field.trim(), i);
    }

    public static String flattenMap(Map<String, Integer> map) {
        StringBuilder b = new StringBuilder();
        TreeSet<String> sorted = new TreeSet(map.keySet());
        for (String key : sorted) {
            if (b.length() > 0) {
                b.append(",");
            }
            b.append("[" + key).append(",");
            b.append(map.get(key)).append("]");
        }
        return b.toString();
    }
    
    public static String flattenFMap(Map<String, Float> map) {
    	
    	Comparator<Entry<String, Float>> valueComparator = new Comparator<Entry<String,Float>>() {
    		@Override public int compare(Entry<String, Float> e1, Entry<String, Float> e2) { 
    			Float v1 = e1.getValue(); Float v2 = e2.getValue(); 
    			return v2.compareTo(v1); 
    		}
    	};
    	List<Entry<String, Float>> sorted = new ArrayList<Entry<String, Float>>(map.entrySet()); 
    	Collections.sort(sorted, valueComparator);

        StringBuilder b = new StringBuilder();
        DecimalFormat df = new DecimalFormat();
        df.setMaximumFractionDigits(2);
        for (Entry key : sorted) {
            if (b.length() > 0) {
                b.append(",");
            }
            b.append("[" + key.getKey()).append(",");
            b.append(df.format(key.getValue())).append("]");
        }
        return b.toString();
    }

    public static void chartBurndown(final String source, Writer out,
        final String service, int height) throws IOException {
        IndexManager indexManager = IndexManager.getInstance();
        if (!indexManager.hasIndex(source, IndexManager.TICKETS_INDEX)) {
            return;
        }
        TicketIndex tickets = (TicketIndex)indexManager.getIndex(source,
            IndexManager.TICKETS_INDEX);
        if (tickets == null && tickets.getList() == null) {
            return;
        }

        int closeCount = 0;
        long closeDays = 0;
        int openCount = 0;
        long openDays = 0;
        long utcdelta = Chart.getLocalToUtcDelta();
        Map<String, Integer> open = new HashMap<String, Integer>();
        Map<String, Integer> close = new HashMap<String, Integer>();
        int daysOld = (Entity.TRACE_SERVICE.equals(service) ? 
            PaasContext.getIntProperty("trace.find.daysOld", 60) :
            PaasContext.getIntProperty("jira.find.daysOld", 60));
        for (Entity ticket : tickets.getList()) {
            if (!service.equalsIgnoreCase(ticket.getService())) {
                continue;
            }

            // For trace, only index tickets opened by us
            if (service.equalsIgnoreCase(Entity.TRACE_SERVICE) &&
                (!PaasContext.getProperty("trace.user").equals(ticket.get("requester")) ||
                 !"BreakFix".equals(ticket.get("type")))) {
                continue;
            }

            if (service.equalsIgnoreCase(Entity.JIRA_SERVICE) &&
                !ticket.get("id").startsWith("ILCM")) {
                continue;
            }

            boolean resolved = "true".equals(ticket.get("resolved"));

            long utc = 0;
            long cutc = 0;
            try {
                Date dutc = DateUtil.parseDate(ticket.get("created"));
                if (dutc == null) {
                    continue;
                }
                utc = ((long)((dutc.getTime() - utcdelta) / (24 * 3600000))) * (24*3600000);
                if (resolved) {
                    dutc = DateUtil.parseDate(ticket.get("closedate"));
                    if (dutc != null) {
                        cutc = ((long)((dutc.getTime() - utcdelta) / (24 * 3600000))) * (24*3600000);
                    }
                }
            } catch (Exception dpe) {
                //ignore
            }

            if (utc == 0) {
                LOG.DEBUG(Chart.class, "Ticket : " + ticket.getName() + 
                    " date parse failed : " + ticket.get("created"));
                continue;
            }

            if (resolved && cutc != 0) {
                int days = DateUtil.daysBetween(ticket.get("created"), ticket.get("closedate"));
                if (days > 0) {
                    closeCount++;
                    closeDays += days;
                }
                incrementMap(close, Long.toString(cutc));
            }

            int days = DateUtil.daysBefore(ticket.get("created"));
            if (days > 0) {
                openCount++;
                openDays += days;
            }
            if (days <= daysOld) {
                incrementMap(open, Long.toString(utc));
            }
        }
        String cmsg = service;
        if(Entity.SNOW_SERVICE.equals(service)){
        	cmsg = "Breakfix";
        }
        
        String omsg = service;
        if(Entity.SNOW_SERVICE.equals(service)){
        	omsg = "Breakfix";
        }
        if (openCount > 0) {
            omsg += " [" + (openDays / openCount) + " avg days open]";
        }
        

        out.write("<div id='reportBurndown" + service + "' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportBurndown" + service + "').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {zoomType: 'xy' },");
        out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'datetime' },");
        out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#006600' } },");
        out.write("  title: { text: ''}, min: 0 },");
        out.write(" { labels: { format: '{value}', style: { color: '#FF0033' } },");
        out.write("  title: { text: ''}, min: 0 }],");
        out.write("series: [{ name: 'Opened " + omsg + "', color: '#006600', type: 'spline',");
        out.write("  data: [");
        out.write(flattenMap(open));
        out.write("],},");
        out.write("{ name: 'Closed " + cmsg + "', color: '#FF0033', type: 'spline',");
        out.write("  data: [");
        out.write(flattenMap(close));
        out.write("],}]");
        out.write("});\n});\n</script>\n");
    }

    public static void chartSpline(final String source, Writer out,
        final String title, final String field, int height) throws IOException {
        IndexManager indexManager = IndexManager.getInstance();
        if (!indexManager.hasIndex(source, IndexManager.REPORTS_INDEX)) {
            return;
        }
        ReportsIndex reports = (ReportsIndex)indexManager.getIndex(source,
            IndexManager.REPORTS_INDEX);
        if (reports == null && reports.getList() == null) {
            return;
        }

        long utcdelta = Chart.getLocalToUtcDelta();
        StringBuilder spline = new StringBuilder();
        for (Entity report : reports.getList()) {
            if (spline.length() > 0) {
                spline.append(",");
            }
            long utc = 0;
            try {
                Date dutc = DateUtil.parse(report.getName());
                utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
            } catch (Exception dpe) {
                //ignore
            }
            spline.append("[" + utc).append(",");
            spline.append(report.get(field)).append("]");
        }

        out.write("<div id='report" + field + "' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#report" + field + "').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {zoomType: 'xy' },");
        out.write("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
        out.write("tooltip: {shared: true },");
        out.write("xAxis: { type: 'datetime' },");
        out.write("yAxis: [{ labels: { format: '{value}', style: { color: '#89A54E' } },");
        out.write("  title: { text: ''}, min: 0 }],");
        out.write("series: [{ name: '" + title + "', color: '#89A54E', type: 'spline',");
        out.write("  data: [");
        out.write(spline.toString());
        out.write("],}]");
        out.write("});\n});\n</script>\n");
    }
    
    
    public static void chartIPMIAudit(final String source, Writer out, int height) throws IOException {
        final String[] titles = {"Cloudmgr Fail", "Cloudmgr Success", "Console Fail", "Console Success", "Root Fail", "Root Success"};
        final String[] fields = {"cloudmgr_fail", "cloudmgr_success", "console_fail", "console_success", "root_fail", "root_success"};
        final String tag = "";

        Calendar c = Calendar.getInstance(); 
        StringBuilder categories = new StringBuilder();
        StringBuilder[] splines = new StringBuilder[fields.length];
        int i = 0;
        List<IPMIOperationAudit> auditLogList = IPMIStatusAccess.getIpmiAuditLog();
        // below is Mock data for local testing
        //List<IPMIOperationAudit> auditLogList = Arrays.asList(
        //        new IPMIOperationAudit("1.1.1.1", "cloudmgr", java.sql.Date.valueOf("2023-10-01"), -1),
        //        new IPMIOperationAudit("1.1.1.1", "cloudmgr", java.sql.Date.valueOf("2023-10-01"), 1),
        //        new IPMIOperationAudit("1.1.1.1", "console", java.sql.Date.valueOf("2023-10-01"), -1),
        //        new IPMIOperationAudit("1.1.1.1", "console", java.sql.Date.valueOf("2023-10-01"), 1),
        //        new IPMIOperationAudit("1.1.1.1", "root", java.sql.Date.valueOf("2023-10-01"), -1),
        //        new IPMIOperationAudit("1.1.1.1", "root", java.sql.Date.valueOf("2023-10-01"), 1)
        //);

        TreeSet<String> allDates = new TreeSet<>();
        if (auditLogList != null) {
            for (IPMIOperationAudit event : auditLogList) {
                try {
                    c.setTimeInMillis(event.getOperation_date().getTime());
                    String day = DateUtil.day(c);
                    allDates.add(day);
                } catch (Exception dpe) {
                    continue;
                }
            }
        }

        for (String date : allDates) {
            if (categories.length() > 0) {
                categories.append(",");
            }
            categories.append("'").append(date).append("'");
        }

        for (String field : fields) {
            Map<String, Long> map = new HashMap<String, Long>();
            if(auditLogList!=null) {
                for (IPMIOperationAudit event : auditLogList) {
                    String day = null;
                    if (!StringUtils.containsIgnoreCase(field, event.getAccount())) {
                        continue;
                    }
                    
                    if (StringUtils.containsIgnoreCase(field, "success") && event.getStatus()<0) {
                        continue;
                    }else if (StringUtils.containsIgnoreCase(field, "fail") && event.getStatus()>=0) {
                        continue;
                    }

                    try {
                        c.setTimeInMillis(event.getOperation_date().getTime());
                        day = DateUtil.day(c);
                    } catch (Exception dpe) {
                        continue;
                    }
                    map.put(day, map.getOrDefault(day, 0L) + 1);
                }
            }

            StringBuilder spline = new StringBuilder();
            for (String date : allDates) {
                if (spline.length() > 0) {
                    spline.append(",");
                }
                spline.append(map.getOrDefault(date, 0L));
            }
            splines[i] = spline;
            i++;
        }

        out.write("<div id='reportRemediation' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportRemediation').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {type: 'column' },");
        out.write("legend: { align: 'left', verticalAlign: 'top', floating: false, backgroundColor: 'white', borderColor: '#CCC', borderWidth: 1, shadow: false },");
        out.write("tooltip: { formatter: function() {return '<b>'+ this.x +'</b><br/>'+ this.series.name +': " + tag + "' + Highcharts.numberFormat(this.y, 0) +'<br/>'+ 'Total: " + tag + "'+ Highcharts.numberFormat(this.point.stackTotal, 0); } },");
        out.write("plotOptions: { column: { stacking: 'normal', dataLabels: { enabled: true, color: (Highcharts.theme && Highcharts.theme.dataLabelsColor) || 'white'}}},");
        out.write("xAxis: { categories: [" + categories.toString() + "] },");
        out.write("yAxis: { title: { text: ''}, stackLabels: { enabled: true, style: { fontWeight: 'bold', color: 'green'}, min: 0, formatter: function() {return '" + tag + "'+ Highcharts.numberFormat(this.total, 0);}}},");
        out.write("series: [");
        i = 0;
        for (String field : fields) {
            if (i > 0) {
                out.write(",");
            }
            out.write("{ name: '" + titles[i] + "',");
            out.write("  data: [");
            out.write(splines[i].toString());
            out.write("],dataLabels: {");
            out.write("  enabled: true,");
            out.write("  formatter: function() {");
            out.write("    return this.y === 0 ? '' : '" + tag + "' + Highcharts.numberFormat(this.y, 0);");
            out.write("  }");
            out.write("}}");
            i++;
        }
        out.write("]");
        out.write("});\n});\n</script>\n");
    }
    
    
    public static void chartLomStatus(final String source, Writer out, int height, List<LOMStatus> lomStatusList, String region, String seedetailFilterValue, String computeTypeFilterValue) throws IOException {
        final String[] titles = {"LOM unpingable", "LOM pingable"};
        final String[] fields = {"lom_unpingable", "lom_pingable"};
        final String[] colors = {"#BA4A00", "#27AE60"};

        final String tag = "";

        Calendar c = Calendar.getInstance(); 
        SimpleDateFormat sdfDate = new SimpleDateFormat("yyyy-MM-dd");
        StringBuilder categories = new StringBuilder();
        StringBuilder[] splines = new StringBuilder[fields.length];
        int i = 0;
        
        
        
        for (String field : fields) {
            Map<String, Long> map = new HashMap<String, Long>();
            if(lomStatusList!=null) {
                for (LOMStatus lom : lomStatusList) {
                	if(!StringUtils.equalsIgnoreCase(region, "all") && !StringUtils.equalsIgnoreCase(region, lom.getRegion())) {
                		continue;
                	}
                	if(StringUtils.equalsIgnoreCase(seedetailFilterValue, "exclude") && StringUtils.equalsIgnoreCase("seedetail", lom.getHealthstatus())) {
                		continue;
                	}
                	if(StringUtils.equalsIgnoreCase(computeTypeFilterValue, "warmcache") && !StringUtils.equalsIgnoreCase("Warm Cache", lom.getComputetype())) {
                		continue;
                	}else if(StringUtils.equalsIgnoreCase(computeTypeFilterValue, "production") && StringUtils.equalsIgnoreCase("Warm Cache", lom.getComputetype())) {
                		continue;
                	}
                    String day = null;
                    if (StringUtils.containsIgnoreCase(field, "lom_pingable") && lom.getStatus()>0 && lom.getError_type()<3 ) {
                        continue;
                    }else if (StringUtils.containsIgnoreCase(field, "lom_unpingable") && (lom.getStatus()==0 || lom.getError_type()>=3)) {
                        continue;
                    }
                    
                    try {
                        c.setTimeInMillis(sdfDate.parse(lom.getDate()).getTime());
                        day = DateUtil.day(c);
                    } catch (Exception dpe) {
                        continue;
                    }

                    Long v = map.get(day);
                    if (v == null) {
                        v = new Long(1);
                    } else {
                        v += 1;
                    }
                    map.put(day, v);
                }
            }

            StringBuilder spline = new StringBuilder();
            splines[i] = spline;
            TreeSet<String> sorted = new TreeSet(map.keySet());
            for (String key : sorted) {
                if (spline.length() > 0) {
                    spline.append(",");
                    if (i == 0) {
                        categories.append(",");
                    }
                }
                if (i == 0) {
                    categories.append("'").append(key).append("'");
                }
                spline.append(Long.toString(map.get(key)));
            }

            i++;
        }

        out.write("<div id='reportRemediation' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportRemediation').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {type: 'column' },");
        out.write("legend: { align: 'left', verticalAlign: 'top', floating: false, backgroundColor: 'white', borderColor: '#CCC', borderWidth: 1, shadow: false },");
        out.write("tooltip: { formatter: function() {return '<b>'+ this.x +'</b><br/>'+ this.series.name +': " + tag + "' + Highcharts.numberFormat(this.y, 0) +'<br/>'+ 'Total: " + tag + "'+ Highcharts.numberFormat(this.point.stackTotal, 0); } },");
        out.write("plotOptions: { column: { stacking: 'normal', dataLabels: { enabled: true, allowOverlap: true, padding: 0, color: (Highcharts.theme && Highcharts.theme.dataLabelsColor) || 'white'}}},");
        out.write("xAxis: { categories: [" + categories.toString() + "] },");
        out.write("yAxis: { title: { text: ''}, stackLabels: { enabled: true}},");
        out.write("series: [");
        i = 0;
        for (String field : fields) {
            if (i > 0) {
                out.write(",");
            }
            out.write("{ name: '" + titles[i] + "', color: '" + colors[i] + "',");
            out.write("  data: [");
            out.write(splines[i].toString());
            out.write("],dataLabels: {enabled: true,formatter: function() {return '" + tag + "'+ Highcharts.numberFormat(this.y/this.total*100, 1)+'%';}}}");
            i++;
        }
        out.write("]");
        out.write("});\n});\n</script>\n");
    }

    public static void chartRemediation(final String source, Writer out, int height)
        throws IOException {
        IndexManager indexManager = IndexManager.getInstance();
        if (!indexManager.hasIndex(source, IndexManager.REPORTS_INDEX)) {
            return;
        }
        ReportsIndex reports = (ReportsIndex)indexManager.getIndex(source,
            IndexManager.REPORTS_INDEX);
        if (reports == null && reports.getList() == null) {
            return;
        }

        final String[] titles = {"Remediated", "Rebooted Servers", "Rebooted VMs", "Recovered Servers", "Recovered VMs"};
        final String[] fields = {"marked_healthy", "servers_reboot", "vms_reset", "computes_deleted", "instances_deleted"};
        final String tag = "";

        long utcdelta = Chart.getLocalToUtcDelta();
        Calendar c = Calendar.getInstance(); 
        StringBuilder categories = new StringBuilder();
        StringBuilder[] splines = new StringBuilder[fields.length];
        int i = 0;
        for (String field : fields) {
            Map<String, Long> map = new HashMap<String, Long>();
            for (Entity report : reports.getList()) {
                String month = null;
                if (StringUtils.isBlank(report.get(field))) {
                    continue;
                }

                long lval = 0;
                try {
                    Date dutc = DateUtil.parse(report.getName());
                    c.setTimeInMillis((long)(dutc.getTime() - utcdelta));
                    month = DateUtil.month(c);
                    lval = Long.parseLong(report.get(field));
                } catch (Exception dpe) {
                    //ignore
                    continue;
                }


                Long v = map.get(month);
                if (v == null) {
                    v = new Long(lval);
                } else {
                    v += lval;
                }
                map.put(month, v);
            }

            StringBuilder spline = new StringBuilder();
            splines[i] = spline;
            TreeSet<String> sorted = new TreeSet(map.keySet());
            for (String key : sorted) {
                if (spline.length() > 0) {
                    spline.append(",");
                    if (i == 0) {
                        categories.append(",");
                    }
                }
                if (i == 0) {
                    categories.append("'").append(key).append("'");
                }
                spline.append(Long.toString(map.get(key)));
            }

            i++;
        }

        out.write("<div id='reportRemediation' style='min-width: 400px; height: " + height + "px; margin: 0 auto'></div>\n");
        out.write("<script type='text/javascript'>\n");
        out.write("$(function () {\n");
        out.write("$('#reportRemediation').highcharts({\n");
        out.write("title: {text:''},");
        out.write("chart: {type: 'column' },");
        out.write("legend: { align: 'left', verticalAlign: 'top', floating: true, backgroundColor: 'white', borderColor: '#CCC', borderWidth: 1, shadow: false },");
        out.write("tooltip: { formatter: function() {return '<b>'+ this.x +'</b><br/>'+ this.series.name +': " + tag + "' + Highcharts.numberFormat(this.y, 0) +'<br/>'+ 'Total: " + tag + "'+ Highcharts.numberFormat(this.point.stackTotal, 0); } },");
        out.write("plotOptions: { column: { stacking: 'normal', dataLabels: { enabled: true, color: (Highcharts.theme && Highcharts.theme.dataLabelsColor) || 'white'}}},");
        out.write("xAxis: { categories: [" + categories.toString() + "] },");
        out.write("yAxis: { title: { text: ''}, stackLabels: { enabled: true, style: { fontWeight: 'bold', color: 'green'}, min: 0, formatter: function() {return '" + tag + "'+ Highcharts.numberFormat(this.total, 0);}}},");
        out.write("series: [");
        i = 0;
        for (String field : fields) {
            if (i > 0) {
                out.write(",");
            }
            out.write("{ name: '" + titles[i] + "',");
            out.write("  data: [");
            out.write(splines[i].toString());
            out.write("],dataLabels: {enabled: true,formatter: function() {return '" + tag + "'+ Highcharts.numberFormat(this.y, 0);}}}");
            i++;
        }
        out.write("]");
        out.write("});\n});\n</script>\n");
    }
    
    /**
     * paint the trend chart for c3 hypervisor drift remediation.
     * @param out
     * @param height
     * @throws ParseException 
     * @throws IOException 
     */
    @lombok.Generated
	public static void chartC3DriftRemediationHypervisor(Writer out, int height) throws ParseException, IOException {
		Map<C3Drift, EntityResult> data = getDriftInfoFromIndexManager();
		Map<String, Integer> remediatedMap = filterByDate(data);
		String remediatedStr = convertChartData(remediatedMap);
		outputC3DriftRemediationHyperviosr(out, height, remediatedStr, null);
	}
	
	/**
	 * get all remediated hypervisors from index manager.
	 * @return
	 */
    @lombok.Generated
	public static Map<C3Drift, EntityResult> getDriftInfoFromIndexManager() {
		MessagingIndex mindex = (MessagingIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.MESSAGING_INDEX);
		EntityResult novaDriftRemediationJobResult = new EntityResult();
		EntityResult nsxRegDriftRemediationJobResult = new EntityResult();
		EntityResult nsxConnDriftRemediationJobResult = new EntityResult();
		EntityResult foremanDriftRemediationJobResult = new EntityResult();
		EntityResult zabbixDriftRemediationJobResult = new EntityResult();
		EntityResult disabledRemediationJobResult = new EntityResult();
		if (mindex != null) {
			List<Entity> allMessList = mindex.getList();
			novaDriftRemediationJobResult = mindex.find(C3Drift.novaDrift.getName(), 0, allMessList.size());
			nsxRegDriftRemediationJobResult = mindex.find(C3Drift.nsxRegDrift.getName(), 0, allMessList.size());
			nsxConnDriftRemediationJobResult = mindex.find(C3Drift.nsxConnDrift.getName(), 0, allMessList.size());
			foremanDriftRemediationJobResult = mindex.find(C3Drift.foremanDrift.getName(), 0, allMessList.size());
			zabbixDriftRemediationJobResult = mindex.find(C3Drift.zabbixDrift.getName(), 0, allMessList.size());
			disabledRemediationJobResult = mindex.find(C3Drift.disabled.getName(), 0, allMessList.size());
			Map<C3Drift, EntityResult> res = new HashMap<C3Drift, EntityResult>();
			res.put(C3Drift.novaDrift, novaDriftRemediationJobResult);
			res.put(C3Drift.nsxRegDrift, nsxRegDriftRemediationJobResult);
			res.put(C3Drift.nsxConnDrift, nsxConnDriftRemediationJobResult);
			res.put(C3Drift.foremanDrift, foremanDriftRemediationJobResult);
			res.put(C3Drift.zabbixDrift, zabbixDriftRemediationJobResult);
			res.put(C3Drift.disabled, disabledRemediationJobResult);
			return res;
		}
		return null;
	}
	
    @lombok.Generated
	private static Map<String, Integer> filterByDate(Map<C3Drift, EntityResult> data) throws ParseException {
		Map<String, Integer> remediatedMap = new TreeMap<String, Integer>();
		Iterator<Entry<C3Drift, EntityResult>> iterator = data.entrySet().iterator();
		DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
		Calendar cal = Calendar.getInstance();
		cal.add(Calendar.DATE, -30);
		Date onemonthbackdate = cal.getTime();
		while (iterator.hasNext()) {
			Entry<C3Drift, EntityResult> entry = iterator.next();
			EntityResult jobResult = entry.getValue();
			for (Entity entity : jobResult.getResult()) {
				String remediatedDate = getDateOnly(entity.get("date"));
				if (StringUtils.isBlank(remediatedDate)) {
					continue;
				}
				if (dateFormat.parse(remediatedDate).after(onemonthbackdate)) {
					if (remediatedMap.containsKey(remediatedDate)) {
						remediatedMap.put(remediatedDate, remediatedMap.get(remediatedDate) + 1);
					} else {
						remediatedMap.put(remediatedDate, 1);
					}
				}
			}
		}
		return remediatedMap;
    	}

	/**
	 * @param	key is date; value is count number.
	 * @return
	 */
    @lombok.Generated
	private static String convertChartData(Map<String, Integer> data) {
		int i = 0;
		StringBuilder remediatedhypervisors = new StringBuilder();
		for (String remediatedDate: data.keySet()) {
			long utc = 0;
			if (i>0) {
				remediatedhypervisors.append(",");
			}
			try {
				Date dutc = DateUtil.parse(remediatedDate);
				utc = dutc.getTime();
			} catch (Exception dpe) {
				LOG.ERROR(Chart.class, "Failed to convert date to long for remediatedDate : " + remediatedDate);
			}
			remediatedhypervisors.append("[" + utc).append(",");
			remediatedhypervisors.append(data.get(remediatedDate)).append("]");
			i++;
		}
		return remediatedhypervisors.toString();
	}
	
    @lombok.Generated
	private static void outputC3DriftRemediationHyperviosr(Writer out, int height, String data1, String data2) throws IOException {
		StringBuilder sb = new StringBuilder();
		sb.append("<div id='reportAlertedHypervisors' style='min-width: 300px; height: " + height + "px; margin: 0 auto'></div>\n");
		sb.append("<script type='text/javascript'>\n");
		sb.append("$(function () {\n");
		sb.append("$('#reportAlertedHypervisors').highcharts({\n");
		sb.append("title: {text:''},");
		sb.append("chart: {zoomType: 'xy' },");
		sb.append("legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},");
		sb.append("tooltip: {shared: true },");
		sb.append("xAxis: { type: 'datetime' },");
		sb.append("yAxis: [{ labels: { format: '{value}', style: { color: '#990033' } },");
		sb.append("  title: { text: ''}, min: 0 }],");
		sb.append("series: [{ name: 'Alerted', color: '#4572A7', type: 'spline',");
		sb.append("  data: [");
		sb.append(data1);
		sb.append("],},");
		sb.append(" {name: 'Remediated', color: '#89A54E', type: 'spline',");
		sb.append("  data: [");
		sb.append(data2);
		sb.append("],}]");
		sb.append("});\n});\n</script>\n");
		LOG.DEBUG(null, sb.toString());
		String s = sb.toString();
		out.write(s);
	}

    @lombok.Generated
	private static void getAlertsData(String alertType, Date onemonthbackdate, StringBuilder output) throws ParseException {
		DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
		Map<String, Integer> alertedMap = new TreeMap <String, Integer>();

		List<Alert> alerts = AlertAccess.getAlerts(alertType, PaasContext.getIntProperty("alertedHypervisors.metrics.maxdays", 30));
	   	for (Alert alert: alerts) {
    		//add date and count to alerted map
    		String alertedDate = getDateOnly(alert.getCreatedAt().toString());
    		if (StringUtils.isBlank(alertedDate)) {
    			continue;
    		}
    		if (dateFormat.parse(alertedDate).after(onemonthbackdate)) {
    			if (alertedMap.containsKey(alertedDate)) {
    				alertedMap.put(alertedDate, alertedMap.get(alertedDate) + 1);
    			} else {
    				alertedMap.put(alertedDate, 1);
    			}
    		}
    	}
    	//set default value for last 30 days if there are no alerts
    	Calendar today = Calendar.getInstance();
    	Date tempDate = today.getTime();
    	while (tempDate.after(onemonthbackdate)) {
    		String tempString = dateFormat.format(tempDate);
    		if (!alertedMap.containsKey(tempString)) {
    			alertedMap.put(tempString, 0);
    		}

    		today.add(Calendar.DATE, -1);
    		tempDate = today.getTime();
    	}

    	int i = 0;
    	for (String alertDate: alertedMap.keySet()) {
    		long utc = 0;
    		if (i > 0) {
    			output.append(",");
    		}
    		try {
    			Date dutc = DateUtil.parse(alertDate);
    			utc = dutc.getTime();
    		} catch (Exception dpe) {
    			LOG.ERROR(Chart.class, "Failed to convert date to long for alertDate : " + alertDate);
    		}

    		output.append("[" + utc).append(",");
    		output.append(alertedMap.get(alertDate)).append("]");
    		i++;
    	}
	}

    public static void chartAlerted(Writer out, int height) throws Exception {

    	MessagingIndex mindex = (MessagingIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance()
    		.getMaster(), IndexManager.MESSAGING_INDEX);

    	EntityResult jobResult = new EntityResult();
    	long startTime = System.currentTimeMillis() / 1000;
    	/*if (mindex != null) {
    		List<Entity> allMessList = mindex.getList();
    		jobResult = mindex.find("FaultyESXMigrationJob RR-OpenStratus _STRATUS_IAAS ASSET00 succeeded", 0,
    			allMessList.size());
    	}*/

    	//get the reboot success data from messaging index.
    	if (mindex != null) {
    		List<Entity> allMessList = mindex.getList();
    		jobResult = mindex.find("hypervisorping", 0, allMessList.size());
        }
    	LOG.INFO(Chart.class, String.format("take %s secs to query  hypervisorping from all message", System.currentTimeMillis() / 1000 - startTime));
    	startTime = System.currentTimeMillis() / 1000;

    	//get previous date
    	DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
    	Calendar cal = Calendar.getInstance();
    	cal.add(Calendar.DATE, -30);
    	Date onemonthbackdate = cal.getTime();

    	// Build alerts data
    	List<Alert.AlertType> alertTypes = AlertAccess.getAlertTypes();
    	StringBuilder[] alertsData = new StringBuilder[alertTypes.size()];
    	for(int index = 0; index < alertTypes.size(); index++) {
    		alertsData[index] = new StringBuilder();
    		getAlertsData(alertTypes.get(index).toString(),onemonthbackdate, alertsData[index]);
    	}

    	LOG.INFO(Chart.class, String.format("take %s secs to build alerts data", System.currentTimeMillis()/1000 -startTime));
    	
    	// Initialize the hypervisorRemediatedMap
    	Map<String, Integer> hypervisorRemediatedMap = new TreeMap<String, Integer>();
    	Calendar today = Calendar.getInstance();
    	Date tempDate = today.getTime();
    	while (tempDate.after(onemonthbackdate)) {
    		String tempString = dateFormat.format(tempDate);
    		hypervisorRemediatedMap.put(tempString, 0);
    		today.add(Calendar.DATE, -1);
    		tempDate = today.getTime();
    	}
    	// Populate the hypervisorRemediatedMap
    	for (Entity entity: jobResult.getResult()) {
    		String remediatedDate = getDateOnly(entity.get("date"));
    		if (StringUtils.isBlank(remediatedDate)) {
    			continue;
    		}
    		if (dateFormat.parse(remediatedDate).after(onemonthbackdate)) {
    			if (hypervisorRemediatedMap.containsKey(remediatedDate)) {
    				hypervisorRemediatedMap.put(remediatedDate, hypervisorRemediatedMap.get(remediatedDate) + 1);
    			} else {
    				hypervisorRemediatedMap.put(remediatedDate, 1);
    			}
    		}
    	}
    	// Build remediated hypervisors data
    	StringBuilder remediatedhypervisors = new StringBuilder();
    	int i = 0;
    	for (String remediatedDate: hypervisorRemediatedMap.keySet()) {
    		long utc = 0;
    		if (i > 0) {
    			remediatedhypervisors.append(",");
    		}
    		try {
    			Date dutc = DateUtil.parse(remediatedDate);
    			utc = dutc.getTime();
    		} catch (Exception dpe) {
    			LOG.ERROR(Chart.class, "Failed to convert date to long for remediatedDate : " + remediatedDate);
    		}

    		remediatedhypervisors.append("[" + utc).append(",");
    		remediatedhypervisors.append(hypervisorRemediatedMap.get(remediatedDate)).append("]");
    		i++;
    	}

    	String[] lineColors = {"#A6A6D2", "#82D900", "#4572A7", "#AE0000", "#2894FF", "#E1E100", "#00CACA", "#5CADAD", "#921AFF"};
    	StringBuilder sb = new StringBuilder();
    	sb.append("<div id='reportAlertedHypervisors' style='min-width: 300px; height: " + height +
    		"px; margin: 0 auto'></div>\n");
    	sb.append("<script type='text/javascript'>\n");
    	sb.append("$(function () {\n");
    	sb.append("$('#reportAlertedHypervisors').highcharts({\n");
    	sb.append("title: {text:''},");
    	sb.append("chart: {zoomType: 'xy' },");
    	sb.append(
    		"legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},"
    	);
    	sb.append("tooltip: {shared: true },");
    	sb.append("xAxis: { type: 'datetime' },");
    	sb.append("yAxis: [{ labels: { format: '{value}', style: { color: '#990033' } },");
    	sb.append("  title: { text: ''}, min: 0 }],");

    	sb.append("series: [");

    	for(int index = 0; index < alertTypes.size(); index++) {
    		LOG.DEBUG(Chart.class, "graph data "+alertsData[index].toString());
    		sb.append("{ name: '");
    		sb.append(alertTypes.get(index));
    		sb.append("', color: '");
    		sb.append(lineColors[index % lineColors.length]);
    		sb.append("', type: 'spline', data: [");
        	sb.append(alertsData[index].toString());
        	sb.append("],},");
    	}

    	sb.append(" {name: 'Hypervisor Remediated(Down+ReadOnly)', color: '#89A54E', type: 'spline',");
    	sb.append("  data: [");
    	sb.append(remediatedhypervisors.toString());
    	sb.append("],}");
    	
    	sb.append("]");
    	
    	sb.append("});\n});\n</script>\n");
    	LOG.DEBUG(Chart.class, sb.toString());
    	String s = sb.toString();
    	out.write(s);
    }

    /**
     * faulty alert chart
     * @param out
     * @return
     */
    public static void faultyAlertChart(Writer out){
    	try {
    		Calendar calendar = Calendar.getInstance();
        	int days = PaasContext.getIntProperty("heatmap.faultyalerts.chart.days", 30);
        	calendar.add(Calendar.DAY_OF_MONTH, -days);
        	String startDate = DateUtil.formatLocal(calendar);
        	String endDate = DateUtil.formatLocal(new Date());
        	StorageManager storageManager = StorageFactory.createStorageManager();
        	List<FaultyAlert> faultyAlerts = storageManager.getFaultyEventsWithinTimeRange(startDate, endDate);
        	Map<String, Integer> chartMap = new TreeMap <String, Integer>();
        	Map<String, TreeMap<String, Integer>> domainsMap = new HashMap<String,TreeMap<String,Integer>>();
        	if(null != faultyAlerts && !faultyAlerts.isEmpty()){
        		for(FaultyAlert fAlert : faultyAlerts){
        			String assetid = fAlert.getAlert().getTarget();
        			String cTime = fAlert.getCreateTime();
        			String day = DateUtil.day(DateUtil.parse(cTime));
        			if(chartMap.containsKey(day)){
        				chartMap.put(day, chartMap.get(day)+1);
        			}else{
        				chartMap.put(day, 1);
        			}

        			EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
    						"asset:" + assetid.toLowerCase(), 1, false);
        			if(null != result && result.getTotalNum() > 0){
        				String rr = result.getSingle().get(StateConstants.RESERVED_RESOURCE);
        				if(StringUtils.isNotBlank(rr)){
        					TreeMap<String, Integer> dMap = null;
        					if(domainsMap.containsKey(rr)){
        						dMap = domainsMap.get(rr);
        						if(dMap.containsKey(day)){
        							dMap.put(day, dMap.get(day)+1);
        						}else{
        							dMap.put(day, 1);
        						}
        					}else{
        						dMap = new TreeMap<>();
        						dMap.put(day, 1);
        					}
        					domainsMap.put(rr, dMap);
        				}
        			}
        		}
        	}
        	
        	StringBuffer charData = new StringBuffer();
        	int i = 0;
        	for(String cDate : chartMap.keySet()){
        		long utc = 0;
        		if (i > 0) {
        			charData.append(",");
        		}
        		try {
        			Date dutc = DateUtil.parse(cDate);
        			utc = dutc.getTime();
        		} catch (Exception dpe) {
        			LOG.ERROR(Chart.class, "Failed to convert date to long for alertDate : " + cDate);
        		}

        		charData.append("[" + utc).append(",");
        		charData.append(chartMap.get(cDate)).append("]");
        		i++;
        	}
        	LOG.DEBUG(Chart.class, "build alert data "+charData.toString());
        	List<String> domainList = new ArrayList<>(domainsMap.keySet());
        	Map<String, StringBuffer> domainDataMap = new HashMap<>();
        	for(String domain : domainList){
        		TreeMap<String, Integer> domainTree = domainsMap.get(domain);
        		StringBuffer domainBuffer = new StringBuffer();
        		int k = 0;
        		for(String key : domainTree.keySet()){
        			long utc = 0;
            		if (k> 0) {
            			domainBuffer.append(",");
            		}
            		try {
            			Date dutc = DateUtil.parse(key);
            			utc = dutc.getTime();
            		} catch (Exception dpe) {
            			LOG.ERROR(Chart.class, "Failed to convert date to long for alertDate : " + key);
            		}

            		domainBuffer.append("[" + utc).append(",");
            		domainBuffer.append(domainTree.get(key)).append("]");
            		k++;
        		}
        		domainDataMap.put(domain, domainBuffer);
        	}
        	
        	StringBuilder sb = new StringBuilder();
        	sb.append("<div id='faultyAlertedReport' style='min-width: 300px; height: " + 300 +
        		"px; margin: 0 auto'></div>\n");
        	sb.append("<script type='text/javascript'>\n");
        	sb.append("$(function () {\n");
        	sb.append("$('#faultyAlertedReport').highcharts({\n");
        	sb.append("title: {text:''},");
        	sb.append("chart: {zoomType: 'xy' },");
        	sb.append(
        		"legend: {layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},"
        	);
        	sb.append("tooltip: {shared: true },");
        	sb.append("xAxis: { type: 'datetime' },");
        	sb.append("yAxis: [{ labels: { format: '{value}', style: { color: '#990033' } },");
        	sb.append("  title: { text: ''}, min: 0 }],");

        	sb.append("series: [");
        	int index = 0;
        	String[] lineColors = {"#A6A6D2", "#82D900", "#4572A7", "#AE0000", "#2894FF", "#E1E100", "#00CACA", "#5CADAD", "#921AFF"};
        	for(Entry<String, StringBuffer> entry : domainDataMap.entrySet()){
        		sb.append("{ name: '");
        		sb.append(entry.getKey());
        		sb.append("', color: '");
        		sb.append(lineColors[index % lineColors.length]);
        		sb.append("', type: 'spline', data: [");
            	sb.append(entry.getValue().toString());
            	sb.append("],},");
            	++index;
        	}
        	
        	sb.append(" {name: 'FaultyAlerts Report', color: '#89A54E', type: 'spline',");
        	sb.append("  data: [");
        	sb.append(charData.toString());
        	sb.append("],}");
        	
        	sb.append("]");
        	
        	sb.append("});\n});\n</script>\n");
        	LOG.DEBUG(Chart.class, sb.toString());
        	String s = sb.toString();
        	out.write(s);
		} catch (Exception e) {
		    LOG.ERROR(Chart.class, e, "error drawing faulty report");
		}
    }
    public static String getDateOnly(String dateWithTime) {
    	try {
    		Date d = new SimpleDateFormat("yyyy-MM-dd").parse(dateWithTime);
    		SimpleDateFormat format1 = new SimpleDateFormat("yyyy-MM-dd");
    		return format1.format(d);
    	} catch (Exception e) {
    		return null;
    	}
    }
    
    public static long getLocalToUtcDelta() {
        Calendar local = Calendar.getInstance();
        local.clear();
        local.set(1970, Calendar.JANUARY, 1, 0, 0, 0);
        return local.getTimeInMillis();
    }
}