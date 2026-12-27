package com.ebay.cloud.reparo.api.data.converters;

import com.ebay.cloud.reparo.api.data.Entity;
import com.thoughtworks.xstream.converters.Converter;
import com.thoughtworks.xstream.converters.MarshallingContext;
import com.thoughtworks.xstream.converters.UnmarshallingContext;
import com.thoughtworks.xstream.io.HierarchicalStreamReader;
import com.thoughtworks.xstream.io.HierarchicalStreamWriter;
import com.thoughtworks.xstream.io.json.JsonWriter;
import org.apache.commons.lang.StringUtils;

import java.util.List;
import java.util.Set;

public class EntityConverter implements Converter {

    @SuppressWarnings("rawtypes")
    public boolean canConvert(Class type) {
        return type.equals(Entity.class);
    }

    public void marshal(Object obj, HierarchicalStreamWriter hwriter,
                        MarshallingContext ctx) {
        Entity e = (Entity)obj;
        JsonWriter writer = (JsonWriter)hwriter;

        if (e.isV2()) {
            writer.startNode("entityName", String.class);
        } else {
            writer.startNode("_name", String.class);
        }
        if (!StringUtils.isEmpty(e.getName()))
            writer.setValue(e.getName());
        writer.endNode();

        if (e.isV2()) {
            writer.startNode("entityType", String.class);
        } else {
            writer.startNode("_type", String.class);
        }
        if (!StringUtils.isEmpty(e.getType()))
            writer.setValue(e.getType());
        writer.endNode();

        if (e.isV2()) {
            writer.startNode("entityService", String.class);
        } else {
            writer.startNode("_service", String.class);
        }
        if (!StringUtils.isEmpty(e.getService()))
            writer.setValue(e.getService());
        writer.endNode();

        Set<String> keys = e.getKeys();
        for (String key : keys) {
            writer.startNode(key, String.class);
            /*
            // TODO: Make this generic...
            if (key.equals("date_created") && e.isV2()) {
                writer.startNode("dateCreated", String.class);
            } else {
                writer.startNode(key, String.class);
            }
            
            if (key.equals("created_by") && e.isV2() ) {
                writer.startNode("createdBy", String.class);
            } else {
                writer.startNode(key, String.class);
            }
            */
            String s = e.get(key);
            if (s != null && !"null".equals(s)) {
                writer.setValue(s);
            }
            writer.endNode();
        }

        Set<String> childrenKeys = e.getChildrenKeys();
        if (!childrenKeys.isEmpty()) {
            if (e.isV2()) {
                writer.startNode("children");
            } else {
                writer.startNode("_children");
            }
            int i = 0;
            for (String key : childrenKeys) {
                List<Entity> children = e.getChildren(key);
                for (Entity child : children) {
                    writer.startNode(key + "_" + i++);
                    marshal(child, writer, ctx);
                    writer.endNode();
                }
            }
            writer.endNode();
        }
    }

    public Object unmarshal(HierarchicalStreamReader reader,
                            UnmarshallingContext ctx) {
        Entity e = new Entity(null, null, null);
        while (reader.hasMoreChildren()) {
            reader.moveDown();
            if ("_name".equals(reader.getNodeName())) {
                e.setName(reader.getValue());
            } else if ("_type".equals(reader.getNodeName()) || "type".equals(reader.getNodeName())) {
                e.setType(reader.getValue());
            } else if ("_service".equals(reader.getNodeName()) || "service".equals(reader.getNodeName())) {
                e.setService(reader.getValue());
            }  else if ("_children".equals(reader.getNodeName()) || "children".equals(reader.getNodeName())) {
                while (reader.hasMoreChildren()) {
                    reader.moveDown();
                    e.addChild(
                            reader.getNodeName().substring(0, reader.getNodeName().lastIndexOf('_')),
                            (Entity) unmarshal(reader, ctx)
                    );
                    reader.moveUp();
                }
            } else {
                e.set(reader.getNodeName(), reader.getValue());
            }
            reader.moveUp();
        }

        return e;
    }
}
