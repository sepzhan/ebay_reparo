package com.ebay.cloud.reparo.api.v2;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.*;
import com.ebay.cloud.reparo.ecam.EcamClient;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.power.PowerCache;
import com.ebay.cloud.reparo.heatmap.power.PowerCollector;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.*;
import javax.ws.rs.core.*;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.*;

@SwaggerDefinition(tags = @Tag(name = "Utilization",
        description = "Power utilization: real-time rack power from ECAM, latest and historical per-asset/per-rack power readings, power-reading jobs, and enrollment of assets/racks in periodic power collection (POWER_READING_SHARK)."))
@Api(value = "/v2/utilization", tags = "Utilization")
@Path("/v2/utilization")
public class ResourceUtilizationController {

    /*
     * Swagger wording shared by the endpoints below, kept in one place so the same behavior is always
     * described the same way. Annotation values must be compile-time constants, hence String constants.
     */

    /** Describes every callback parameter: DefaultOutputQueryParamFilter rejects JSONP requests. */
    private static final String CALLBACK_DOC = "Not supported: a request with a callback parameter is rejected with "
            + "HTTP 400 (JSONP is disabled)";

    /** The output value that selects a JSON response; also the default when output is missing or blank. */
    private static final String JSON_OUTPUT = "json";

    /** Describes an output parameter that the endpoint ignores. */
    private static final String OUTPUT_UNUSED_DOC = "Not used by this endpoint";

    /** Describes the output parameter of the stored-reading searches, which only reaches the error path. */
    private static final String SEARCH_OUTPUT_DOC = "Affects error responses only: csv returns the error as a text/csv "
            + "attachment; json (the default) or any other value returns JSON. Successful responses are always JSON";

    /** Example-bearing description of a rack id parameter. */
    private static final String RACK_ID_DOC = "Rack id in CMS format, e.g. LVS:LVS01:01-400:16:05";

    /** Example-bearing description of an asset id list request body. */
    private static final String ASSET_LIST_DOC = "JSON array of asset ids, e.g. [\"ASSET00225212\"]";

    /** Lead-in for failures reported inside the standard response object rather than as an HTTP status. */
    private static final String WRAPPED_FAILURE_DOC = " Failure: HTTP 200 with the standard response object "
            + "({\"status\": {\"statusCode\", \"message\"}, \"result\"}), whose status.statusCode is ";

    /** Failure sentence for endpoints that let exceptions escape to the servlet container. */
    private static final String UNWRAPPED_FAILURE_DOC = " Failure: an unexpected error returns HTTP 500 from the "
            + "server, without the standard response object.";

    /** Caveat shared by the endpoints that write or read the POWER_READING_SHARK candidate list. */
    private static final String MONGO_DISABLED_DOC = " When Reparo's MongoDB data store is disabled, nothing is "
            + "saved or looked up, and the endpoint still returns HTTP 200";

    /**
     * Caveat shared by the rack endpoints: StateServer.getRackAssetId returns "" for a rack with no Rack asset
     * and null when the CMS query fails, instead of throwing, so these cases never reach the HTTP 500 path.
     */
    private static final String RACK_UNRESOLVED_DOC = " A rack that can't be resolved (unknown rack id, no asset "
            + "of type Rack in CMS, or a failed CMS query) is not reported as an error; the endpoint still returns "
            + "HTTP 200";

