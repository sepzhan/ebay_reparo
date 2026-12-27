package com.ebay.cloud.reparo.odb;

import java.net.URI;
import com.ebay.cloud.reparo.config.PaasContext;

/**
 * <description>
 *
 * @author Narayanan Arunachalam
 * @version <version>
 */
abstract class ODBHttpURI {

    static final String SEPARATOR = "/";

    static final String BASE_URL = PaasContext.getProperty("odb.rest.uri", "http://cms.vip.ebay.com/jodbweb");
    static final String COLON = ":";
    static final String NAME = "name";
    static final String TYPE = "type";
    static final String QUERY = "query";
    static final String OBJECT = "object";
    static final String ALL_ATTRIBUTES = "*";
    static final String PRINT = "print";
    static final String FORMAT = "format";
    static final String JSON = "json";
    static final String TIMESTAMP = "timestamp";
    static final String ON = "on";

    public abstract URI makeURI();

    @Override
    public String toString() {
        return makeURI().toString();
    }

}
