package com.ebay.cloud.reparo.odb.json;

import org.codehaus.jettison.json.JSONException;
import org.codehaus.jettison.json.JSONObject;

import java.util.Date;

/**
 * Value adds {@link JSONObject} to get or set values to suit this library.
 *
 * @author Narayanan Arunachalam
 * @version 1.0
 */
public class JSONObjekt {

    public static final String UNDEFINED_STRING = "UNDEFINED_STRING";

    private JSONObject jo;

    public JSONObjekt(JSONObject jo) {
        this.jo = jo;
    }

    JSONObject getJSONObject() {
        return jo;
    }

    public boolean isNull(String name) {
        return jo.isNull(name);
    }

    public String getString(String name) {
        try {
            return jo.getString(name);
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to get value for " + name, e);
        }
    }

    public String getOptionalString(String name) {

        try {
            return jo.has(name) ? jo.getString(name) : UNDEFINED_STRING;
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to get value for " + name, e);
        }
    }

    public void setString(String name, String value) {
        if (UNDEFINED_STRING.equals(value)) {
            throw new JSONObjektException("Unexpected value for string attribute");
        }

        try {
            jo.put(name, value);
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to set value for " + name, e);
        }
    }

    public Date getDateFromEpocTime(String name) {
        try {
            return new Date(jo.getLong(name));
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to get Epoc time for " + name, e);
        }
    }

    public void setEpocTime(String name, Date time) {
        try {
            jo.put(name, time.getTime());
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to set Epoc time for " + name, e);
        }
    }

    public <T extends Enum<T>> T getEnum(Class<T> enumClass, String name) {
        try {
            return Enum.valueOf(enumClass, jo.getString(name));
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to get enum for " + name, e);
        }
    }

    public <T extends Enum<T>> void setEnum(String name, T t) {
        try {
            jo.put(name, t.toString());
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to set enum for " + name, e);
        }
    }

    public JSONObjekt get(String name) {
        try {
            return new JSONObjekt(jo.getJSONObject(name));
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to get object for " + name, e);
        }
    }

    public JSONObjektArray getArray(String name) {
        try {
            return JSONObjektArray.make(jo.getJSONArray(name));
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to get array for " + name, e);
        }
    }

    public void setArray(String name, JSONObjektArray array) {
        try {
            jo.put(name, array.getJSONArray());
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to set array for " + name, e);
        }
    }

    @Override
    public String toString() {
        return jo.toString();
    }

    public static JSONObjekt make(String json) {
        try {
            return new JSONObjekt(new JSONObject(json));
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to create object from JSON string " + json, e);
        }
    }

    public static JSONObjekt make(JSONObject jo) {
        return new JSONObjekt(jo);
    }

    public static JSONObjekt make() {
        return new JSONObjekt(new JSONObject());
    }

}
