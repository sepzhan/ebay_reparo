package com.ebay.cloud.reparo.heatmap.power;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.*;
import com.ebay.cloud.reparo.heatmap.MetricCacheFactory;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.heatmap.sensor.interpreter.AbstractSensorInterpreter;
import com.ebay.cloud.reparo.heatmap.sensor.interpreter.DcmiPowerReadingInterpreter;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.heatmap.util.PrivateKeyBasedSSHPoolManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.network.NetworkingRemediationService;
import com.ebay.cloud.reparo.network.NetworkingRemediationServiceImpl;
import com.ebay.cloud.reparo.osisoft.OsiSoftManager;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.content.editor.StringUtils;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jsoup.helper.StringUtil;
import org.springframework.util.CollectionUtils;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

public class PowerCollector extends Collector {

    private static String GROUP_PREFIX="group_";

    private static int POWER_READING_TIMEOUT=PaasContext.getIntProperty("heatmap.power.reading.timeout",4000);

    private List<Entity> assets;

    private List<String> brokenLomAssetList;

    private List<PowerConsumptionState> powerConsumptionStateList;

    private PrivateKeyBasedSSHPoolManager sshPoolManager;

    public PowerCollector() {
        super(MetricType.POWER_METRIC);
        assets=new ArrayList<>();
        powerConsumptionStateList = new ArrayList<>();
        brokenLomAssetList = new ArrayList<>();
    }

