package com.ebay.cloud.reparo.util;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.time.FastDateFormat;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateSearch;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;


public class SherlockHealth {

    public void sherlockHealthStatus(final String source, final Entity entity, 
        final boolean calcAvg, int duration) {
        if (PaasContext.getBooleanProperty("ctx.sherlock.enable", false)) {
            ExecutorService executor = PaasContext.newFixedThreadPool(4, 90000);
            List<Future<Void>> futures = new ArrayList<Future<Void>>();
            
            try {
                String fqdn =  entity.contains(StateConstants.FQDN) ?
                    entity.get(StateConstants.FQDN) : null;
                if (StringUtils.isBlank(fqdn)) {
                    return;
                }
                FastDateFormat gdf = FastDateFormat.getInstance("yyyy/MM/dd-HH:mm:ss");
                Calendar now = Calendar.getInstance();
                now.add(Calendar.MINUTE, -120);
                
                //calculate cpu used using sherlock
                final String cpuurl = PaasContext.getProperty("ctx.sherlock.uri") + 
                    "/q?start=" + gdf.format(now) +
                    "&end=" + gdf.format(Calendar.getInstance()) +
                    "&m=avg:stratus.sys.cpuTotal.STATE.60s%7Bfqdn=" + fqdn + "%7D&format=json";
                LOG.DEBUG(SherlockHealth.class, "Request: " + cpuurl);
                
                futures.add(executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {             
                       JSONObject datapointsArr = getJSON(cpuurl);
                       if (!calcAvg) {
                           entity.set(StateConstants.SHERLOCK_CPU_STATUS, datapointsArr.getJSONArray("DataPoints").toString());
                       } else {
                           List<Integer> cpuList = new ArrayList<Integer>();
                           JSONArray cpuArr = datapointsArr.getJSONArray("DataPoints");
                           cpuList = collectDataPoints(cpuArr);
                           entity.set(StateConstants.SHERLOCK_CPU_STATUS, Integer.toString(calculateAverage(cpuList)));
                       }
                       
                       return null;
                    }
                }));
                
                
                //calculate memory usage using sherlock
                final String memurl = PaasContext.getProperty("ctx.sherlock.uri") + 
                    "/q?start=" + gdf.format(now) +
                    "&end=" + gdf.format(Calendar.getInstance()) +
                    "&m=avg:stratus.sys.memoryUsed.STATE.60s%7Bfqdn=" + fqdn + "%7D&format=json";
                
                futures.add(executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {             
                       JSONObject memdatapointsArr = getJSON(memurl);
                       if (!calcAvg) {
                           entity.set(StateConstants.SHERLOCK_MEMORY_STATUS, memdatapointsArr.getJSONArray("DataPoints").toString());
                       } else {
                           List<Integer> memList = new ArrayList<Integer>();
                           JSONArray memArr = memdatapointsArr.getJSONArray("DataPoints");
                           memList = collectDataPoints(memArr);
                           entity.set(StateConstants.SHERLOCK_MEMORY_STATUS, Integer.toString(calculateAverage(memList)));
                       }
                       
                       return null;
                    }
                }));
                
                
                //calculate disk usage using sherlock
                final String diskurl = PaasContext.getProperty("ctx.sherlock.uri") + 
                    "/q?start=" + gdf.format(now) +
                    "&end=" + gdf.format(Calendar.getInstance()) +
                    "&m=avg:stratus.sys.diskUsage.STATE.60s%7Bfqdn=" + fqdn + "%7D&format=json";
                futures.add(executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {             
                       JSONObject diskdatapointsArr = getJSON(diskurl);
                       if (!calcAvg) {
                           entity.set(StateConstants.SHERLOCK_DISK_STATUS, diskdatapointsArr.getJSONArray("DataPoints").toString());
                       } else {
                           List<Integer> diskList = new ArrayList<Integer>();
                           JSONArray diskArr = diskdatapointsArr.getJSONArray("DataPoints");
                           diskList = collectDataPoints(diskArr);
                           entity.set(StateConstants.SHERLOCK_DISK_STATUS, Integer.toString(calculateAverage(diskList)));
                       }
                       return null;
                    }
                }));
                
                executor.shutdown();
                // Wait for up to 20 seconds for all threads to finish
                executor.awaitTermination(20, TimeUnit.SECONDS);
                if ("ServiceInstance".equalsIgnoreCase(entity.getType())) {
                    addSherlockAvgToAppSvc(source, entity);
                }
            } catch (Exception e) {
                LOG.DEBUG(SherlockHealth.class, 
                    "Exception occured while getting info from sherlock for " +entity.getName() +
                    " : " + (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
            } finally {
                for (Future<Void> future : futures) {
                    if (!future.isDone()) {
                        future.cancel(true);
                    }
                }
                executor.shutdownNow();
            }
        }      
    }
    
    public void avgAppSvcSherlockData(EntityResult instances, Entity appsvc) {
        final List <Integer> cpustatus = Collections.synchronizedList(new ArrayList<Integer>());
        final List <Integer> diskstatus = Collections.synchronizedList(new ArrayList<Integer>());
        final List <Integer> memstatus = Collections.synchronizedList(new ArrayList<Integer>());
        ExecutorService executor = PaasContext.newFixedThreadPool(20, 30000);
        Collection<Callable<Boolean>> tasks = new ArrayList<Callable<Boolean>>();
        try {
            int count = 0;
            for (final Entity instance : instances.getResult()) {
                if (count > PaasContext.getIntProperty("sherlock.avg.instancecount", 20)) {
                    break;
                }
                count ++;
                tasks.add(new Callable<Boolean>() {
                    public Boolean call() throws Exception {
                        sherlockHealthStatus(IndexManager.getInstance().getMaster(), 
                            instance, true, 
                            PaasContext.getIntProperty("sherlock.avg.duration", -10080));
                        if (instance
                                .contains(StateConstants.SHERLOCK_CPU_STATUS)) {
                            cpustatus.add(Integer.parseInt(instance
                                    .get(StateConstants.SHERLOCK_CPU_STATUS)));
                        }

                        if (instance
                                .contains(StateConstants.SHERLOCK_DISK_STATUS)) {
                            diskstatus.add(Integer.parseInt(instance
                                    .get(StateConstants.SHERLOCK_DISK_STATUS)));
                        }

                        if (instance
                                .contains(StateConstants.SHERLOCK_MEMORY_STATUS)) {
                            memstatus.add(Integer.parseInt(instance
                                    .get(StateConstants.SHERLOCK_MEMORY_STATUS)));
                        }
                        return true;
                    }
                });                    
            }
            executor.invokeAll(tasks, 10, TimeUnit.SECONDS);
            executor.shutdown();
            appsvc.set(StateConstants.SHERLOCK_AVG_CPU_STATUS, String.valueOf(calculateAverage(cpustatus)));
            appsvc.set(StateConstants.SHERLOCK_AVG_DISK_STATUS, String.valueOf(calculateAverage(diskstatus)));
            appsvc.set(StateConstants.SHERLOCK_AVG_MEMORY_STATUS, String.valueOf(calculateAverage(memstatus)));
        } catch (Exception e) {
            LOG.DEBUG(SherlockHealth.class, 
                "Exception occured while getting avg info from sherlock for " + appsvc.getName() + 
                " : " + (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally {
            executor.shutdownNow();
        }
        
    }
    
    private JSONObject getJSON(String url) throws Exception {
        String resp = NetworkUtil.perform(url, NetworkUtil.VIPCHECK_TIMEOUT);
        JSONArray datapoints = new JSONArray();
        if (!StringUtils.isBlank(resp)) {
            datapoints = JSONArray.fromObject(resp);
            return (JSONObject)datapoints.get(0);
        }      
        return null;
    }
    
    private int calculateAverage(List <Integer> points) {
        if (points == null || points.isEmpty()) {
            return 0;
        }

        double sum = 0;
        for (Integer point : points) {
            sum += point;
        }

        return (int) (sum / points.size());
    }
    
    private List<Integer> collectDataPoints(JSONArray datapointsArr) {
        List<Integer> datapointList = new ArrayList<Integer>();
        for (int i=0; i<datapointsArr.size(); i++) {
            JSONArray datapoint = (JSONArray) datapointsArr.get(i);
            datapointList.add(Integer.parseInt(datapoint.get(1).toString()));
        }
        return datapointList;
    }
    
    private void addSherlockAvgToAppSvc(final String source, Entity entity) 
        throws Exception {
        if (!IndexManager.getInstance().hasIndex(source, IndexManager.TYPEAHEAD_INDEX)) {
            return;
        }
        
        String appService = entity.get(StateConstants.APPSERVICE_ID);
        if (appService == null) {
            return;
        }
        Entity appsvc = StateSearch.getAppServiceDetails(appService);
        String appLbl = appsvc.get(StateConstants.LABEL);
        EntityResult mresult = IndexManager.getInstance().find(source, "app:"+appLbl, 5, true);
        if (mresult != null && mresult.getTotalNum() >0) {
            for(Entity e : mresult.getResult()) {
                if (!"Production".equalsIgnoreCase(e.get(StateConstants.CLASS_OF_SERVICE))) {
                    continue;
                }
                if (e.contains("avgcpu") && e.contains("avgmem") &&
                        e.contains("avgdisk")) {
                    entity.set(StateConstants.SHERLOCK_AVG_CPU_STATUS, e.get("avgcpu"));
                    entity.set(StateConstants.SHERLOCK_AVG_DISK_STATUS, e.get("avgdisk"));
                    entity.set(StateConstants.SHERLOCK_AVG_MEMORY_STATUS, e.get("avgmem"));
                }
            }  
        }    
    }
}
