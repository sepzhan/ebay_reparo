package com.ebay.cloud.reparo.api.data.converters;

import com.ebay.cloud.v1.common.types.ExecutionStatus;

public class ConverterUtil
{
    public static ExecutionStatus getExecutionStatus(String value) {
        if ("scheduled".equalsIgnoreCase(value))
            return ExecutionStatus.SCHEDULED;
        else if ("running".equalsIgnoreCase(value))
            return ExecutionStatus.RUNNING;
        else if ("paused".equalsIgnoreCase(value))
            return ExecutionStatus.PAUSED;
        else if ("completed".equalsIgnoreCase(value))
            return ExecutionStatus.COMPLETED;
        else if ("cancel_in_progress".equalsIgnoreCase(value))
            return ExecutionStatus.CANCEL_IN_PROGRESS;
        else if ("cancelled".equalsIgnoreCase(value))
            return ExecutionStatus.CANCELLED;
        else if ("failed".equalsIgnoreCase(value))
            return ExecutionStatus.FAILED;
        return ExecutionStatus.UNKNOWN;
    }


    public static long getEndTime(String status, long etime) {
        if (etime == 0 &&
            ("SUBMITTED".equalsIgnoreCase(status) ||
             "SCHEDULED".equalsIgnoreCase(status) ||
             "EXECUTING".equalsIgnoreCase(status) ||
             "PAUSED".equalsIgnoreCase(status) ||
             "RUNNING".equalsIgnoreCase(status) ||
             "COMPLETED".equalsIgnoreCase(status))) {
            return (new java.util.Date()).getTime();
        }

        return etime;
    }
}