    @ApiOperation(value = "Get real-time rack power draw from ECAM",
            notes = "Reads the rack's current \"Demand (W)\" value live from ECAM PI. Nothing is read from or "
                    + "written to Reparo's stored power data."
                    + " Success: HTTP 200 with the standard response object; result holds one entity with "
                    + "valueWatts, timestamp, units and the ECAM quality flags (good, questionable, substituted)."
                    + WRAPPED_FAILURE_DOC + "400 when the rack id is malformed, and 500 when ECAM is unreachable or "
                    + "has no rack or no Demand (W) attribute for it.")
    @GET
    @Path("/rack/power/realtime/{rackid}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getRealtimeRackPower(@ApiParam(value = RACK_ID_DOC, required = true) @PathParam("rackid") String rackId,
            @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
            @Context final HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context final UriInfo uriInfo) {
        final EntityResponse response = new EntityResponse("RealtimeRackPower", rackId, uriInfo, headers, request);
        long startTime = System.currentTimeMillis();
        LOG.INFO(this, "RealtimeRackPower API request: rackId=" + rackId + ", user=" + response.getUser()
                + ", remoteAddress=" + request.getRemoteAddr());
        try {
            Map<String, String> reading = EcamClient.getRackPowerReading(rackId);
            Entity entity = new Entity(Entity.ECAM_SERVICE, "RackPower", rackId);
            for (Map.Entry<String, String> field : reading.entrySet()) {
                entity.set(field.getKey(), field.getValue());
            }
            response.setResult(new EntityResult(Arrays.asList(entity)));
            response.getStatus().setStatusCode(PaasStatus.OK);
                LOG.INFO(this, "RealtimeRackPower API success: rackId=" + rackId + ", user=" + response.getUser()
                    + ", elapsedMs=" + (System.currentTimeMillis() - startTime));
        } catch (IllegalArgumentException exception) {
                LOG.WARN(this, "RealtimeRackPower API rejected: rackId=" + rackId + ", user=" + response.getUser()
                    + ", reason=" + exception.getMessage());
            response.setStatusMessage(PaasStatus.BADREQUEST, exception.getMessage());
        } catch (Exception exception) {
                LOG.ERROR(this, exception, "RealtimeRackPower API failed: rackId=" + rackId + ", user="
                    + response.getUser() + ", elapsedMs=" + (System.currentTimeMillis() - startTime));
            response.setStatusMessage(PaasStatus.ERROR, exception.getMessage());
        }
        return response.finish("json", callback, null);
    }

    @ApiOperation(value = "Schedule a power-reading job for assets",
            notes = "Schedules a one-off PowerReadingJob that collects the current power reading of each listed "
                    + "asset and stores it, so that it becomes visible through /power/search and "
                    + "/power/search/history. Requires core-user permission."
                    + " Success: with output=json (the default), HTTP 200 with the standard response object; result "
                    + "holds one entity with jobid, owner and a jobdetail URL. With any other output value, HTTP 303 "
                    + "redirect to the job details page."
                    + WRAPPED_FAILURE_DOC + "403 without core-user permission, and 500 when the job cannot be "
                    + "scheduled.")
    @POST
    @Path("/power")
    @Produces(MediaType.APPLICATION_JSON)
    public Response schedulePowerReading (@ApiParam(value = ASSET_LIST_DOC, required = true) @RequestBody List<String> assetList,
                                          @ApiParam(value = "json (the default, also used when output is empty) returns the job id in the response; any other value redirects (HTTP 303) to the job details page") @QueryParam("output")String output,
                                          @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
                                          @Context final HttpHeaders headers,
                                          @Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo){
        final EntityResponse r = new EntityResponse(SENSOR.PWR.getName(), "", uriInfo, headers, request);
        final String effectiveOutput = jsonIfBlank(output);
        try{
            if(AuthManager.getInstance().hasPermission(r,request,true,false,false)){
                JobsManager.getInstance().powerReading(r,assetList);
                String jobid = r.getId();
                if(StringUtils.isNotBlank(jobid)){
                    if (!StringUtils.equalsIgnoreCase(effectiveOutput, JSON_OUTPUT)) {
                        try {
                            String redirectUrl = "/jobs/details/" + URLEncoder.encode(jobid, "UTF-8");
                            return r.redirectSeeOther(redirectUrl);
                        } catch (UnsupportedEncodingException e) {
                            LOG.ERROR(this, e, "URLEncoder error: " + jobid);
                            return r.finish(effectiveOutput, callback, "/dashboard/index.jsp", e);
                        }
                    }else{
                        EntityResult result = new EntityResult();
                        List<Entity> entities = new ArrayList<>();
                        Entity entity = new Entity("Sensor", "PowerReadingJob", "");
                        entity.set("jobid", jobid);
                        entity.set("owner", r.getUser());
                        try {
                            entity.set("jobdetail", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/"
                                    + URLEncoder.encode(jobid, "UTF-8") + "?output=json");
                        } catch (UnsupportedEncodingException e) {
                        }
                        entities.add(entity);
                        result.setResult(entities);
                        r.setResult(result);
                        r.setLabel(jobid);
                        r.getStatus().setStatusCode(PaasStatus.OK);
                    }
                }else{
                    r.setStatusMessage(HttpStatus.INTERNAL_SERVER_ERROR.value(),"Failed to schedule power reading job");
                }
            }else{
                r.setStatusMessage(HttpStatus.FORBIDDEN.value(),"Your account is not allowed to trigger the job");
            }
        }catch (Exception e){
            LOG.ERROR(this,"Error occurred when scheduling power reading job."+e.getMessage());
            r.setStatusMessage(HttpStatus.INTERNAL_SERVER_ERROR.value(),"Error occurred when scheduling power reading job");
        }
        return r.finish("json", callback , "/reparo/jobs");
    }


