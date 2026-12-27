package com.ebay.cloud.reparo.api.data;

import com.ebay.cloud.reparo.api.data.converters.*;
import com.thoughtworks.xstream.XStream;
import com.thoughtworks.xstream.io.HierarchicalStreamWriter;
import com.thoughtworks.xstream.io.json.JsonHierarchicalStreamDriver;
import com.thoughtworks.xstream.io.json.JsonWriter;

import java.io.Writer;

public class XStreamWriter
{
    private static final XStream m_xstreamJSON = new XStream(
        new JsonHierarchicalStreamDriver() {
            public HierarchicalStreamWriter createWriter(Writer writer) {
                return new EbayJsonWriter(writer, JsonWriter.DROP_ROOT_MODE);
            }
        }
    );

    static
    {
        configureXStream(m_xstreamJSON);
        m_xstreamJSON.setMode(XStream.NO_REFERENCES);
    }

    public static XStream getStreamJSON()
    {
        return m_xstreamJSON;
    }

    private static void configureXStream(XStream xstream)
    {
        xstream.setMode(XStream.NO_REFERENCES);
        xstream.omitField(PaasResponse.class, "user");
        xstream.omitField(PaasResponse.class, "action");
        xstream.omitField(PaasResponse.class, "path");
        xstream.omitField(PaasResponse.class, "timer");
        xstream.omitField(PaasResponse.class, "reqtimer");
        xstream.omitField(PaasResponse.class, "API");
        xstream.omitField(PaasResponse.class, "FAILURE");
        xstream.omitField(PaasResponse.class, "eventTrackerPath");
        xstream.omitField(PaasResponse.class, "systemTime");

        xstream.registerConverter(new EntityConverter());
        xstream.registerConverter(new JobStatusConverter());
        xstream.registerConverter(new StatusUpdateConverter());
        xstream.registerConverter(new TaskStatusConverter());
    }
}
