package com.ebay.cloud.reparo.nova.phantom;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;

public class HypervisorHealth {

    private String timestamp;
    private HypervisorData[] data;
    private Action recommended_actions;

    public HypervisorHealth() { }

	public String getTimestamp() {
		return timestamp;
	}

	public void setTimestamp(String timestamp) {
		this.timestamp = timestamp;
	}

	public HypervisorData[] getData() {
		return data;
	}

	public void setData(HypervisorData[] data) {
		this.data = data;
	}

	public Action getRecommended_actions() {
		return recommended_actions;
	}

	public void setRecommended_actions(Action recommended_actions) {
		this.recommended_actions = recommended_actions;
	}
	
	public EntityResult getResult() {
        Entity metadata = new Entity(Entity.PHANTOM_SERVICE, "metadata", "C3HypervisorsHealth");
        metadata.set("timestamp", getTimestamp());
        
        List<Entity> actionlist = new ArrayList<Entity>();
        Entity action1 = new Entity("Phantom", "not_connected_nsx", getRecommended_actions().getNot_connected_nsx());
        actionlist.add(action1);
        Entity action2 = new Entity("Phantom", "no_ovs", getRecommended_actions().getNo_ovs());
        actionlist.add(action2);
        Entity action3 = new Entity("Phantom", "hostgroup_inconsistency", getRecommended_actions().getHostgroup_inconsistency());
        actionlist.add(action3);
        Entity action4 = new Entity("Phantom", "not_registered_in_nsx", getRecommended_actions().getNot_registered_in_nsx());
        actionlist.add(action4);        
        metadata.setChildren("actions", actionlist);

        List<Entity> hyplist = null;
        if (data != null) {
            hyplist = new ArrayList<Entity>();
            for (HypervisorData datasubset: data) {
            	Entity e = new Entity("Phantom", "C3HypervisorHealth", datasubset.getFqdn());
                e.set("az", datasubset.getAz());
                e.set("errorlist", datasubset.expandErrors(datasubset.getErrors()));
                e.set("status", Boolean.toString(datasubset.getProperties().isDisabled()));
                hyplist.add(e);
            }
        }
        EntityResult result = new EntityResult(hyplist);
        result.setMetadata(metadata);
        return result;
    }
   
}