    @ApiOperation(value = "Get latest stored power per rack, with per-asset breakdown",
            notes = "Request body: {\"racks\": [\"<rackid>\", ...]}. For each rack, it resolves the rack's assets "
                    + "and rack switches from CMS, then returns the latest stored rack power record together with the "
                    + "latest stored reading of each of those assets (rackBreakDown). assetTotalPower is the sum of "
                    + "the asset readings whose status is OK. These are stored readings, not live values: use "
                    + "/rack/power/realtime/{rackid} for a live ECAM value."
                    + " Success: HTTP 200 with a JSON array of rack records (not wrapped in the standard response "
                    + "object)."
                    + WRAPPED_FAILURE_DOC + "500 when the body is not valid JSON, racks is not an array, or reading "
                    + "the power data fails. The one exception: when the body has no racks property, the response is "
                    + "HTTP 400 with a plain-text message.")
    @POST
    @Path("/rack/power/search")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getLatestAssetsPowerRack(@ApiParam(value = "JSON object with a racks array of rack ids in CMS format, e.g. {\"racks\": [\"LVS:LVS01:01-400:16:05\"]}", required = true) @RequestBody String body,
                                         @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
                                         @Context final HttpHeaders headers,
                                         @Context HttpServletRequest request,
                                         @Context HttpServletResponse response,
                                         @Context final UriInfo uriInfo){

        final EntityResponse r = new EntityResponse(SENSOR.PWR.getName(), "", uriInfo, headers, request);
        JSONObject jsonInput;
        try {
            jsonInput = JacksonUtil.readValue(body, JSONObject.class);
        }catch (Exception e){
            r.setStatusMessage(HttpStatus.INTERNAL_SERVER_ERROR.value(),"Invalid input, the input must be in json format.");
            return r.finish("json", callback , "index");
        }
        try{
            if(jsonInput.containsKey("racks")){
                JSONArray racks = jsonInput.getJSONArray("racks");
                Map<String,List<String>> rackAssets = new HashMap<>();
                for(Object rack : racks){
                    //get assets
                    EntityResult searchResult = StateServer.getInstance().assets(rack.toString(),true,StateServer.SOURCE.DEFAULT);
                    rackAssets.put(rack.toString(),new ArrayList<String>());
                    if(searchResult.getResult()!=null){
                        for(int i =0 ; i<searchResult.getTotalNum() ; i++){
                            Entity asset = searchResult.getResult().get(i);
                            rackAssets.get(rack.toString()).add(asset.getName());
                        }
                    }
                    //get switches
                    List<Entity> switches = StateServer.getInstance().getRackSwitchesFromRack(rack.toString(),StateServer.SOURCE.DEFAULT);
                    if(CollectionUtils.isNotEmpty(switches)){
                        for(Entity s : switches){
                            rackAssets.get(rack.toString()).add(s.getName());
                        }
                    }
                }

                List<RackPowerState> rackPowerList = new ArrayList<>();
                for(String rack : rackAssets.keySet()){
                    List<RackPowerState> rackPowerStates = MongoPowerConsumptionStateDao.getInstance().readLatestRackPowerData(Arrays.asList(new String[]{
                        rack
                    }));
                    RackPowerState rackPowerState = rackPowerStates.size()>0?rackPowerStates.get(0):new RackPowerState();
                    rackPowerState.setRackId(rack);
                    rackPowerState.rackBreakDown(getAssetsPowerData(rackAssets.get(rack)));
                    float totalPower=0;
                    for(PowerConsumptionState assetPowerState : rackPowerState.getRackBreakDown()){
                        if(StringUtils.equalsIgnoreCase(PowerConsumptionState.OK, assetPowerState.getStatus())){
                            Double assetPower = assetPowerState.getValue();
                            totalPower += assetPower;
                        }
                    }
                    rackPowerState.assetTotalPower(String.valueOf(totalPower));
                    rackPowerList.add(rackPowerState);
                }
                return Response.status(HttpStatus.OK.value()).entity(rackPowerList).build();
            }else{
                return Response.status(HttpStatus.BAD_REQUEST.value())
                        .entity("racks property cannot be found in the request")
                        .build();
            }
        }catch (Exception ex){
            LOG.ERROR(this,ex,"Error occurred when reading power data.");
            r.setStatusMessage(HttpStatus.INTERNAL_SERVER_ERROR.value(),"Error occurred when reading power data.");
        }
        return r.finish("json", callback , null);
    }


