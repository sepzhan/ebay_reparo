package com.ebay.cloud.reparo.api.data.converters;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.v1.common.types.JobId;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.ebay.cloud.v1.common.types.TaskStatus;
import com.ebay.cloud.v1.common.types.StatusUpdate;
import com.ebay.cloud.v1.common.types.StatusLevel;
import com.ebay.cloud.v1.common.types.ExecutionStatus;

import com.thoughtworks.xstream.converters.Converter;
import com.thoughtworks.xstream.converters.MarshallingContext;
import com.thoughtworks.xstream.converters.UnmarshallingContext;
import com.thoughtworks.xstream.io.HierarchicalStreamReader;
import com.thoughtworks.xstream.io.HierarchicalStreamWriter;
import org.apache.commons.lang.StringUtils;
import java.util.List;
import java.util.Date;

public class JobStatusConverter implements Converter {
    @SuppressWarnings("rawtypes")
	public boolean canConvert(Class type) {
        return type.equals(JobStatus.class);
    }

    public void marshal(Object obj, HierarchicalStreamWriter hwriter,
                        MarshallingContext ctx)
    {
        JobStatus jobStatus = (JobStatus)obj;
        EbayJsonWriter writer = (EbayJsonWriter)hwriter;

        JobId jobId = jobStatus.getJobId();
        writer.startNode("jobid", String.class);
        writer.setValue(jobId.getId());
        writer.endNode();

        writer.startNode("name", String.class);
        writer.setValue(jobStatus.getName());
        writer.endNode();

        writer.startNode("action", String.class);
        writer.setValue(StringUtils.isEmpty(jobStatus.getAction()) ? "" : jobStatus.getAction());
        writer.endNode();

        writer.startNode("owner", String.class);
        if (!StringUtils.isEmpty(jobStatus.getOwner())) {
            writer.setValue(jobStatus.getOwner());
        }
        writer.endNode();

        String executionStatus = jobStatus.getExecutionStatus().value();
        writer.startNode("executionStatus", String.class);
        writer.setValue(executionStatus);
        writer.endNode();

        writer.startNode("status", String.class);
        writer.setValue(jobStatus.getStatusLevel().toString());
        writer.endNode();

        writer.startNode("createdTime", Integer.class);
        long ctime = 0;
        if (jobStatus.getCreated() != null) {
            ctime = jobStatus.getCreated().toGregorianCalendar().getTime().getTime();
            writer.setValue(Long.toString(ctime / 1000));
        }
        writer.endNode();

        writer.startNode("startTime", Integer.class);
        long stime = 0;
        if (jobStatus.getStartTime() != null) {
            stime = jobStatus.getStartTime().toGregorianCalendar().getTime().getTime();
            writer.setValue(Long.toString(stime / 1000));
        }
        writer.endNode();

        long etime = 0;
        writer.startNode("endTime", Integer.class);
        if (jobStatus.getEndTime() != null) {
            etime = jobStatus.getEndTime().toGregorianCalendar().getTime().getTime();
            writer.setValue(Long.toString(etime / 1000));
        }
        writer.endNode();

        etime = ConverterUtil.getEndTime(executionStatus, etime);
        writer.startNode("duration", String.class);
        if (ctime > 0 && etime > 0) {
            writer.setValue(DateUtil.duration(etime - ctime)); 
        }
        writer.endNode();

        writer.startNode("percentComplete", Integer.class);
        writer.setValue(Integer.toString(jobStatus.getPercentComplete()));
        writer.endNode();

        writer.startNode("statusMessage", String.class);
        writer.setValue(StringUtils.isEmpty(jobStatus.getStatusMessage()) ? "" : jobStatus.getStatusMessage());
        writer.endNode();

        writer.startNode("result", String.class);
        String result = jobStatus.getResult() == null ? "" : jobStatus.getResult().toString();
        if ("null".equalsIgnoreCase(result)) {
            result = "";
        }
        writer.setValue(result);
        writer.endNode();

        if (jobStatus.getStatusUpdate() != null && jobStatus.getStatusUpdate().size() > 0) {
            writer.startNode("statusUpdate", List.class);
            for (StatusUpdate statusUpdate : jobStatus.getStatusUpdate()) {
                writer.startNode("update");
                ctx.convertAnother(statusUpdate);
                writer.endNode();
            }
            writer.endNode();
        }

        if (jobStatus.getTaskStatus() != null && jobStatus.getTaskStatus().size() > 0) {
            writer.startNode("taskStatus", List.class);
            for (TaskStatus taskStatus : jobStatus.getTaskStatus()) {
                writer.startNode("status");
                ctx.convertAnother(taskStatus);
                writer.endNode();
            }
            writer.endNode();
        }

        if (jobStatus.getChildJobStatus() != null && jobStatus.getChildJobStatus().size() > 0) {
            writer.startNode("childJobStatus", List.class);
            for (JobStatus jStatus : jobStatus.getChildJobStatus())
            {
                writer.startNode("jobStatus", List.class);
                ctx.convertAnother(jStatus);
                writer.endNode();
            }
            writer.endNode();
        }
    }

