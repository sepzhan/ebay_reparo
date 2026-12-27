package com.ebay.cloud.reparo.db.mongo.data;

import com.mongodb.BasicDBObject;
import com.mongodb.ReflectionDBObject;
import org.apache.commons.lang.StringUtils;
import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;

@Entity("assetoperationcandidate")
public class AssetOperationCandidate extends BasicDBObject {

    public static final String POWER_READING_SHARK="POWER_READING_SHARK";

    @Id
    private String _id;
    @Indexed
    private String actionName;
    private String assetId;

    public String getactionName() {
        if(StringUtils.isBlank(actionName)){
            actionName = super.getString("actionName");
        }
        return actionName;
    }

    public void setactionName(String listName) {
        this.actionName = listName;
        super.put("actionName",listName);
    }

    public String getassetId() {
        if(StringUtils.isBlank(assetId)){
            assetId = super.getString("assetId");
        }
        return assetId;
    }

    public void setassetId(String assetId) {
        this.assetId = assetId;
        super.put("assetId",assetId);

    }

    public String get_id() {
        if(StringUtils.isBlank(_id)){
            _id = super.getString("_id");
        }
        return _id;
    }

    public void set_id(Object _id) {
        this._id = _id.toString();
        super.put("_id",_id);

    }

    static class AssetOperationCandidateBuilder{
        private String actionName;
        private String assetId;


        public AssetOperationCandidateBuilder setActionName(String actionName) {
            this.actionName = actionName;
            return this;
        }

        public AssetOperationCandidateBuilder setAssetId(String assetId) {
            this.assetId = assetId;
            return this;
        }

        public AssetOperationCandidate build(){
            AssetOperationCandidate candidate = new AssetOperationCandidate();
            candidate.setactionName(actionName);
            candidate.setassetId(assetId);
            candidate.set_id(actionName+":"+assetId);
            return candidate;
        }

        public static AssetOperationCandidateBuilder newInstance(){
            return new AssetOperationCandidateBuilder();
        }



    }
}