    @ApiOperation(value = "Get latest stored power reading per asset",
            notes = "Returns the most recent stored power reading of each listed asset (value, status, createDate, "
                    + "deviceType, rackId). An asset with no stored reading is left out of the result."
                    + " Success: HTTP 200 with a JSON array of readings (not wrapped in the standard response "
                    + "object)."
                    + WRAPPED_FAILURE_DOC + "500 when reading the power data fails (with output=csv, the same "
                    + "error is returned as a text/csv attachment instead).")
    @POST
    @Path("/power/search")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getLatestAssetsPower(@ApiParam(value = ASSET_LIST_DOC, required = true) @RequestBody List<String> assetList,
                                         @ApiParam(value = SEARCH_OUTPUT_DOC) @QueryParam("output")String output,
                                         @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
                                         @Context final HttpHeaders headers,
                                         @Context HttpServletRequest request,
                                         @Context HttpServletResponse response,
                                         @Context final UriInfo uriInfo){
        return getAssetsPowerData(assetList,null,null,0,0,output,callback,headers,request,response,uriInfo,false);
    }

    @ApiOperation(value = "Get stored power reading history per asset",
            notes = "Returns stored power readings for the listed assets between start and end, newest first. Every "
                    + "reading in the range is returned, with no paging. start and end use the format "
                    + "yyyy-MM-dd HH:mm:ss. When start is missing or cannot be parsed, it defaults to 2 days ago. When"
                    + " end is missing or cannot be parsed, the range has no upper bound."
                    + " Success: HTTP 200 with a JSON object mapping each asset id to its readings (not wrapped in "
                    + "the standard response object); an asset with no readings in the range is left out."
                    + WRAPPED_FAILURE_DOC + "500 when reading the power data fails (with output=csv, the same "
                    + "error is returned as a text/csv attachment instead).")
    @POST
    @Path("/power/search/history")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getLatestAssetsPowerHistory(@ApiParam(value = ASSET_LIST_DOC, required = true) @RequestBody List<String> assetList,
                                         @ApiParam(value = "Range start, yyyy-MM-dd HH:mm:ss; defaults to 2 days ago when missing or unparseable") @QueryParam("start") String start,
                                         @ApiParam(value = "Range end, yyyy-MM-dd HH:mm:ss; no upper bound when missing or unparseable") @QueryParam("end") String end,
                                         @ApiParam(value = SEARCH_OUTPUT_DOC) @QueryParam("output")String output,
                                         @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
                                         @Context final HttpHeaders headers,
                                         @Context HttpServletRequest request,
                                         @Context HttpServletResponse response,
                                         @Context final UriInfo uriInfo){
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        Date startDate=null;
        try{
            startDate =  sdf.parse(start);
        }catch (Exception e){
            // ignore
        }
        if(startDate==null){
            Calendar today=Calendar.getInstance();
            today.add(Calendar.DATE,-2);
            startDate=today.getTime();
        }

        Date endDate=null;
        try{
            endDate = sdf.parse(end);
        }catch (Exception e){
            //ignore
        }
        return getAssetsPowerData(assetList,startDate,endDate,0,0,output,callback,headers,request,response,uriInfo,true);
    }

