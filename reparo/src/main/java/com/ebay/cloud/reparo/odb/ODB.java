package com.ebay.cloud.reparo.odb;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.odb.json.JSONObjekt;
import com.ebay.cloud.reparo.odb.json.JSONObjektArray;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import java.util.ArrayList;
import java.util.List;
import org.apache.commons.lang.StringUtils;

import static com.ebay.cloud.reparo.odb.JSONResponse.Objects.Attributes.*;
import static com.ebay.cloud.reparo.odb.JSONResponse.Objects.OBJECTS;
import static com.ebay.cloud.reparo.odb.JSONResponse.Objects.OBJ_NAME;
import static com.ebay.cloud.reparo.odb.JSONResponse.Objects.OBJ_CREATED;
import static com.ebay.cloud.reparo.odb.JSONResponse.Objects.OBJ_UPDATED;
import static com.ebay.cloud.reparo.odb.JSONResponse.Objects.OBJ_MODIFIED;
import static com.ebay.cloud.reparo.odb.JSONResponse.Objects.CLASS;

/**
 * Query ODB
 */
public class ODB {

    private static final int RETRY_SEC = PaasContext.getIntProperty("odb.retrySec", 10);
    private static final int RETRIES = PaasContext.getIntProperty("odb.retries", 3);

	public String searchQuery(String type, String attributes, String... conditions) {

		ODBSearch.Builder builder = ODBSearch.make(type, attributes)
		.offset(0)
		.maxResult(200);
		for (int i=0; i<conditions.length; i+=2) {
			builder.condition(new ODBSearch.Condition(ODBSearch.Condition.Operator.eq, 
					conditions[i], conditions[i+1]));
		}

		ODBSearch url = builder.build();
		return url.toString();
	}

	public List<Entity> search(String type, String attributes, String... conditions) {

		ODBSearch.Condition[] conditionsArray = new ODBSearch.Condition[conditions.length/2];
		for (int i=0, j=0; i<conditions.length; i+=2, j++) {
			conditionsArray[j] =
				new ODBSearch.Condition(ODBSearch.Condition.Operator.eq, conditions[i], conditions[i+1]);
		}

		return search(type, attributes, conditionsArray);
	}

	public List<Entity> search(String type, String attributes) {
		ODBSearch.Condition[] conditionsArray = null;
		return search(type, attributes, conditionsArray);
	}

	public List<Entity> search(String type, String attributes,
			ODBSearch.Condition... conditions) {

		List<Entity> entities = new ArrayList<Entity>();

		int offset = 0;
		int limit = PaasContext.getIntProperty("odb.limit", 200);

		while (true) {
			List<Entity> entitiesPage = search(type, attributes, offset, limit, 
					conditions);
			if (entitiesPage.isEmpty()) {
				break;
			}
			entities.addAll(entitiesPage);
			offset += limit;
			if (entitiesPage.size() < limit) {
				break;
			}
		}

		return entities;
	}

	public List<Entity> search(String type, String attributes, int offset, int limit, 
			ODBSearch.Condition... conditions) {

		ODBSearch.Builder builder = ODBSearch.make(type, attributes)
		.offset(offset)
		.maxResult(limit);
		if (conditions != null) {
			for (ODBSearch.Condition condition : conditions) {
				builder.condition(condition);
			}
		}

		ODBSearch url = builder.build();
		LOG.DEBUG(this, "Search URL: " + url.toString());

        int tries = 0;
        do {
            if (tries > 0) {
                try {
                    Thread.sleep(RETRY_SEC * 1000);
                } catch (Exception e) {
                    //ignore
                }
            }
            tries++;

		    try {
			    String resp = NetworkUtil.perform(url.makeURI(), NetworkUtil.ODB_TIMEOUT);
			    if (StringUtils.isBlank(resp)) {
				    throw new Exception("No response from ODB.");
			    }
		        JSONObjekt results = JSONObjekt.make(resp);
		        return marshallEntities(type, results);
		    } catch (Exception e) {
                if (tries > RETRIES) {
                    throw new ODBException("Error while running ODB http query", e);
                } else {
			        LOG.WARN(this, e, "Error while running ODB http query");
                }
		    }
        } while (tries <= RETRIES);

        throw new ODBException("Error while running ODB http query");
	}

	public List<Entity> search(String query, int offset, int limit) {

		ODBSearch.Builder builder = ODBSearch.make(query)
		.offset(offset)
		.maxResult(limit);

		ODBSearch url = builder.build();
		LOG.DEBUG(this, "Search URL: " + url.toString());

        int tries = 0;
        do {
            if (tries > 0) {
                try {
                    Thread.sleep(RETRY_SEC * 1000);
                } catch (Exception e) {
                    //ignore
                }
            }
            tries++;

		    try {
			    String resp = NetworkUtil.perform(url.makeURI(), NetworkUtil.ODB_TIMEOUT);
			    if (StringUtils.isBlank(resp)) {
				    throw new Exception("No response from ODB.");
			    }
		        JSONObjekt results = JSONObjekt.make(resp);
		        return marshallEntities(null, results);
		    } catch (Exception e) {
                if (tries > RETRIES) {
                    throw new ODBException("Error while running ODB http query", e);
                } else {
			        LOG.WARN(this, e, "Error while running ODB http query (retrying)");
                }
		    }
        } while (tries <= RETRIES);

        throw new ODBException("Error while running ODB http query");
	}

	public String objectQuery(Entity entity, String attributes) {
		ODBGetObjDetails url = ODBGetObjDetails.make(entity.getName(), attributes);
		return url.toString();
	}

