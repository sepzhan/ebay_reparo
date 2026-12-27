package com.ebay.cloud.reparo.index;

import java.util.Comparator;
import com.ebay.cloud.reparo.api.data.Entity;

public class SearchComparable implements Comparator<Entity> {
    @Override
    public int compare(Entity s1, Entity s2) {
        // Sort on type first: Rack, Asset, AppService, Instance
        // Sort on title second
        if (s1.getType().equals(s2.getType())) {
            if (s1.getName() == null) {
                return -1;
            }
            return s1.getName().compareTo(s2.getName());
        }

        if (s1.getType().equals(IndexManager.RACK)) {
            return -1;
        } else if (s1.getType().equals(IndexManager.ASSET)) {
            if (s2.getType().equals(IndexManager.RACK)) {
                return 1;
            } else {
                return -1;
            }
        } else if (s1.getType().equals(IndexManager.APPLICATION)) {
            if (s2.getType().equals(IndexManager.RACK) ||
                s2.getType().equals(IndexManager.ASSET)) {
                return 1;
            } else {
                return -1;
            }
        } else if (s1.getType().equals(IndexManager.INSTANCE)) {
            if (s2.getType().equals(IndexManager.RACK) ||
                s2.getType().equals(IndexManager.ASSET) ||
                s2.getType().equals(IndexManager.APPLICATION)) {
                return 1;
            } else {
                return -1;
            }
        } else if (s1.getType().equals(IndexManager.SERVER)) {
            if (s2.getType().equals(IndexManager.RACK) ||
                s2.getType().equals(IndexManager.ASSET) ||
                s2.getType().equals(IndexManager.APPLICATION) ||
                s2.getType().equals(IndexManager.INSTANCE)) {
                return 1;
            } else {
                return -1;
            }
        } else if (s1.getType().equals(IndexManager.VM)) {
            if (s2.getType().equals(IndexManager.RACK) ||
                s2.getType().equals(IndexManager.ASSET) ||
                s2.getType().equals(IndexManager.APPLICATION) ||
                s2.getType().equals(IndexManager.INSTANCE) ||
                s2.getType().equals(IndexManager.SERVER)) {
                return 1;
            } else {
                return -1;
            }
        }

        return 1;
    }
}