    public Object unmarshal(HierarchicalStreamReader reader, UnmarshallingContext ctx) { //NOSONAR
        JobStatus jobStatus = new JobStatus();
        while (reader.hasMoreChildren())
        {
            reader.moveDown();
            if ("jobid".equals(reader.getNodeName())) {
                com.ebay.cloud.v1.common.types.JobId j = new com.ebay.cloud.v1.common.types.JobId();
                j.setId(reader.getValue());

                jobStatus.setJobId(j);
            } else if ("name".equals(reader.getNodeName())) {
                jobStatus.setName(reader.getValue());
            } else if ("action".equals(reader.getNodeName())) {
                jobStatus.setAction(reader.getValue());
            } else if ("owner".equals(reader.getNodeName())) {
                jobStatus.setOwner(reader.getValue());
            } else if ("executionStatus".equals(reader.getNodeName())) {
                jobStatus.setExecutionStatus(ConverterUtil.getExecutionStatus(reader.getValue()));
            } else if ("status".equals(reader.getNodeName())) {
                if ("all".equalsIgnoreCase(reader.getValue()))
                    jobStatus.setStatusLevel(StatusLevel.ALL);
                else if ("task".equalsIgnoreCase(reader.getValue()))
                    jobStatus.setStatusLevel(StatusLevel.TASK);
                else if ("job".equalsIgnoreCase(reader.getValue()))
                    jobStatus.setStatusLevel(StatusLevel.JOB);
            } else if ("createdTime".equals(reader.getNodeName())) {
                if (!StringUtils.isBlank(reader.getValue())) {
                    jobStatus.setCreated(DateUtil.newXMLGregorianCalendar(reader.getValue(), true));
                }
            } else if ("startTime".equals(reader.getNodeName())) {
                if (!StringUtils.isBlank(reader.getValue())) {
                    jobStatus.setStartTime(DateUtil.newXMLGregorianCalendar(reader.getValue(), true));
                }
            } else if ("endTime".equals(reader.getNodeName())) {
                if (!StringUtils.isBlank(reader.getValue())) {
                    jobStatus.setEndTime(DateUtil.newXMLGregorianCalendar(reader.getValue(), true));
                }
            } else if ("percentComplete".equals(reader.getNodeName())) {
                if (!StringUtils.isBlank(reader.getValue())) {
                    jobStatus.setPercentComplete(Integer.parseInt(reader.getValue()));
                }
            } else if ("statusMessage".equals(reader.getNodeName())) {
                jobStatus.setStatusMessage(reader.getValue());
            } else if ("result".equals(reader.getNodeName())) {
                jobStatus.setResult(reader.getValue());
            } else if ("statusUpdate".equals(reader.getNodeName())) {
                reader.moveDown();
                while (reader.hasMoreChildren()) {
                    reader.moveDown();
                    jobStatus.getStatusUpdate().add((StatusUpdate)ctx.convertAnother(jobStatus, StatusUpdate.class));
                    reader.moveUp();
                }
                reader.moveUp();
            } else if ("taskStatus".equals(reader.getNodeName())) {
                reader.moveDown();
                while (reader.hasMoreChildren()) {
                    reader.moveDown();
                    jobStatus.getTaskStatus().add((TaskStatus)ctx.convertAnother(jobStatus, TaskStatus.class));
                    reader.moveUp();
                }
                reader.moveUp();
            } else if ("childJobStatus".equals(reader.getNodeName())) {
                reader.moveDown();
                while (reader.hasMoreChildren()) {
                    reader.moveDown();
                    jobStatus.getChildJobStatus().add((JobStatus)ctx.convertAnother(jobStatus, JobStatus.class));
                    reader.moveUp();
                }
                reader.moveUp();
            }

            reader.moveUp();
        }
        return jobStatus;
    }
}
