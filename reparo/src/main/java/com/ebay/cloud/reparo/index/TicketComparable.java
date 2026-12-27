package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.api.data.Entity;
import java.util.Comparator;

public class TicketComparable implements Comparator<Entity> {
    @Override
    public int compare(Entity t1, Entity t2) {
        String d1 = t1.get("date");
        String d2 = t2.get("date");
        if (d1 == null) {
            return -1;
        } else if (d2 == null) {
            return 1;
        } else {
            return d2.compareTo(d1);
        }
    }
}
