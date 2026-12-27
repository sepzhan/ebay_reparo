package com.ebay.cloud.reparo.odb;

import org.apache.http.client.utils.URIBuilder;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * <description>
 *
 * @author Narayanan Arunachalam
 * @version <version>
 */
public class ODBGetObjDetails extends ODBHttpURI {

    private static final String ACTION = "odb.do";

    private String name;
    private String attributes;

    public ODBGetObjDetails(String name, String attributes) {
        this.name = name;
        this.attributes = attributes;
    }

    public static ODBGetObjDetails make(String name, String attributes) {
        return new ODBGetObjDetails(name, attributes);
    }

    @Override
    public URI makeURI() {

        // http://cms.vip.ebay.com/jodbweb/odb.do?type=object&name=10.3.102.82

        StringBuilder basePath = new StringBuilder(BASE_URL);
        basePath.append(SEPARATOR).append(ACTION);

        try {
            URIBuilder uriBuilder = new URIBuilder(basePath.toString());
            uriBuilder.addParameter(TYPE, OBJECT);
            if (attributes != null) {
                uriBuilder.addParameter(PRINT, attributes);
            } else {
                uriBuilder.addParameter(PRINT, ALL_ATTRIBUTES);
            }
            uriBuilder.addParameter(NAME, name);
            uriBuilder.addParameter(FORMAT, JSON);
            uriBuilder.addParameter(TIMESTAMP, ON);
            return uriBuilder.build();
        } catch (URISyntaxException e) {
            throw new ODBException("Unable to make a URI for name:" + name);
        }

    }

}
