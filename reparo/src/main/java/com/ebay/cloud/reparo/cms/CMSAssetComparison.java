package com.ebay.cloud.reparo.cms;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.apache.commons.lang.Validate;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class CMSAssetComparison {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final CMSClient client;

    public CMSAssetComparison(CMSClient client) {
        this.client = client;
    }

    public ObjectNode compare(String assetId1, String assetId2) throws Exception {
        String first = validateAssetId(assetId1);
        String second = validateAssetId(assetId2);
        ObjectNode left = load(first);
        ObjectNode right = first.equals(second) ? left : load(second);
        ObjectNode result = MAPPER.createObjectNode();
        result.put("assetId1", first);
        result.put("assetId2", second);
        result.set("entities1", left);
        result.set("entities2", right);
        ObjectNode differences = result.putObject("differences");
        int count = 0;
        for (String type : new String[] { "Asset", "AssetServer" }) {
            ArrayNode fields = differences.putArray(type);
            compareFields(left.get(type), right.get(type), "", fields);
            count += fields.size();
        }
        result.put("differenceCount", count);
        result.put("equal", count == 0);
        return result;
    }

    private static String validateAssetId(String assetId) {
        Validate.notEmpty(assetId, "assetId may not be empty");
        String value = assetId.trim();
        Validate.isTrue(value.matches("(?i)ASSET[A-Z0-9]{8}"), "Malformed asset ID");
        return value;
    }

    private ObjectNode load(String assetId) throws Exception {
        String query = "Asset[@resourceId=\"" + assetId + "\"]";
        ObjectNode entities = MAPPER.createObjectNode();
        List<GenericCMSEntity> assets = client.searchRawEntities(query + "{*}");
        if (assets.size() != 1) {
            throw new IllegalStateException("Expected one CMS Asset for " + assetId + ", found " + assets.size());
        }
        entities.set("Asset", attributes(assets.get(0)));
        List<GenericCMSEntity> servers = client.searchRawEntities(query + ".asset!AssetServer{*}");
        if (servers.size() > 1) {
            throw new IllegalStateException("Multiple CMS AssetServer entities for " + assetId);
        }
        entities.set("AssetServer", servers.isEmpty() ? MAPPER.nullNode() : attributes(servers.get(0)));
        return entities;
    }

    private static JsonNode attributes(GenericCMSEntity entity) throws java.io.IOException {
        return MAPPER.readTree(entity.toJson().toString());
    }

    public static void compareFields(JsonNode left, JsonNode right, String path, ArrayNode differences) {
        if (left != null && right != null && left.isObject() && right.isObject()) {
            Set<String> fields = new TreeSet<String>();
            left.fieldNames().forEachRemaining(fields::add);
            right.fieldNames().forEachRemaining(fields::add);
            for (String field : fields) {
                compareFields(left.get(field), right.get(field),
                        path + "/" + field.replace("~", "~0").replace("/", "~1"), differences);
            }
        } else if (left == null ? right != null : !left.equals(right)) {
            ObjectNode difference = differences.addObject();
            difference.put("path", path);
            difference.put("present1", left != null);
            difference.put("present2", right != null);
            difference.set("value1", left == null ? MAPPER.nullNode() : left);
            difference.set("value2", right == null ? MAPPER.nullNode() : right);
        }
    }
}