package com.ebay.cloud.reparo.odb.json;

import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONException;

import java.util.Iterator;

/**
 * Value adds {@link JSONArray} to provide set and get methods to suit this application.
 */
public class JSONObjektArray implements Iterable<JSONObjekt> {

    private JSONArray ja;

    public JSONObjektArray() {
        this.ja = new JSONArray();
    }

    public JSONObjektArray(JSONArray ja) {
        this.ja = ja;
    }

    public int length() {
        return ja.length();
    }

    public void add(JSONObjekt jo) {
        ja.put(jo.getJSONObject());
    }

    public String getString(int index) {
        try {
            return ja.getString(index);
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to fetch string for index " + index, e);
        }
    }

    public JSONObjekt get(int index) {
        try {
            return JSONObjekt.make(ja.getJSONObject(index));
        } catch (JSONException e) {
            throw new JSONObjektException("Unable to fetch entry for index " + index, e);
        }
    }

    JSONArray getJSONArray() {
        return ja;
    }

    public static JSONObjektArray make(JSONArray ja) {
        return new JSONObjektArray(ja);
    }

    public static JSONObjektArray make() {
        return new JSONObjektArray();
    }

    @Override
    public Iterator<JSONObjekt> iterator() {

        // This iterator is not thread safe. If objects are added, the threads will see
        // inconsistent results.

        return new Iterator<JSONObjekt>() {

            private int position;
            private int length;

            {
                position = 0;
                length = length();
            }

            @Override
            public boolean hasNext() {
                return position < length;
            }

            @Override
            public JSONObjekt next() {
                return get(position++);
            }

            @Override
            public void remove() {
                throw new UnsupportedOperationException("This array is not mutable");
            }

        };

    }
}
