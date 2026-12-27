package com.ebay.cloud.reparo.api.data.converters;

import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.v1.common.types.StatusUpdate;
import com.ebay.cloud.v1.common.types.ExecutionStatus;

import com.thoughtworks.xstream.converters.Converter;
import com.thoughtworks.xstream.converters.MarshallingContext;
import com.thoughtworks.xstream.converters.UnmarshallingContext;
import com.thoughtworks.xstream.io.HierarchicalStreamReader;
import com.thoughtworks.xstream.io.HierarchicalStreamWriter;
import org.apache.commons.lang.StringUtils;
import java.util.Date;

public class StatusUpdateConverter implements Converter
{
    @SuppressWarnings("rawtypes")
	public boolean canConvert(Class type)
    {
        return type.equals(StatusUpdate.class);
    }

    public void marshal(Object obj, HierarchicalStreamWriter hwriter,
                        MarshallingContext ctx)
    {
        StatusUpdate r = (StatusUpdate)obj;
        EbayJsonWriter writer = (EbayJsonWriter)hwriter;

        writer.startNode("createdTime", String.class);
        if (r.getCreated() != null)
            writer.setValue(Long.toString(r.getCreated().toGregorianCalendar().getTime().getTime() / 1000));
        writer.endNode();

        writer.startNode("percentComplete", Integer.class);
        writer.setValue(Integer.toString(r.getPercentComplete()));
        writer.endNode();

        writer.startNode("executionStatus", String.class);
        writer.setValue(r.getExecutionStatus().value());
        writer.endNode();

        writer.startNode("statusMessage", String.class);
        if (!StringUtils.isEmpty(r.getStatusMessage()))
            writer.setValue(r.getStatusMessage());
        writer.endNode();
    }

    public Object unmarshal(HierarchicalStreamReader reader,
                            UnmarshallingContext ctx)
    {
        StatusUpdate r = new StatusUpdate();
        while (reader.hasMoreChildren())
        {
            reader.moveDown();
            if ("createdTime".equals(reader.getNodeName())) {
                if (!StringUtils.isBlank(reader.getValue())) {
                    r.setCreated(DateUtil.newXMLGregorianCalendar(reader.getValue(), true));
                }
            }
            else if ("percentComplete".equals(reader.getNodeName())) {
                if (!StringUtils.isBlank(reader.getValue())) {
                    r.setPercentComplete(Integer.parseInt(reader.getValue()));
                }
            }
            else if ("executionStatus".equals(reader.getNodeName())) {
                r.setExecutionStatus(ConverterUtil.getExecutionStatus(reader.getValue()));
            }
            else if ("statusMessage".equals(reader.getNodeName())) {
                r.setStatusMessage(reader.getValue());
            }
            reader.moveUp();
        }

        return r;
    }
}