    @ApiOperation(value = "Enroll assets in periodic power collection",
            notes = "Adds the listed assets to the POWER_READING_SHARK candidate list in MongoDB. The "
                    + "PowerReadingShark cron job periodically schedules power-reading jobs for every asset on this "
                    + "list."
                    + " Success: HTTP 200 with an empty body." + MONGO_DISABLED_DOC + "."
                    + UNWRAPPED_FAILURE_DOC)
    @PUT
    @Path("/power/assets")
    @Produces(MediaType.APPLICATION_JSON)
    public Response addAssetsToPowerReadingShark(@ApiParam(value = ASSET_LIST_DOC, required = true) @RequestBody List<String> assetList,
                                                 @ApiParam(value = OUTPUT_UNUSED_DOC) @QueryParam("output")String output,
                                                 @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
                                                 @Context final HttpHeaders headers,
                                                 @Context HttpServletRequest request,
                                                 @Context HttpServletResponse response,
                                                 @Context final UriInfo uriInfo
                                                 ){
        MongoAssetOperationCandidateDao.getInstance().addToPowerReadingSharkAssetList(assetList);
        return Response.status(Response.Status.OK).build();
    }


    @ApiOperation(value = "Enroll racks in periodic power collection",
            notes = "Resolves each listed rack to the rack's own asset (the CMS asset of type Rack, not the servers "
                    + "in it) and adds those assets to the POWER_READING_SHARK candidate list, the same list as PUT "
                    + "/power/assets."
                    + " Success: HTTP 200 with an empty body." + MONGO_DISABLED_DOC + "."
                    + RACK_UNRESOLVED_DOC + ", and an empty or null asset id is enrolled in the rack's place."
                    + UNWRAPPED_FAILURE_DOC)
    @PUT
    @Path("/power/racks")
    @Produces(MediaType.APPLICATION_JSON)
    public Response addRackToPowerReadingShark(@ApiParam(value = "JSON array of rack ids in CMS format, e.g. [\"LVS:LVS01:01-400:16:05\"]", required = true) @RequestBody List<String> rackList,
                                                 @ApiParam(value = OUTPUT_UNUSED_DOC) @QueryParam("output")String output,
                                                 @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
                                                 @Context final HttpHeaders headers,
                                                 @Context HttpServletRequest request,
                                                 @Context HttpServletResponse response,
                                                 @Context final UriInfo uriInfo) throws Exception {
        List<String> assetList = new ArrayList<>();
        for(String rack:rackList){
            assetList.add(StateServer.getInstance().getRackAssetId(rack,StateServer.SOURCE.DEFAULT));
        }
        MongoAssetOperationCandidateDao.getInstance().addToPowerReadingSharkAssetList(assetList);
        return Response.status(Response.Status.OK).build();
    }

