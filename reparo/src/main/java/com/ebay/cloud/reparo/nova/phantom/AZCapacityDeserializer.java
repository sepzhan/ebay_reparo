package com.ebay.cloud.reparo.nova.phantom;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.HashMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

public class AZCapacityDeserializer implements JsonDeserializer<AZCapacity> {

    @Override
    public AZCapacity deserialize(JsonElement json, Type type,
        JsonDeserializationContext context) throws JsonParseException {

        AZCapacity c = new AZCapacity();
        JsonObject jsonObject = json.getAsJsonObject();
        JsonArray jsonFlavors = jsonObject.getAsJsonArray("flavors");
        Map<String, Integer> flavors = null;
        if (jsonFlavors != null) {
            flavors = new HashMap<String, Integer>();
            for (int i = 0; i < jsonFlavors.size(); i++) {
                JsonObject flavor = jsonFlavors.get(i).getAsJsonObject();
                flavors.put(flavor.get("name").getAsString(), flavor.get("capacity").getAsInt());
            }
        }

        c.setFlavors(flavors);
        return c;
    }
}
