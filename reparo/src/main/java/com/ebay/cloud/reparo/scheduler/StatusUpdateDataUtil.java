package com.ebay.cloud.reparo.scheduler;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobDataMap;

public class StatusUpdateDataUtil {

    public static StatusUpdateData createStatusUpdate(final String namespace, final JobDataMap map) {
        final String countKey = JobUtils.generateKeyName(namespace, JobUtils.KEY_COUNT);
        final String id = nextStatusUpdateId(map, countKey);
        final String statusUpdateId = JobUtils.generateKeyName(namespace, id);
        return new StatusUpdateData(map, statusUpdateId);
    }

    private static String nextStatusUpdateId(final JobDataMap map, final String countKey) {
        int size = 1;

        if (map.containsKey(countKey)) {
            size = map.getInt(countKey) + 1;
        }
        map.put(countKey, size);
        
        return String.valueOf(size - 1);
    }

    public static StatusUpdateData[] getStatusUpdateData(String namespace, JobDataMap map) {
        List<StatusUpdateData> statusUpdateDatas = new ArrayList<StatusUpdateData>();
        
        int size = getStatusUpdateSize(namespace, map);
        
        String id;
        
        for (int i = 0; i < size; i++) {
        	id = JobUtils.generateKeyName(namespace, String.valueOf(i));
        	
        	if (hasData(id, map)) {
        		statusUpdateDatas.add(new StatusUpdateData(map, id));
        	}
        }
        
        StatusUpdateData[] result = new StatusUpdateData[statusUpdateDatas.size()];
        return statusUpdateDatas.toArray(result);
    }

    public static StatusUpdateData getLastStatusUpdateDate(String namespace, JobDataMap map) {
        final long size = getStatusUpdateSize(namespace, map);
        
        String id =  JobUtils.generateKeyName(namespace, String.valueOf(size - 1));
        
        if (size > 0 && hasData(id, map)) {
            return new StatusUpdateData(map, id);
        }
        
        return null;
    }
    
    //Check if the data has been removed
	public static boolean hasData(String id, JobDataMap jobDataMap) {
		String formattedId = id;
		if (StringUtils.contains(formattedId, ".")) {
			formattedId = StringUtils.replace(formattedId, ".", "_");
		}
		return jobDataMap.get(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATEEXECUTIONSTATUS)) != null
				|| jobDataMap.get(JobUtils.generateKeyName(formattedId, JobUtils.KEY_STATUSUPDATEMESSAGE)) != null;
	}

    private static int getStatusUpdateSize(String namespace, JobDataMap map) {
        final String countKey = JobUtils.generateKeyName(namespace, JobUtils.KEY_COUNT);

        if (map.containsKey(countKey)) {
            return map.getInt(countKey);
        }
        return 0;
    }
}