	public Entity getObject(Entity entity, String attributes) {

		ODBGetObjDetails url = ODBGetObjDetails.make(entity.getName(), attributes);
		LOG.DEBUG(this, "Get Object Details URL: " + url.toString());

        int tries = 0;
        do {
            if (tries > 0) {
                try {
                    Thread.sleep(RETRY_SEC * 1000);
                } catch (Exception e) {
                    //ignore
                }
            }
            tries++;

		    try {
			    String resp = NetworkUtil.perform(url.makeURI(), NetworkUtil.ODB_TIMEOUT);
			    if (StringUtils.isBlank(resp)) {
                    // No response from ODB
				    return null;
			    }
		        JSONObjekt results = JSONObjekt.make(resp);
		        JSONObjekt object = results.getArray(OBJECTS).get(0);
		        marshallEntity(entity, object);
		        return entity;
		    } catch (Exception e) {
                if (tries > RETRIES) {
                    throw new ODBException("Error while running ODB http query", e);
                } else {
			        LOG.WARN(this, e, "Error while running ODB http query (retrying)");
                }
		    }
        } while (tries <= RETRIES);

        throw new ODBException("Error while running ODB http query");
	}

	public String relatedQuery(String name,
			ODBGetRelatedObjects.Direction direction, String relationshipType,
			String targetType, String attributes, boolean timestamp) throws ODBException {

		ODBGetRelatedObjects url = ODBGetRelatedObjects.make(name,
				(direction != null ? direction.name() : null), 
				relationshipType, targetType, attributes, timestamp);
		return url.toString();
	}

	public List<Entity> getRelatedObjects(String name, 
			ODBGetRelatedObjects.Direction direction, String relationshipType, 
			String targetType) throws ODBException {
		return getRelatedObjects(name, direction, relationshipType, 
				targetType, null, false);
	}

	public List<Entity> getRelatedObjects(String name,
			ODBGetRelatedObjects.Direction direction, String relationshipType,
			String targetType, String attributes, boolean timestamp) throws ODBException {

		ODBGetRelatedObjects url = ODBGetRelatedObjects.make(name,
				(direction != null ? direction.name() : null), 
				relationshipType, targetType, attributes, timestamp);
		LOG.DEBUG(this, "Get Relationships URL: " + url.toString());
        int tries = 0;
        do {
            if (tries > 0) {
                try {
                    Thread.sleep(RETRY_SEC * 1000);
                } catch (Exception e) {
                    //ignore
                }
            }
            tries++;

		    try {
			    String resp = NetworkUtil.perform(url.makeURI(), NetworkUtil.ODB_TIMEOUT);
			    if (StringUtils.isBlank(resp)) {
				    throw new Exception("No response from ODB.");
			    }
		        JSONObjekt results = JSONObjekt.make(resp);
		        return marshallEntities(targetType, results);
		    } catch (Exception e) {
                if (tries > RETRIES) {
                    throw new ODBException("Error while running ODB http query", e);
                } else {
			        LOG.WARN(this, e, "Error while running ODB http query (retrying)");
                }
		    }
        } while (tries <= RETRIES);

        throw new ODBException("Error while running ODB http query");
	}

	private List<Entity> marshallEntities(String type, JSONObjekt results) {
		List<Entity> entities = new ArrayList<Entity>();

		if (!results.isNull(OBJECTS)) {
			for (JSONObjekt object : results.getArray(OBJECTS)) {
				JSONObjektArray name = object.getArray(OBJ_NAME);

				if(type == null){
					// try to derive the type of the object
					JSONObjektArray clazz =  object.getArray(CLASS);
					if(clazz !=null && clazz.getString(0)!=null)
						type = clazz.getString(0);
				}
				Entity entity = new Entity(Entity.ODB_SERVICE, type == null ? "SEARCH":type, name.getString(0));
				marshallEntity(entity, object);
				entities.add(entity);
			}
		}

		return entities;
	}

	private void marshallEntity(Entity entity, JSONObjekt object) {

		marshallDate(entity, object, OBJ_CREATED, OBJ_CREATED);
		marshallDate(entity, object, OBJ_UPDATED, OBJ_UPDATED);

		if (!object.isNull(ATTRIBUTES)) {
			for (JSONObjekt attribute : object.getArray(ATTRIBUTES)) {
				if (!attribute.isNull(VALUE)) {
					String name = attribute.getArray(ATTR_NAME).getString(0);
					String value = attribute.getArray(VALUE).getString(0);
					entity.set(name, value);

					// Use last time health/status changed for object "updated"
					if ("ODB::Asset".equals(entity.getType()) &&
							"healthstatus".equals(name) &&
							!StringUtils.isBlank(value)) {
						marshallDate(entity, attribute, OBJ_UPDATED, OBJ_UPDATED);
					}
					if ("ODB::Asset".equals(entity.getType()) &&
							"faultdomain".equals(name) &&
							!StringUtils.isBlank(value)) {
						marshallDate(entity, attribute, OBJ_UPDATED, OBJ_MODIFIED);
					}
					if ("ODB::Node::Server".equals(entity.getType()) &&
							"adminstatus".equals(name) &&
							!StringUtils.isBlank(value)) {
						marshallDate(entity, attribute, OBJ_UPDATED, OBJ_UPDATED);
					}
				}
			}
		}
	}

	private void marshallDate(Entity entity, JSONObjekt object, String field, String attrname) {
		if (!object.isNull(field)) {
			JSONObjektArray dateobj = object.getArray(field);
			String datestr = dateobj.getString(0);
			if (!StringUtils.isBlank(datestr) && (datestr.indexOf(' ') > 0)) {
				datestr = datestr.substring(0, datestr.indexOf(' '));
				entity.set(attrname, datestr);
			}
		}
	}
}
