package com.ebay.cloud.reparo.api.data;

import org.codehaus.jettison.mapped.Configuration;
import org.codehaus.jettison.mapped.SimpleConverter;

import com.ebay.cloud.reparo.api.data.converters.EntityConverter;
import com.ebay.cloud.reparo.api.data.converters.JobStatusConverter;
import com.ebay.cloud.reparo.api.data.converters.StatusUpdateConverter;
import com.ebay.cloud.reparo.api.data.converters.TaskStatusConverter;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.thoughtworks.xstream.XStream;
import com.thoughtworks.xstream.io.json.JettisonMappedXmlDriver;

public class XStreamReader {
    private static XStream m_xstreamJSON;

    static {
        Configuration config = new Configuration();
        config.setTypeConverter(new SimpleConverter());
        m_xstreamJSON = new XStream(new JettisonMappedXmlDriver(config));
        configureXStream(m_xstreamJSON);
        m_xstreamJSON.setMode(XStream.NO_REFERENCES);
    }

    public static XStream getStreamJSON() {
        return m_xstreamJSON;
    }

    private static void configureXStream(XStream xstream) {
        xstream.setMode(XStream.NO_REFERENCES);
        xstream.addImplicitArray(JobsResult.class, "result", JobStatus.class);
        xstream.addImplicitArray(EntityResult.class, "result", Entity.class);
        xstream.addImplicitArray(PaasStatus.class, "outages", PaasOutage.class);
        xstream.registerConverter(new EntityConverter());
        xstream.registerConverter(new JobStatusConverter());
        xstream.registerConverter(new StatusUpdateConverter());
        xstream.registerConverter(new TaskStatusConverter());
    }

    public static Object fromJSON(Class<?> cl, String json) throws Exception {
        if (cl == JobsResponse.class) {
            return m_xstreamJSON.fromXML("{\"" + cl.getName() + "\":" +
                ConverterUtils.escapeJSONToString(ConverterUtils.escapeJSONToString(json, "result", "result"), "result", "target") + "}");
        } else {
            return m_xstreamJSON.fromXML("{\"" + cl.getName() + "\":" + json + "}");
        }
    }
}
