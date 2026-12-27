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
public class ODBGetRelatedObjects extends ODBHttpURI {

    public enum Direction {
        to,
        from
    }

    private static final String ACTION = "odb.do";
    private static final String RELATIONSHIP = "relationship";
    private static final String RELATIONSHIP_TYPE = "relationtype";
    private static final String TARGET_TYPE = "targettype";
    private static final String DIRECTION = "direction";
    private static final String VIEW = "view";

    private final String name;
    private final String direction;
    private final String relType;
    private final String targetType;
    private final String attributes;
    private final boolean timestamp;

    private ODBGetRelatedObjects(String name, String direction, String relType, 
        String targetType, String attributes, boolean timestamp) {
        this.name = name;
        this.direction = direction;
        this.relType = relType;
        this.targetType = targetType;
        this.attributes = attributes;
        this.timestamp = timestamp;
    }

    @Override
    public URI makeURI() {

        //http://cms.vip.ebay.com/jodbweb/odb.do?type=relationship&Direction=to&view=object&name=stores-app&
        // relationtype=ODB::Link::MemberOf&targettype=ODB::Node::Server&format=json

        StringBuilder basePath = new StringBuilder(BASE_URL);
        basePath.append(SEPARATOR).append(ACTION);

        try {

            URIBuilder uriBuilder = new URIBuilder(basePath.toString());
            uriBuilder.addParameter(TYPE, RELATIONSHIP);
            if (direction != null) {
                uriBuilder.addParameter(DIRECTION, direction);
            }
            uriBuilder.addParameter(VIEW, OBJECT);
            uriBuilder.addParameter(NAME, name);
            if (attributes != null) {
                uriBuilder.addParameter(PRINT, attributes);
            }
            uriBuilder.addParameter(RELATIONSHIP_TYPE, relType);
            uriBuilder.addParameter(TARGET_TYPE, targetType);
            uriBuilder.addParameter(FORMAT, JSON);
            if (timestamp) {
                uriBuilder.addParameter(TIMESTAMP, ON);
            }

            return uriBuilder.build();

        } catch (URISyntaxException e) {
            throw new ODBException(
                    String.format(
                            "Unable to make a URI for name %s direction %s relType %s targetType %s",
                            name,
                            direction,
                            relType,
                            targetType
                    )
            );
        }

    }

    public static ODBGetRelatedObjects make(String name, String direction, 
        String relType, String targetType, String attributes, boolean timestamp) {
        return new ODBGetRelatedObjects(name, direction, relType, 
            targetType, attributes, timestamp);
    }

}