    @Override
    public void wrapperAll() {
        SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(),
                IndexManager.TYPEAHEAD_INDEX);
        assets = sindex.getList();
    }

    @Override
    public void wrapperTargets(List<String> targets) {
        if(CollectionUtils.isEmpty(targets)){
           return;
        }else{
            SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(),
                    IndexManager.TYPEAHEAD_INDEX);
            for(String assetId : targets){
                Entity entity = sindex.get(assetId,IndexManager.ASSET);
                if(entity!=null){
                    assets.add(entity);
                }else{
                    //find from
                    String rackId = StateServer.getInstance().rackOnAsset(assetId);
                    if(org.apache.commons.lang.StringUtils.isNotBlank(rackId)){
                        EntityResult result = StateServer.getInstance().asset(rackId,assetId,StateServer.SOURCE.DEFAULT);
                        if(result.getTotalNum()>0){
                            entity = result.getResult().get(0);
                            assets.add(entity);
                            continue;
                        }
                    }
                    LOG.INFO(this,"asset : "+assetId+"is not supported");
                }
            }
        }
    }

    @Override
    public void setCollectorTargets(List<String> assetids){
        setModal(false);
        super.setCollectorTargets(assetids);
    }

    @Override
    public boolean initCollectorInternal() {
        //filter out broken lom assets
        StorageManager faultyStorageManager = StorageFactory.createStorageManager();
        Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(getTargets(),
                new ArrayList<String>(Arrays.asList(
                        new String[]  {
                                MetricType.LOM_METRIC.getType()
                        }
                )),
                new ArrayList<String>(),
                null,
                null,
                null,
                DBStorageManager.FAULTY_ALERTS_QUERY_TYPE.LATEST);
        for(String assetId : getTargets()){
            if(eMap.containsKey(assetId)){
                if(!CollectionUtils.isEmpty(eMap.get(assetId).getFaultyAlerts())){
                    brokenLomAssetList.add(assetId);
                }
            }
        }
        if(!BY_PASS_SPC){
            sshPoolManager = new PrivateKeyBasedSSHPoolManager();
            sshPoolManager.startPool(PrivateKeyBasedSSHPoolManager.EAZ_DHCP_SERVERS,
                    PrivateKeyBasedSSHPoolManager.DEFAULT_IDLE_INSTANCE,
                    200,
                    SSHManager.class);
            if(sshPoolManager.isHealthPool()){
                LOG.INFO(this, "ssh pool manager intialized");
                return true;
            }
        }
        return true;
    }

    @Override
    public void loadComponentMetrics() {
        final Map<String, List<Entity>> groups = new HashMap<>();
        for(int i=0 ; i< assets.size() ; i++){
            String key = GROUP_PREFIX + i%POWER_GROUP_COUNT;
            if(!groups.containsKey(key)){
                groups.put(key,new ArrayList<Entity>());
            }
            groups.get(key).add(assets.get(i));
        }

        ExecutorService executorService = PaasContext.newFixedThreadPool(POWER_GROUP_COUNT+5, 5000);
        List<Future<List<PowerConsumptionState>>> powerReadingResultList = new ArrayList<>();

        for(Map.Entry<String,List<Entity>> entry : groups.entrySet()){
            powerReadingResultList.add(executorService.submit(new AssetPowerConsumptionCollectionThread(entry.getValue())));
        }
        int waitCount = 0;
        while (!waitJobDone(powerReadingResultList,POWER_READING_TIMEOUT*1000)){
            if(++waitCount>2){
                break;
            }
        }

        for(Future<List<PowerConsumptionState>> future : powerReadingResultList ){
            if(future.isDone()){
                try{
                    powerConsumptionStateList.addAll(future.get());
                }catch (Exception ex){
                    LOG.ERROR(this,ex,"ERROR occured during retrieving power reading result");
                }
            }
        }
    }


    public void readLatestPowerData(){
        this.powerConsumptionStateList = MongoPowerConsumptionStateDao.getInstance().readLastPowerData(this.getTargets());
    }

    public Map<String,List<PowerConsumptionState>> getPowerConsumptionHistory(Date start, Date end, int pageSize, int pageNumber){
        return MongoPowerConsumptionStateDao.getInstance().readPowerConsumptionHistory(this.getTargets(),start,end,pageSize,pageNumber);
    }

    public List<PowerConsumptionState> getPowerConsumptionStateList() {
        return powerConsumptionStateList;
    }

    private boolean waitJobDone(List<Future<List<PowerConsumptionState>>> fsList, final int waitTimeinMS) {
        final int checkTimes = 1000;
        final int everySleepTime = waitTimeinMS / checkTimes;
        for (int i = 0; i < checkTimes; ++i) {
            try {
                Thread.sleep(everySleepTime);
            }catch (Exception e){
                // ignore exception
            }
            int notDoneThreadNumber = 0;
            for (Future<List<PowerConsumptionState>> fs : fsList) {
                if (!fs.isDone()) {
                    notDoneThreadNumber ++;
                }
            }
            if (notDoneThreadNumber == 0) return true;
        }

        return false;
    }

    class AssetPowerConsumptionCollectionThread implements Callable<List<PowerConsumptionState>> {
        private List<Entity> entities;
        private List<PowerConsumptionState> powerReadingResult;
        private String checkDate;
        private NetworkingRemediationService networkingRemediationService = new NetworkingRemediationServiceImpl();
        AssetPowerConsumptionCollectionThread(List<Entity> entities){
            this.entities = entities;
            checkDate = DateUtil.format(new Date());
            powerReadingResult = new ArrayList<>();
        }

        @Override
        public List<PowerConsumptionState> call() throws Exception {
            StateServer stateServer =  StateServer.getInstance();

            for(Entity entity : this.entities){

                String assetId = entity.getName();
                String rackId = entity.get(StateConstants.RACKID);
                EntityResult result =stateServer.asset(entity.get(StateConstants.RACKID),assetId,StateServer.SOURCE.CMS);
                Entity asset = result.getSingle();
                String assetType = asset.get(StateConstants.ASSETTYPE);

                PowerConsumptionState powerState = PowerConsumptionState.createInstance(assetType);
                powerState.setDeviceId(assetId);
                powerState.setDeviceType(assetType);
                powerState.setCreateDate(new Date());
                powerState.setRackId(rackId);

                // is server
                if(StringUtils.equalsIgnoreCase("Server",assetType)){
                    ((AssetPowerConsumptionState)powerState).setSku(entity.get(StateConstants.SKU));
                    powerReadingResult.add(getServerPowerConsumption(entity,powerState));
                }else if(StringUtils.equalsIgnoreCase("Network Equipment",assetType)){
                    powerReadingResult.add(getSwitchPowerConsumption(entity,powerState));
                }else if(StringUtils.equalsIgnoreCase("Rack",assetType)){
                    powerReadingResult.add(getRackPowerConsumption(entity,powerState));
                }else{
                    LOG.INFO(this,"Unsupported asset type : "+assetType+", "+entity.get(StateConstants.ASSETID));
                    powerReadingResult.add(null);
                }
            }
            return powerReadingResult;

        }

        private  PowerConsumptionState getServerPowerConsumption(Entity entity,PowerConsumptionState powerState){
            String assetId = entity.getName();
            BMC.BMCFade bmcFade = HeatMapUtil.loadAssetBMC(assetId);
            if(bmcFade!=null){
                String sku = bmcFade.getSku();
                PWRCommand pwrCommand = PWRCommand.CommandMapper.getCommandBySku(sku);
                if(pwrCommand==null){
                    LOG.INFO(this,"asset :"+assetId+" of sku "+sku+" is not supported for power reading");
                    powerState.setStatus(PowerConsumptionState.NOT_SUPPORTED);
                }else{
                    powerState = collectServerPower(powerState, bmcFade, pwrCommand);
                    if(StringUtils.equalsIgnoreCase(powerState.getStatus(),DcmiPowerReadingInterpreter.POWER_READING_DEACTIVATED)){
                        pwrCommand = PWRCommand.CommandMapper.getBackupCommandBySku(sku);
                        if(pwrCommand!=null){
                            powerState = collectServerPower(powerState, bmcFade, pwrCommand);
                        }
                    }
                }
            }else{
                LOG.INFO(this,"Failed to initialize the bmc fade for asset :"+assetId);
                powerState.setStatus(PowerConsumptionState.NOT_SUPPORTED);
            }
            return powerState;
        }

        private PowerConsumptionState collectServerPower(PowerConsumptionState powerState, BMC.BMCFade bmcFade, PWRCommand pwrCommand) {
            String powerReadingResult="";
            String assetId = bmcFade.getAssetId();
            String sku = bmcFade.getSku();
            if(isLomBroken(assetId)){
                powerReadingResult = "Error : this asset's LOM is broken";
            } else if(     org.apache.commons.lang.StringUtils.containsIgnoreCase(bmcFade.getDHCPServer(), "eaz") ||
                    org.apache.commons.lang.StringUtils.containsIgnoreCase(bmcFade.getDHCPServer(), "qa")){
                if(PaasContext.isProduction()){
                    if(BY_PASS_SPC){
                        powerReadingResult =  bmcFade.bmcPowerCheck(null,false,pwrCommand,true);
                    }else if (sshPoolManager.isHealthPool()) {
                        SSHManager sshManager =null;
                        try{
                            sshManager = sshPoolManager.borrowInstance(bmcFade.getDHCPServer());
                            powerReadingResult = bmcFade.bmcPowerCheck(sshPoolManager.borrowInstance(bmcFade.getDHCPServer()),false,pwrCommand);
                        }catch (Exception e){}
                        finally {
                            if(sshManager!=null){
                                sshPoolManager.returnInstance(bmcFade.getDHCPServer(), sshManager);
                            }
                        }
                    }else{
                        powerReadingResult = "Error : ssh connection to spc server is not available";
                    }
                }else{
                    powerReadingResult = "Error : Skip power check in non-prod environment for eaz server";
                }
            }else{
                powerReadingResult =  bmcFade.bmcPowerCheck(null,false,pwrCommand,true);
            }
            if(StringUtil.isBlank(powerReadingResult)||!isValidateResult(powerReadingResult)){
                powerState.setComments(powerReadingResult);
                powerState.setStatus(PowerConsumptionState.ERROR);
            }else{
                // intepret data
                AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
                Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
                interpreter.interpretSensorValue(powerReadingResult,checkDate,filterComponentsMap,null);
                // collect data
                List<SensorCollector.SensorData> checkResultList = filterComponentsMap.get(SENSOR.PWR.getName());
                if(!CollectionUtils.isEmpty(checkResultList)){
                    SensorCollector.SensorData powerData = checkResultList.get(0);
                    Double power = ConverterUtils.tryParseToDouble(powerData.getValue());
                    powerState.setValue(power);
                    powerState.setStatus(powerData.getStatus());
                    if(PWRCommand.CommandMapper.supportingChassisPowerReading(sku,pwrCommand)){
                        powerState.setComments("CHASSIS LEVEL POWER");
                    }

                }else{
                    powerState.setComments(powerReadingResult);
                    powerState.setStatus(PowerConsumptionState.ERROR);
                }
            }
            return powerState;
        }

        private boolean isValidateResult(String result){
            if (org.apache.commons.lang.StringUtils.isNotBlank(result)) {
                if (!org.apache.commons.lang.StringUtils.equalsIgnoreCase(result, BMC.LOMRESPONSE.CONNERROR.toString())
                        && !org.apache.commons.lang.StringUtils.equalsIgnoreCase(result, BMC.LOMRESPONSE.UNRESPONSIVE.toString())
                        && !org.apache.commons.lang.StringUtils.equalsIgnoreCase(result, BMC.LOMRESPONSE.RESPONSE_WITHOUT_CONTENT.toString())) {
                    return true;

                }
            }
            return false;
        }

        private boolean isLomBroken(String assetid){
            for(String brokenAssetId : brokenLomAssetList){
                if(StringUtils.equalsIgnoreCase(assetid,brokenAssetId)){
                    return true;
                }
            }
            return false;
        }

        private  PowerConsumptionState getSwitchPowerConsumption(Entity entity,PowerConsumptionState powerState){
            String assetId = entity.getName();
            String switchName = StateServer.getInstance().getSwitchLabel(assetId,StateServer.SOURCE.DEFAULT);
            if(org.apache.commons.lang.StringUtils.isNotBlank(switchName)){
                ((SwitchPowerConsumptionState)powerState).setSwitchName(switchName);
                try{
                    ObjectNode powerReadingResult = networkingRemediationService.scanSwitchPower(switchName);
                    LOG.INFO(this,"power reading result :"+JacksonUtil.toJSon(powerReadingResult));
                    Boolean isComplete = powerReadingResult.get("is_complete").asBoolean();
                    Boolean isFailed = powerReadingResult.get("is_failed").asBoolean();
                    ObjectNode workData = JacksonUtil.readValue(powerReadingResult.get("worker_data").asText(), ObjectNode.class);
                    if(!isComplete){
                        powerState.setStatus(PowerConsumptionState.ERROR);
                        powerState.setComments("ERROR: Timeout when reading switch power");
                    }else if(isFailed){
                        String error = JacksonUtil.toJSon(workData.get("errors"));
                        powerState.setComments(error);
                        powerState.setStatus(PowerConsumptionState.ERROR);
                    }else{
                        ArrayNode parsedResult = (ArrayNode)workData.get("parsed_result");
                        if(parsedResult.size()==0){
                            powerState.setStatus(PowerConsumptionState.ERROR);
                            powerState.setComments("ERROR: No power data read from server.");
                        }else{
                            Double powerConsumption = 0D;
                            float capacity = 0;
                            for(int i = 0; i< parsedResult.size(); i++){
                                ObjectNode parsedNode = (ObjectNode)parsedResult.get(0);
                                if(parsedNode.has("capacity")){
                                    capacity += Float.valueOf(parsedNode.get("capacity").asText());
                                }
                                powerConsumption += Float.valueOf(parsedNode.get("output_power").asText());
                            }
                            powerState.setStatus(PowerConsumptionState.OK);
                            powerState.setValue(powerConsumption);
                            ((SwitchPowerConsumptionState)powerState).setCapacity(String.valueOf(capacity));
                        }
                    }
                }catch (Exception e){
                    powerState.setStatus(PowerConsumptionState.ERROR);
                    powerState.setComments(e.getMessage());
                    LOG.ERROR(this,e,"Error occurred when reading switch power :"+assetId);
                }
            }
            return powerState;
        }

        private  PowerConsumptionState getRackPowerConsumption(Entity entity,PowerConsumptionState powerState){
            String rackId = entity.get(StateConstants.RACKID);
            if(org.apache.commons.lang.StringUtils.isNotBlank(rackId)){
                ((RackPowerState)powerState).setRackId(rackId);
                String rackWebId = OsiSoftManager.getInstance().getRackWebId(rackId);
                EntityResult rackResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
                        "rack:" + entity.get(StateConstants.RACKID).toLowerCase(), 1, false);

                Entity rack = rackResult.getTotalNum()>0?rackResult.getFirst():null;
                String sku = rack==null?"":rack.get(StateConstants.RACKPROFILE);

                if(org.apache.commons.lang.StringUtils.isNotBlank(rackWebId)){
                    PaasResponse r= new PaasResponse(null,null,null,null,null);
                    Entity checkResult = OsiSoftManager.getInstance().getRackPowerReading(r,rackWebId);

                    //parse result
                    if(r.getStatus().getStatusCode()==OsiSoftManager.NORESPONSE){
                        powerState.setValue(0D);
                        powerState.setStatus(PowerConsumptionState.ERROR);
                        powerState.setComments("ERROR: Failed to read rack power, no response from OSISoft");
                        ((RackPowerState)powerState).setOSISoftPickTime(null);
                        ((RackPowerState)powerState).setAllocationType(null);
                        ((RackPowerState)powerState).setAllocation(null);
                        ((RackPowerState)powerState).setCapacity(0D);
                    }else{
                        Double power = ConverterUtils.tryParseToDouble(checkResult.get("power"));
                        Double powerAllocation = ConverterUtils.tryParseToDouble(checkResult.get("powerAllocation"));
                        Double temperatureCold = ConverterUtils.tryParseToDouble(checkResult.get("temperatureCold"));
                        Double temperatureHot = ConverterUtils.tryParseToDouble(checkResult.get("temperatureHot"));
                        Double temperatureDelta = ConverterUtils.tryParseToDouble(checkResult.get("temperatureDelta"));
                        String timeStamp = checkResult.get("timestamp");

                        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
                        Date timeStampDate;
                        try{
                            timeStampDate = sdf.parse(timeStamp);
                        }catch (Exception ex){
                            LOG.ERROR(this,"Error when parsing date : "+ timeStamp);
                            timeStampDate = powerState.getCreateDate();
                        }
                        powerState.setValue(power);
                        powerState.setStatus(PowerConsumptionState.OK);
                        ((RackPowerState)powerState).setOSISoftPickTime(timeStampDate);
                        ((RackPowerState)powerState).setAllocationType(checkResult.get("allocationType"));
                        ((RackPowerState)powerState).setAllocation(powerAllocation);
                        Double capacity = ConverterUtils.tryParseToDouble(checkResult.get("capacity"));
                        ((RackPowerState)powerState).setCapacity(capacity);
                        ((RackPowerState)powerState).setAlertStatus(checkResult.get("status"));
                        ((RackPowerState)powerState).setAlertStatusPower(checkResult.get("alertStatusPower"));
                        ((RackPowerState)powerState).setAlertStatusCapacity(checkResult.get("alertStatusCapacity"));
                        ((RackPowerState)powerState).setAlertStatusTemperature(checkResult.get("alertStatusTemperature"));
                        ((RackPowerState)powerState).setTscifAltName(checkResult.get("tscifAltName"));
                        ((RackPowerState)powerState).setTscifName(checkResult.get("tscifName"));
                        ((RackPowerState)powerState).setTscifRowName(checkResult.get("tscifRowName"));


                        ((RackPowerState)powerState).setTempColdAisle(temperatureCold);
                        ((RackPowerState)powerState).setTempHotAisle(temperatureHot);
                        ((RackPowerState)powerState).setTempDelta(temperatureDelta);
                        ((RackPowerState)powerState).setRoom(checkResult.get("room"));
                        ((RackPowerState)powerState).setRow(checkResult.get("row"));
                        ((RackPowerState)powerState).setSkuType(checkResult.get("skuType"));
                        ((RackPowerState)powerState).setSku(org.apache.commons.lang.StringUtils.isNotBlank(checkResult.get("sku"))?checkResult.get("sku"):sku);

                    }
                }else{
                    powerState.setValue(0D);
                    powerState.setStatus(PowerConsumptionState.ERROR);
                    powerState.setComments("ERROR: Impossible to find the webid of rack "+rackId);
                    ((RackPowerState)powerState).setOSISoftPickTime(null);
                }
            }else{
                powerState.setValue(0D);
                powerState.setStatus(PowerConsumptionState.ERROR);
                powerState.setComments("ERROR: rackid is empty");
                ((RackPowerState)powerState).setRackId("");
                ((RackPowerState)powerState).setOSISoftPickTime(null);
                ((RackPowerState)powerState).setAllocationType(null);
                ((RackPowerState)powerState).setAllocation(null);
                ((RackPowerState)powerState).setCapacity(null);
            }
            return powerState;
        }
    }
}
