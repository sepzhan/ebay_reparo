package com.ebay.cloud.reparo.db.mongo.data;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.mongodb.BasicDBObject;
import com.mongodb.DBObject;
import com.mongodb.ReflectionDBObject;

import javax.persistence.Basic;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

public class MongoDataUtils {

    public static Entity convertToEntity(DBObject object){
        Class sourceClass = object.getClass();
        String className = sourceClass.getName();
        String id = object.containsField("_id")?object.get("_id")!=null?object.get("_id").toString():"":"";
        Entity e=new Entity("",className,id);

        Set<String> keySets =  object.keySet();

        for(String key : keySets){
            Object value = object.get(key);
            if(value instanceof DBObject){
                Entity child = convertToEntity((DBObject) value);
                e.setChild(key,child);
            }else{
                e.set(key,value!=null?value.toString():"");
            }
        }

        return e;
    }

    public static <Y extends DBObject> List<Entity> convertToEntity(List<Y> objects){

        List<Entity> entities = new ArrayList<>();

        for(Y obj : objects){
            entities.add(convertToEntity(obj));
        }
        return entities;
    }

    private static Field findField(String fieldName, Class targetClass){
        Field[] fields = targetClass.getDeclaredFields();
        for(Field field : fields){
            if(field.getName().equals(fieldName)){
                return field;
            }
        }
        if(targetClass.getSuperclass()!=null){
            return findField(fieldName,targetClass.getSuperclass());
        }
        return null;
    }

    public static <T> T convertToBean(DBObject object,Class<T> targetClass) throws IllegalAccessException, InstantiationException {
        T targetObject = targetClass.newInstance();

        Set<String> keySets =  object.keySet();

        for(String key : keySets){
            Object value = object.get(key);
            Field field = findField(key,targetClass);
            if(field==null){
                continue;
            }
            Boolean isAccessible = field.isAccessible();
            field.setAccessible(true);
            if(value instanceof DBObject){
                field.set(targetObject,convertToBean((DBObject) value,field.getDeclaringClass()));
            }else{
                Class fieldType = field.getType();
                if(fieldType.equals(Float.class)){
                    field.set(targetObject,ConverterUtils.tryParseToFloat(value.toString()));
                }else if(fieldType.equals(Double.class)){
                    field.set(targetObject,ConverterUtils.tryParseToDouble(value.toString()));
                }else if(fieldType.equals(Integer.class)){
                    field.set(targetObject,ConverterUtils.tryParseToInteger(value.toString()));
                }else{
                    field.set(targetObject,value);
                }
            }
            field.setAccessible(isAccessible);
        }

        return targetObject;
    }


}
