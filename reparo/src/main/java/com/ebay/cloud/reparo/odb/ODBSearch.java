package com.ebay.cloud.reparo.odb;

import org.apache.http.client.utils.URIBuilder;
import org.apache.commons.lang.StringUtils;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;

/**
 * <description>
 *
 * @author Narayanan Arunachalam
 * @version <version>
 */
public class ODBSearch extends ODBHttpURI {

    private static final String ACTION = "search.do";
    private static final String MAX_RESULT = "maxresult";
    private static final String OFFSET = "offset";

    private String type;
    private String query;
    private String attributes;
    private int maxResult;
    private int offset;
    private List<Condition> conditions;

    private ODBSearch(String type, String attributes, String query) {
        this.type = type;
        this.attributes = attributes;
        this.query = query;
    }

    @Override
    public URI makeURI() {
        //Sample query
        //http://cms.vip.ebay.com/jodbweb/search.do?type=ODB%3A%3AFunction&maxresult=100&offset=0&
        // condition=architecture%3Av3%3Aeq&condition=archtier%3Aapp%3Aeq&format=json
        //Sample Search
        //http://cms.vip.ebay.com/jodbweb/search.do?query=phx7b02c-711406.stratus.phx.ebay.com&type=&maxresult=100&offset=0&format=

        StringBuilder basePath = new StringBuilder(BASE_URL);
        basePath.append(SEPARATOR).append(ACTION);

        try {
            URIBuilder uriBuilder = new URIBuilder(basePath.toString());
            if (!StringUtils.isBlank(query)) {
                uriBuilder.addParameter(QUERY, query);
            } else {
                uriBuilder.addParameter(TYPE, type);
                uriBuilder.addParameter(PRINT, attributes);
            }
            uriBuilder.addParameter(MAX_RESULT, String.valueOf(maxResult));
            uriBuilder.addParameter(OFFSET, String.valueOf(offset));

            for (Condition condition : conditions) {

                StringBuilder value = new StringBuilder();
                value.append(condition.attribute)
                     .append(COLON)
                     .append(condition.value)
                     .append(COLON)
                     .append(condition.operator);

                uriBuilder.addParameter(Condition.CONDITION, value.toString());

            }

            uriBuilder.addParameter(FORMAT, JSON);

            return uriBuilder.build();

        } catch (URISyntaxException e) {
            throw new ODBException(
                    String.format(
                            "Unable to make a URI for type %s maxResult %s offset %s conditions %s",
                            type,
                            maxResult,
                            offset,
                            conditions
                    )
            );
        }
    }

    public static class Condition {

        private static final String CONDITION = "condition";

        private Operator operator;
        private String attribute;
        private String value;

        public Condition(Operator operator, String attribute, String value) {
            this.operator = operator;
            this.attribute = attribute;
            this.value = value;
        }

        public enum Operator {
            eq,
            ls
        }
    }

    public static Builder make(String type, String attributes) {
        return new Builder(type, attributes);
    }
    public static Builder make(String query) {
        return new Builder(query);
    }

    public static class Builder {

        private String type;
        private String query;
        private String attributes;
        private int maxResult;
        private int offset;
        private List<Condition> conditions;

        private Builder(String type, String attributes) {
            this.type = type;
            this.attributes = attributes;
            this.maxResult = 10;
            this.offset = 0;
            this.conditions = new ArrayList<Condition>(0);
        }

        private Builder(String query) {
            this.query = query;
            this.maxResult = 10;
            this.offset = 0;
            this.conditions = new ArrayList<Condition>(0);
        }

        public ODBSearch build() {
            ODBSearch url = new ODBSearch(type, attributes, query);
            url.maxResult = maxResult;
            url.offset = offset;
            url.conditions = conditions;
            return url;
        }

        public Builder maxResult(int maxResult) {
            this.maxResult = maxResult;
            return this;
        }

        public Builder offset(int offset)  {
            this.offset = offset;
            return this;
        }

        public Builder condition(Condition.Operator operator, String attribute, String value) {
            Condition condition = new Condition(operator, attribute, value);
            conditions.add(condition);
            return this;
        }

        public Builder condition(Condition condition) {
            conditions.add(condition);
            return this;
        }
    }

}
