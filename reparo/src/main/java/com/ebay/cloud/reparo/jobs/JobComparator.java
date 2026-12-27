package com.ebay.cloud.reparo.jobs;

import java.io.Serializable;
import java.util.Comparator;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;

public class JobComparator {

    public static class JobStatusComparator implements Comparator<JobStatus>,
        Serializable {
        private static final long serialVersionUID = -436634782133913598L;
        @Override
        public int compare(final JobStatus j1, final JobStatus j2) {
        	if (j1 == null && j2 == null) {
                return 0;
            }

            if (j1 != null && j2 == null) {
                return -1;
            }

            if (j1 == null) {
                return 1;
            }
            
            if(j1.getCreated() == null && j2.getCreated() == null) {
            	return 0;
            }
            
            if(j1.getCreated() != null && j2.getCreated() == null) {
            	return -1;
            }
            
            if(j1.getCreated() == null) {
            	return 1;
            }

            return j2.getCreated().compare(j1.getCreated());
        }
    }

    public static class JobDetailComparator implements Comparator<JobStatusDetails>,
        Serializable {
        private static final long serialVersionUID = -436634782133913597L;
        @Override
        public int compare(final JobStatusDetails j1, final JobStatusDetails j2) {
        	if (j1 == null && j2 == null) {
                return 0;
            }

            if (j1 != null && j2 == null) {
                return -1;
            }

            if (j1 == null) {
                return 1;
            }
            
            if(j1.getCreated() == null && j2.getCreated() == null) {
            	return 0;
            }
            
            if(j1.getCreated() != null && j2.getCreated() == null) {
            	return -1;
            }
            
            if(j1.getCreated() == null) {
            	return 1;
            }

            return j2.getCreated().compareTo(j1.getCreated());
        }
    }
}
