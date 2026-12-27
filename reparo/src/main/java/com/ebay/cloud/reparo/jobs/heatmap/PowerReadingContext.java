package com.ebay.cloud.reparo.jobs.heatmap;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.db.mongo.data.MongoPowerConsumptionStateDao;
import com.ebay.cloud.reparo.db.mongo.data.PowerConsumptionState;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.power.PowerCache;
import com.ebay.cloud.reparo.heatmap.power.PowerCollector;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.*;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobStage;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.tasks.TaskUtils;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.reparo.workflow.util.JsonPathService;
import com.ebay.content.editor.StringUtils;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import org.quartz.Job;

import java.util.*;

public class PowerReadingContext extends JobContext {
    public PowerReadingContext(ExecutionContext ctx, SchedulerManager scheduler) throws Exception {
        super(ctx, scheduler, "Power Reading");
    }



    public boolean isDone() {
        if (JobStatusEnum.CANCEL_IN_PROGRESS.equals(getJobStatus()) &&
                (m_context.getJobStateData().getJobStage() != PowerReadingContext.Stage.DONE.code()) &&
                (m_context.getJobStateData().getJobStage() != PowerReadingContext.Stage.ERROR.code()) &&
                (m_context.getJobStateData().getJobStage() != PowerReadingContext.Stage.CANCELLED.code())) {
            setCurrentStage(PowerReadingContext.Stage.CANCEL_PENDING);
            return true;
        } else if (JobStatusEnum.ERROR.equals(getJobStatus())) {
            setCurrentStage(PowerReadingContext.Stage.ERROR);
            return true;
        } else if (JobStatusEnum.CANCELLED.equals(getJobStatus())) {
            setCurrentStage(PowerReadingContext.Stage.CANCELLED);
            return true;
        }
        return false;
    }


    public void setCurrentStage(Stage stage){
        LOG.DEBUG(this, String.format("Job {%s} status is: {%s} nextstage is {%s}",
                getJobId(), getJobStatus(), stage));
        m_context.getJobStateData().setJobStage(stage.code());
    }

    public Stage getCurrentStage() {
        PowerReadingContext.Stage changeStatusStage = PowerReadingContext.Stage.lookup(m_context.getJobStateData().getJobStage());
        if (changeStatusStage == null)
            changeStatusStage = PowerReadingContext.Stage.INITIAL;
        LOG.DEBUG(this, String.format("Job {%s} execution status {%s} stage {%s}",
                getJobId(), getJobStatus(), changeStatusStage));
        return changeStatusStage;
    }

    public interface PowerReadingAPI extends JobStage {
        // Process the task
        void process(PowerReadingContext hctx) throws Exception;
    }

    public enum Stage implements PowerReadingContext.PowerReadingAPI { //NOSONAR

        INITIAL(100){
            @Override
            public Entity describe() {
                return null;
            }

            @Override
            public void process(PowerReadingContext hctx) throws Exception {
                hctx.changeJobData(JobStatusEnum.EXECUTING,"Starting collect data");
                hctx.setCurrentStage(COLLECT_DATA);
                return;
            }
        },

