package com.ebay.cloud.reparo.scheduler;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;

public class DescribeUtils {

    public static final String JOB_TYPE_JOB = "Job";
    public static final String JOB_TYPE_JOB_SUMMARY= "Job_Summary";
    public static final String JOB_TYPE_SHARK = "Shark";

    public static final String STAGE_TYPE_CONDITION = "condition";
    
    public static final String JOB_CLASS_NAME = "JobClassName";
	
    public static Entity describeJob(String jobname, String jobtype,
        JobStage[] stages, String description) {

        Entity desc = new Entity(Entity.JOB_SERVICE, jobtype, jobname);
        desc.set("description", description);
        if (JOB_TYPE_SHARK.equals(jobtype)) {
            String sharkname = jobname;
            if (sharkname.endsWith("Job")) {
                sharkname = sharkname.substring(0, sharkname.length() - 3);
            }
            desc.set("cron", PaasContext.getProperty("job." + sharkname + ".cron"));
        }

        if (stages != null) {
            for (JobStage stage : stages) {
                Entity e = stage.describe();
                if (e != null) {
                    e.setType(stage.toString());
                    desc.addChild("stages", e);
                }
            }
        }
        return desc;
    }

    public static Entity describeStage(String stagename, String stagetype,
        String description) {
        Entity desc = new Entity(stagetype, "describe", stagename);
        desc.set("description", description);
        return desc;
    }

    public static void addCondition(Entity stage, String stagename, 
        String description) {
        Entity cond = new Entity(Entity.JOB_SERVICE, STAGE_TYPE_CONDITION, 
                stagename);
        cond.set("description", description);
        stage.addChild(STAGE_TYPE_CONDITION, cond);
    }

    public static void noteDelay(Entity stage, int seconds) {
        DescribeUtils.addCondition(stage, "... delay ...",
            "Wait " + seconds + " seconds for the actions performed by this stage to complete before proceeding.");
    }
}
