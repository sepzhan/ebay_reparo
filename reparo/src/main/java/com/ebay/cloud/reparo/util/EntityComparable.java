package com.ebay.cloud.reparo.util;

import java.util.Comparator;
import com.ebay.cloud.reparo.api.data.Entity;

public class EntityComparable implements Comparator<Entity> {
    @Override
    public int compare(Entity s1, Entity s2) {
            return s1.getName().compareTo(s2.getName());
    }
}
