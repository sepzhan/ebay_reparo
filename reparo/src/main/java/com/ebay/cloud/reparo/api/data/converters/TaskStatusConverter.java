package com.ebay.cloud.reparo.api.data.converters;

import java.util.Date;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.StatusUpdate;
import com.ebay.cloud.v1.common.types.TaskStatus;
import com.thoughtworks.xstream.converters.Converter;
import com.thoughtworks.xstream.converters.MarshallingContext;
import com.thoughtworks.xstream.converters.UnmarshallingContext;
import com.thoughtworks.xstream.io.HierarchicalStreamReader;
import com.thoughtworks.xstream.io.HierarchicalStreamWriter;

public class TaskStatusConverter implements Converter
{
    @SuppressWarnings("rawtypes")
	public boolean canConvert(Class type)
    {
        return type.equals(TaskStatus.class);
    }

    public void marshal(Object obj, HierarchicalStreamWriter hwriter,
                        MarshallingContext ctx)
    {
        TaskStatus taskStatus = (TaskStatus)obj;
        EbayJsonWriter writer = (EbayJsonWriter)hwriter;

        writer.startNode("taskId", String.class);
        writer.setValue(taskStatus.getTaskId());
        writer.endNode();

        writer.startNode("name", String.class);
        writer.setValue(taskStatus.getName());
        writer.endNode();

        writer.startNode("createdTime", Integer.class);
        long ctime = 0;
        if (taskStatus.getCreated() != null) {
            ctime = taskStatus.getCreated().toGregorianCalendar().getTime().getTime();
            writer.setValue(Long.toString(ctime / 1000));
        }
        writer.endNode();

        writer.startNode("startTime", Integer.class);
        long stime = 0;
        if (taskStatus.getStartTime() != null) {
            ctime = taskStatus.getStartTime().toGregorianCalendar().getTime().getTime();
            writer.setValue(Long.toString(stime / 1000));
        }
        writer.endNode();

       long etime = 0;
        writer.startNode("endTime", Integer.class);
        if (taskStatus.getEndTime() != null) {
            etime = taskStatus.getEndTime().toGregorianCalendar().getTime().getTime();
            writer.setValue(Long.toString(etime / 1000));
        }
        writer.endNode();

        writer.startNode("duration", String.class);
        etime = ConverterUtil.getEndTime(taskStatus.getExecutionStatus().value(), etime);
        if (ctime > 0 && etime > 0) {
            writer.setValue(DateUtil.duration(etime - ctime));
        }
        writer.endNode();

        writer.startNode("executionStatus", String.class);
        writer.setValue(taskStatus.getExecutionStatus().value());
        writer.endNode();

        writer.startNode("action", String.class);
        if (!StringUtils.isEmpty(taskStatus.getAction())) {
            writer.setValue(taskStatus.getAction());
        }
        writer.endNode();

        writer.startNode("target", String.class);
        if (taskStatus.getTarget() != null) {
            writer.setValue(taskStatus.getTarget());
        }
        writer.endNode();

        writer.startNode("result", String.class);
        if (taskStatus.getResult() != null) {
            String result = taskStatus.getResult().toString();
            if (!StringUtils.isBlank(result) && !"null".equalsIgnoreCase(result)) {
                writer.setValue(result);
            }
        }
        writer.endNode();

        if (taskStatus.getStatusUpdate() != null && 
            taskStatus.getStatusUpdate().size() > 0) {
            writer.startNode("statusUpdate", List.class);
            for (StatusUpdate e : taskStatus.getStatusUpdate()) {
                writer.startNode("update");
                ctx.convertAnother(e);
                writer.endNode();
            }
            writer.endNode();
        }
    }

    public Object unmarshal(HierarchicalStreamReader reader, UnmarshallingContext ctx) {
        TaskStatus taskStatus = new TaskStatus();
        while (reader.hasMoreChildren())
        {
            reader.moveDown();
            if ("taskid".equals(reader.getNodeName())) {
                taskStatus.setTaskId(reader.getValue());
            }
            else if ("name".equals(reader.getNodeName())) {
                taskStatus.setName(reader.getValue());
            }
            else if ("action".equals(reader.getNodeName())) {
                taskStatus.setAction(reader.getValue());
            }
            else if ("executionStatus".equals(reader.getNodeName())) {
                taskStatus.setExecutionStatus(ConverterUtil.getExecutionStatus(reader.getValue()));
            }
            else if ("createdTime".equals(reader.getNodeName())) {
                if (!StringUtils.isBlank(reader.getValue())) {
                    taskStatus.setCreated(DateUtil.newXMLGregorianCalendar(reader.getValue(), true));
                }
            }
            else if ("startTime".equals(reader.getNodeName())) {
                if (!StringUtils.isBlank(reader.getValue())) {
                    taskStatus.setStartTime(DateUtil.newXMLGregorianCalendar(reader.getValue(), true));
                }
            }
            else if ("endTime".equals(reader.getNodeName())) {
                if (!StringUtils.isBlank(reader.getValue())) {
                    taskStatus.setEndTime(DateUtil.newXMLGregorianCalendar(reader.getValue(), true));
                }
            }
            else if ("target".equals(reader.getNodeName())) {
                taskStatus.setTarget(reader.getValue());
            }
            else if ("result".equals(reader.getNodeName())) {
                taskStatus.setResult(reader.getValue());
            }
            else if ("statusUpdate".equals(reader.getNodeName())) {
                reader.moveDown();
                while (reader.hasMoreChildren())
                {
                    reader.moveDown();
                    taskStatus.getStatusUpdate().add((StatusUpdate)ctx.convertAnother(taskStatus, StatusUpdate.class));
                    reader.moveUp();
                }
                reader.moveUp();
            }

            reader.moveUp();
        }
        return taskStatus;
    }
}