    @ApiOperation(value = "Check whether an asset is enrolled in periodic power collection",
            notes = "Looks the asset up in the POWER_READING_SHARK candidate list."
                    + " Success: HTTP 200 with {\"POWER_READING_SHARK\": true|false}." + MONGO_DISABLED_DOC
                    + " with false."
                    + UNWRAPPED_FAILURE_DOC)
    @GET
    @Path("/assetCandidateState/{assetid}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getAssetCandidateState(@ApiParam(value = "Asset id, e.g. ASSET00225212", required = true) @PathParam("assetid") String asset,
                                           @ApiParam(value = OUTPUT_UNUSED_DOC) @QueryParam("output")String output,
                                           @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
                                           @Context final HttpHeaders headers,
                                           @Context HttpServletRequest request,
                                           @Context HttpServletResponse response,
                                           @Context final UriInfo uriInfo){

        Map<String,Boolean> candidateStatus = new HashMap<>();
        candidateStatus.put(AssetOperationCandidate.POWER_READING_SHARK,MongoAssetOperationCandidateDao.getInstance().isPowerReadingCandidate(asset));

        return Response.status(Response.Status.OK).entity(candidateStatus).build();
    }

    @ApiOperation(value = "Check whether a rack is enrolled in periodic power collection",
            notes = "Resolves the rack to the rack's own asset (the CMS asset of type Rack) and looks that asset up "
                    + "in the POWER_READING_SHARK candidate list."
                    + " Success: HTTP 200 with {\"POWER_READING_SHARK\": true|false}." + MONGO_DISABLED_DOC
                    + " with false."
                    + RACK_UNRESOLVED_DOC + " with false, or with true if a rack that failed to resolve the same "
                    + "way was enrolled earlier through PUT /power/racks (a rack with no Rack asset and a failed "
                    + "CMS query map to two different placeholder asset ids)."
                    + UNWRAPPED_FAILURE_DOC)
    @GET
    @Path("/rackCandidateState/{rackid}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getRackCandidateState(@ApiParam(value = RACK_ID_DOC, required = true) @PathParam("rackid") String rackid,
                                          @ApiParam(value = OUTPUT_UNUSED_DOC) @QueryParam("output")String output,
                                          @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
                                          @Context final HttpHeaders headers,
                                          @Context HttpServletRequest request,
                                          @Context HttpServletResponse response,
                                          @Context final UriInfo uriInfo) throws Exception {
        String assetId = StateServer.getInstance().getRackAssetId(rackid,StateServer.SOURCE.DEFAULT);
        return getAssetCandidateState(assetId,output,callback,headers,request,response,uriInfo);
    }

    @ApiOperation(value = "List assets enrolled in periodic power collection",
            notes = "Lists the enrolled asset ids per candidate type. POWER_READING_SHARK is the only supported "
                    + "type."
                    + " Success: HTTP 200 with a JSON object mapping candidate type to asset ids; every type when "
                    + "jobType is blank, and an empty object for an unknown jobType." + MONGO_DISABLED_DOC
                    + " with an empty list."
                    + UNWRAPPED_FAILURE_DOC)
    @GET
    @Path("/assetCandidateState")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getAssetCandidate(@ApiParam(value = "Candidate type to list (only POWER_READING_SHARK is supported); blank lists every type") @QueryParam("jobType") String jobType,
                                      @ApiParam(value = OUTPUT_UNUSED_DOC) @QueryParam("output")String output,
                                      @ApiParam(value = CALLBACK_DOC) @QueryParam("callback") String callback,
                                      @Context final HttpHeaders headers,
                                      @Context HttpServletRequest request,
                                      @Context HttpServletResponse response,
                                      @Context final UriInfo uriInfo){
        Map<String,List<String>> candidateStatus = new HashMap<>();
        boolean putAll = false;
        if(StringUtils.isBlank(jobType)){
            putAll=true;
        }
        if(putAll||AssetOperationCandidate.POWER_READING_SHARK.equals(jobType)){
            candidateStatus.put(AssetOperationCandidate.POWER_READING_SHARK,MongoAssetOperationCandidateDao.getInstance().getPowerReadingSharkCandidates());
        }
        return Response.status(Response.Status.OK).entity(candidateStatus).build();
    }