        COLLECT_DATA(110){
            @Override
            public Entity describe() {
                return null;
            }

            @Override
            public void process(PowerReadingContext hctx) throws Exception {
                JSONObject jsonInput = hctx.getJsonInput();
                JSONObject jsonOutput = hctx.getJsonResult();
                if(jsonInput.containsKey(JobConstants.ASSETS)){
                    JSONArray jsonAssetList = jsonInput.getJSONArray(JobConstants.ASSETS);
                    hctx.changeJobData(JobStatusEnum.EXECUTING,"Total assets : "+jsonAssetList.size());

                    List<String> assets = new ArrayList<>();
                    for(int i=0 ; i<jsonAssetList.size();i++){
                        assets.add(jsonAssetList.getString(i));
                    }
                    PowerCollector powerCollector = new PowerCollector();
                    BaseOperationalCache powerCache = new PowerCache();
                    powerCollector.setCache(powerCache);
                    powerCollector.setCollectorTargets(assets);
                    powerCollector.setModal(false);
                    powerCollector.load();//loadComponentMetrics();


                    hctx.changeJobData(JobStatusEnum.EXECUTING,"Power reading finished : "+jsonAssetList.size());

                    // save to mango db
                    List<PowerConsumptionState> powerConsumptionStateList = powerCollector.getPowerConsumptionStateList();
                    int doneCount = 0;
                    int notSupportedCount = 0;
                    int errorCount = 0;
                    List<String> notSupportedAssetList=new ArrayList<>();
                    List<String> errorAssetList = new ArrayList<>();

                    for(PowerConsumptionState powerConsumptionState : powerConsumptionStateList){
                        if(StringUtils.equalsIgnoreCase(PowerConsumptionState.OK, powerConsumptionState.getStatus())){
                            doneCount++;
                        }else if(StringUtils.equalsIgnoreCase(PowerConsumptionState.ERROR, powerConsumptionState.getStatus())){
                            errorCount++;
                            errorAssetList.add(powerConsumptionState.getDeviceId());
                        }else if(StringUtils.equalsIgnoreCase(PowerConsumptionState.NOT_SUPPORTED, powerConsumptionState.getStatus())){
                            notSupportedCount++;
                            notSupportedAssetList.add(powerConsumptionState.getDeviceId());
                        }
                    }

                    jsonOutput.put(JobConstants.POWER_READING_DONE_COUNT,doneCount);
                    jsonOutput.put(JobConstants.POWER_READING_ERROR_COUNT,errorCount);
                    jsonOutput.put(JobConstants.POWER_READING_NOT_SUPPORTED_COUNT,notSupportedCount);

                    jsonOutput.put(JobConstants.POWER_READING_ERROR_LIST,errorAssetList);
                    jsonOutput.put(JobConstants.POWER_READING_NOT_SUPPORTED_LIST,notSupportedAssetList);

                    hctx.changeJobData(JobStatusEnum.EXECUTING,""+doneCount+" assets has successfully retrieved power data");
                    hctx.changeJobData(JobStatusEnum.EXECUTING,""+errorCount+" assets has not successfully retrieved power data");
                    hctx.changeJobData(JobStatusEnum.EXECUTING,""+notSupportedCount+" assets are not supported");


                    hctx.changeJobData(JobStatusEnum.EXECUTING,"Start saving to mango db");

                    MongoPowerConsumptionStateDao.getInstance().bulkSave(powerConsumptionStateList,PowerConsumptionState.class);

                    hctx.changeJobData(JobStatusEnum.EXECUTING, "Power data has been saved to mangodb");

                    // set output
                    String jsonCheckResults = JacksonUtil.toJSon(powerConsumptionStateList);
                    //Object finalOutput = JsonPathService.filter(jsonCheckResults,"$.[*].all.power");
                    MongoPowerConsumptionStateDao.getInstance().rotateData();

                    jsonOutput.put(JobConstants.POWER_READING_RESULT,jsonCheckResults);
                    hctx.setResult(jsonOutput);
                    hctx.setCurrentStage(DONE);

                }else{
                    hctx.changeJobData(JobStatusEnum.EXECUTING,"No asset found from input");
                    hctx.setCurrentStage(DONE);
                    return;
                }
            }
        },


        CANCEL_PENDING(170) {
            public void process(PowerReadingContext hctx) throws Exception {
                CancelPendingTask task = new CancelPendingTask();
                JobConstants.TASKSTATUS status = task.execute(hctx);
                switch (status) {
                    case CANCELLED:
                        hctx.setCurrentStage(PowerReadingContext.Stage.CANCELLED);
                        break;
                    case ERROR:
                    case TIMEOUT:
                        hctx.setCurrentStage(PowerReadingContext.Stage.ERROR);
                        break;
                    case COMPLETED:
                        // Cancel came too late, job completed
                        hctx.setCurrentStage(PowerReadingContext.Stage.DONE);
                    default:
                        if (!hctx.isDone()) {
                            hctx.setCurrentStage(PowerReadingContext.Stage.CANCEL_PENDING);
                        }
                        break;
                }
            }
            public Entity describe() {
                return null;
            }
        },
        DONE(180) {
            public void process(PowerReadingContext hctx) throws Exception {
                DoneTask task = new DoneTask();
                task.execute(hctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(hctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.ASSET, hctx.getTarget(),
                        hctx.describe(true, null),
                        hctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return DoneTask.describe();
            }
        },
        ERROR(190) {
            public void process(PowerReadingContext hctx) throws Exception {
                ErrorTask task = new ErrorTask();
                task.execute(hctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(hctx);
                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate,
                        MessagingManager.TYPE.ASSET, hctx.getTarget(),
                        hctx.describe(false, null),
                        hctx.getJobStateData().getOwner());
            }
            public Entity describe() {
                return null;
            }
        },
        CANCELLED(200) {
            public void process(PowerReadingContext hctx) throws Exception {
                CancelTask task = new CancelTask();
                task.execute(hctx);
                CleanupTask cleanuptask = new CleanupTask();
                cleanuptask.execute(hctx);
            }
            public Entity describe() {
                return null;
            }
        };

        private final int m_code;
        public int code() {
            return m_code;
        }

        private Stage(final int code) {
            this.m_code = code;
        }

        static Map<Integer, PowerReadingContext.Stage> m_slookup = new HashMap<Integer, PowerReadingContext.Stage>();
        static {
            for (PowerReadingContext.Stage state : EnumSet.allOf(PowerReadingContext.Stage.class)) {
                m_slookup.put(state.code(), state);
            }
        }

        public static PowerReadingContext.Stage lookup(final int code) {
            return m_slookup.get(code);
        }
        public static int lookup(final PowerReadingContext.Stage stage) {
            for (PowerReadingContext.Stage state : EnumSet.allOf(PowerReadingContext.Stage.class)) {
                if (state == stage) {
                    return state.code();
                }
            }
            return 0;
        }


    }

}
