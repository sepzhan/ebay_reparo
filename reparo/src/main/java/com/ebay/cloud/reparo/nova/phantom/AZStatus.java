package com.ebay.cloud.reparo.nova.phantom;

import java.util.ArrayList;
import java.util.List;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;

public class AZStatus {

    private AvailabilityZone[] availability_zones;
    private String last_updated;

    public AZStatus() { }

    public EntityResult getResult(final String az) {
        Entity metadata = new Entity(Entity.PHANTOM_SERVICE, "metadata", "phantomAZStatus");
        metadata.set("last_updated", getLastUpdated());

        List<Entity> azlist = null;
        if (availability_zones != null) {
            azlist = new ArrayList<Entity>();
            for (AvailabilityZone zone : availability_zones) {
                if (StringUtils.isBlank(az) || az.equalsIgnoreCase(zone.getName())) {
                    azlist.add(zone.getEntity());
                }
            }
        }
        EntityResult result = new EntityResult(azlist);
        result.setMetadata(metadata);
        return result;
    }

    public AvailabilityZone[] getAvailabilityZones() {
        return availability_zones;
    }
    public void setAvailabilityZones(AvailabilityZone[] zones) {
        this.availability_zones = zones;
    }

    public String getLastUpdated() {
        return last_updated;
    }
    public void setLastUpdated(String last_updated) {
        this.last_updated = last_updated;
    }
}