    private List<PowerConsumptionState> getAssetsPowerData(List<String> assetList){
        PowerCollector powerCollector = new PowerCollector();
        BaseOperationalCache powerCache = new PowerCache();
        powerCollector.setCache(powerCache);
        powerCollector.setCollectorTargets(assetList);
        powerCollector.readLatestPowerData();
        List<PowerConsumptionState> powerConsumptionStateList = powerCollector.getPowerConsumptionStateList();
        return powerConsumptionStateList;
    }

    private Map<String,List<PowerConsumptionState>> getAssetsPowerHistory(List<String> assetList,
                                                                          Date start,
                                                                          Date end,
                                                                          int pageSize,
                                                                          int pageNumber){
        PowerCollector powerCollector = new PowerCollector();
        BaseOperationalCache powerCache = new PowerCache();
        powerCollector.setCache(powerCache);
        powerCollector.setCollectorTargets(assetList);

        if(pageSize==0){
            pageSize = 50;
        }
        Map<String,List<PowerConsumptionState>> powerHistory = powerCollector.getPowerConsumptionHistory(start,end,pageSize,pageNumber);
        return powerHistory;
    }

    private Response getAssetsPowerData(List<String> assetList,
                                        Date start,
                                        Date end,
                                        int pageSize,
                                        int pageNumber,
                                        String output,
                                        String callback,
                                        final HttpHeaders headers,
                                        HttpServletRequest request,
                                        HttpServletResponse response,
                                        final UriInfo uriInfo,
                                        Boolean includeHistory){
        final EntityResponse r = new EntityResponse(SENSOR.PWR.getName(), "", uriInfo, headers, request);
        output = jsonIfBlank(output);

        try{
            if(includeHistory){
                Map<String,List<PowerConsumptionState>> powerHistory = getAssetsPowerHistory(assetList,start,end,pageSize,pageNumber);
                return Response.status(HttpStatus.OK.value()).entity(powerHistory).build();
            }else{
                List<PowerConsumptionState> powerConsumptionStateList = getAssetsPowerData(assetList);
                return Response.status(HttpStatus.OK.value()).entity(powerConsumptionStateList).build();
            }
        }catch (Exception e){
            LOG.ERROR(this,"Error occurred when reading power data."+e.getMessage());
            r.setStatusMessage(HttpStatus.INTERNAL_SERVER_ERROR.value(),"Error occurred when reading power data");
        }

        //to be changed to power
        return r.finish(output, callback , null);
    }

    /**
     * Resolves the effective output format of a request, defaulting to JSON.
     *
     * <p>{@code DefaultOutputQueryParamFilter} already sets a missing {@code output} query parameter to
     * {@code json} before Jersey injects it, but it leaves an empty value ({@code ?output=}) as is and is
     * configured outside this class (in {@code web.xml}). Applying the default here as well keeps each
     * endpoint's documented default true on its own, without relying on that filter.
     *
     * <p>A non-blank value is returned unchanged; it is not validated or normalized.
     *
     * @param output the {@code output} query parameter as injected; may be {@code null}, empty or blank
     * @return {@link #JSON_OUTPUT} when {@code output} is {@code null}, empty or whitespace-only;
     *         otherwise {@code output} itself
     */
    private static String jsonIfBlank(String output) {
        return StringUtils.isBlank(output) ? JSON_OUTPUT : output;
    }
}
