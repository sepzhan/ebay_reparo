package com.ebay.cloud.reparo.api;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.Consumes;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.FormParam;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.fileupload.FileItem;
import org.apache.commons.fileupload.disk.DiskFileItemFactory;
import org.apache.commons.fileupload.servlet.ServletFileUpload;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.RegDriftInfo;
import com.ebay.cloud.reparo.api.data.VmRemediationNotificationInfo;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.alerts.Alert;
import com.ebay.cloud.reparo.db.alerts.Alert.AlertType;
import com.ebay.cloud.reparo.db.alerts.AlertAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.HypervisorAvailabilityUtil;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.MessagingIndex;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.ironic.IronicObjects.Node;
import com.ebay.cloud.reparo.ironic.NeutronObjects.HostBinding;
import com.ebay.cloud.reparo.ironic.NeutronObjects.Segment;
import com.ebay.cloud.reparo.ironic.NeutronObjects.SegmentBinding;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.tasks.FixFaultDomainTask;
import com.ebay.cloud.reparo.jobs.tasks.UpdateAssetAttrsTask;
import com.ebay.cloud.reparo.jobs.vm.down.Topic;
import com.ebay.cloud.reparo.jobs.vm.down.VmRemedationHepler;
import com.ebay.cloud.reparo.jobs.vm.down.VmRemediationNotificationUtils;
import com.ebay.cloud.reparo.jobs.vm.down.VmRemediationTask;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lcm.LifeCycleManager.AdminStatus;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketAssignee;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketAssigneeAccess;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.nova.NovaRegion;
import com.ebay.cloud.reparo.rebootservice.RebootInfo;
import com.ebay.cloud.reparo.rebootservice.RebootSelfServiceManager;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateSearch;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.C3Drift;
import com.ebay.cloud.reparo.util.Chart;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.ServletUtils;
import com.ebay.cloud.reparo.workflow.entity.MapEntity;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.eskernel.util.StringUtil;
import com.fasterxml.jackson.databind.JsonNode;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

/**
 * Asset remediation
 */
@SwaggerDefinition(tags = @Tag(name = "Remediate",
        description = "Remediation actions on assets: power on/off/cycle/reset, PXE/BIOS boot, reboots (single, bulk, scheduled), maintenance mode, fix-asset workflows, compute deletion and vendor RMA."))
@Api(value = "/remediate", tags = "Remediate")
@Path ("/remediate")
public class Remediate {

	private static final class Timers {   
        public static final RollingTimer
            API = RollingTimer.getTimer("Zabbix.Requests", "All Zabbix requests");
    }

    /**
     * Mark the asset as healthy.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to change
     * @param bypassDiagnostics   Optional bypass of diagnostic tests
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param assetStatus Optional query parameter: assetStatus
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("healthy/{rackid}/{assetid}")
    @Produces("application/json")
    public Response markhealthy(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @DefaultValue("false") @QueryParam("bypassDiagnostics") boolean bypassDiagnostics,
        @QueryParam("assetStatus") final String assetStatus,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("healthy", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (LifeCycleManager.getInstance().isManaged(id)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("This asset is under life cycle management and a full validation process is needed to be marked as healthy. Please use healthyasset api instead.");
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r) && 
                    IaasManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id, 
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                Assets.assetExtensions(r.getSource(), asset);
                if ("Healthy".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Asset is already Healthy");
                    return r.finish(output, callback, "/dashboard/asset.jsp");
                }
                String assetTag = asset.get("tag");
                String fqdn = null;
                String ipaddress = null;
                String serverType = null;
                boolean hasCapacity = false;
                
                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
                    StateServer.SOURCE.DEFAULT);
                Entity nodeServer = noderesult.getFirst();
                if (nodeServer != null) {
                    fqdn = nodeServer.get(StateConstants.FQDN);
                    ipaddress = nodeServer.get(StateConstants.IPADDRESS);
                    serverType = nodeServer.get(StateConstants.TYPE);
                    Validate.isTrue(!StringUtils.isBlank(fqdn),
                    	String.format("Node Server for asset '%s' doesn't have a FQDN", id));
                    Assets.fqdnExtensions(r.getSource(), nodeServer);
                    if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer)) {
                        List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), 
                                StateServer.SOURCE.DEFAULT).getResult();
                        if (virtualMachines != null && virtualMachines.size() <= 4) {
                            hasCapacity = true;
                        }
                    }
                }
                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
                JobsManager.getInstance().markHealthy(r, id, rackid, fqdn, 
                    asset.get(StateConstants.CLASS_OF_SERVICE), assetTag, 
                    ipaddress, asset.get(StateConstants.RESERVED_RESOURCE),
                    asset.get(StateConstants.ACCOUNT_LABEL),
                    asset.get(StateConstants.ACCOUNT_ODB_ID), 
                    bypassDiagnostics, availabilityZone, hasCapacity, serverType, asset.get(StateConstants.SKU), 
                    asset.get(StateConstants.COMPUTETYPE),
                    asset.get(StateConstants.MODEL), assetStatus);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset health status change failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }

    /**
     * Mark the fqdn to Maintenance and update the health, healthstatus
     * and adminstatus of the node server as directed.  The fqdn must be in a stratus
     * managed rack.
     *
     * @param id  The identifier of the asset: ASSETID, FQDN or IP address of the server.
     * @param faultcode  Indicate the fault code associated with the asset: DISKFULL, HARDWARE, IAAS, POWEROFF, IPMI, LOM, MINIOS, NETDB, ODB, PAAS, PING, RAID, STRATUSMODEL, STRATUSERROR, VCENTER
     * @param faultdesc  Update the health status of the asset to indicate the fault issue
     * @param adminstatus  Change the adminstatus of the node server: SACHECK, NORMAL, BRCHECK (optional)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("maintenance/{id}")
    @Produces("application/json")
    public Response maintenanceID(
        @PathParam("id") final String id,
        @FormParam("faultcode") String faultcode,
        @FormParam("faultdesc") String faultdesc,
        @FormParam("adminstatus") String adminstatus,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("maintenanceFQDN", id, uriInfo, headers, request);
        r.setLabel(id);

        try {
            Validate.notEmpty(id, "The id may not be empty");

            String rackid = null;
            String assetid = null;
            EntityResult sresult = IndexManager.getInstance().find(r.getSource(), id, 5, false);
            if (sresult != null && sresult.getResult() != null) {
                for (Entity s : sresult.getResult()) {
                    if (IndexManager.SERVER.equals(s.getType()) ||
                        IndexManager.VM.equals(s.getType())) {
                        assetid = s.get(StateConstants.ASSETID);
                        rackid = s.get(StateConstants.RACKID);
                        break;
                    }
                }
            }

            if (StringUtils.isBlank(rackid) || StringUtils.isBlank(assetid)) {
                r.getStatus().setStatusCode(PaasStatus.NOTSTRATUS);
                r.getStatus().setMessage("Asset not found for " + id +
                    " not stratus managed");
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
            return maintenance(rackid, assetid, faultcode, faultdesc, adminstatus,
                output, callback, headers, request, uriInfo);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset health status change failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }
    }

    /**
     * Mark the asset to Maintenance and update the health, healthstatus 
     * and adminstatus of the node server as directed.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to change
     * @param faultcode  Indicate the fault code associated with the asset: DISKFULL, HARDWARE, IAAS, POWEROFF, IPMI, LOM, MINIOS, NETDB, ODB, PAAS, PING, RAID, STRATUSMODEL, STRATUSERROR, VCENTER
     * @param faultdesc  Update the health status of the asset to indicate the fault issue
     * @param adminstatus  Change the adminstatus of the node server: SACHECK, NORMAL, BRCHECK (optional)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("maintenance/{rackid}/{assetid}")
    @Produces("application/json")
    public Response maintenance(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @FormParam("faultcode") String faultcode,
        @FormParam("faultdesc") String faultdesc,
        @FormParam("adminstatus") String adminstatus,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("maintenance", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid) || Validator.isLocation(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05 or LVS01-01-400-1605)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            Validate.notEmpty(faultcode, "Faultcode may not be empty");
            Validate.notEmpty(faultdesc, "Fault description may not be empty");
            Validate.isTrue(FaultReport.isFault(faultcode), 
                "The faultcode is not a valid value: " + 
                StringUtils.join(FaultReport.FAULT.values(), ", "));
            Validate.isTrue(StringUtils.isBlank(adminstatus) || StateServerUtil.isAdminstatus(adminstatus), 
                "The adminstatus is not a valid value: " + 
                StringUtils.join(StateServerUtil.ADMINSTATUS.values(), ", "));

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            String rid = Validator.isLocation(rackid) ? Validator.getRack(rackid) : rackid;

            if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r)) {

                EntityResult rackresult = StateServer.getInstance().rack(rid, false,
                    StateServer.SOURCE.DEFAULT);
                Validate.isTrue((rackresult.getTotalNum() == 1),
                    String.format("Rack '%s' doesn't exist in CMS", rid));
                Entity rack = rackresult.getSingle();

                // Fail for non-stratus managed racks per tools group.
                if (!Validator.isStratusRack(rack.get(StateConstants.OWNER))) {
                    r.getStatus().setStatusCode(PaasStatus.NOTSTRATUS);
                    r.getStatus().setMessage("Asset is not in a Stratus rack " + id);
                    return r.finish(output, callback, "/dashboard/index.jsp");
                }

                LOG.DEBUG(this, "Rack owner for " + rid + "/" + id + " is " + 
                    rack.get(StateConstants.OWNER));

                EntityResult result = StateServer.getInstance().asset(rid, id, 
                    StateServer.SOURCE.DEFAULT);
                
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();

                // Don't open ticket if we are ignoring this fault description
                if (isIgnoreFault("all", asset.get(StateConstants.RESERVED_RESOURCE), 
                    faultdesc, r.getUser())) { 
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Specific fault is suppressed by Reparo administrator.");
                    return r.finish(output, callback, "/dashboard/asset.jsp");
                }

                if ("Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Asset is already in Maintenance");
                    return r.finish(output, callback, "/dashboard/asset.jsp");
                }

                // Don't open duplicate FAN issues
                if (faultdesc.indexOf("FAN") > 0) {
                    if (StateSearch.hasChassisHealth(r.getSource(), rid, asset, "FAN")) {
                        r.getStatus().setStatusCode(PaasStatus.ERROR);
                        r.getStatus().setMessage("FAN fault already registered on chassis");
                        return r.finish(output, callback, "/dashboard/asset.jsp");
                    }

                    LOG.DEBUG(this, 
                        "No existing chassis FAN issue found, open this request.");
                }

                LOG.DEBUG(this, "Health status of asset " + id + " is " + 
                    asset.get(StateConstants.HEALTHSTATUS));
                String fqdn = null;
                String ipaddress = null;
                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
                    StateServer.SOURCE.DEFAULT);
                Entity nodeServer = noderesult.getFirst();
                if (nodeServer != null) {
                    fqdn = nodeServer.get("fqdn");
                    ipaddress = nodeServer.get("ipaddress");
                    Validate.isTrue(!StringUtils.isBlank(fqdn),
                        String.format("Node Server for asset '%s' doesn't have a FQDN", id));
                    
                    /*//If the compute is cassini and admin status is Normal, open ticket to Search Ops team
                    if (StateConstants.COMPUTETYPE_CASSINI.equals(nodeServer.get(StateConstants.COMPUTETYPE)) && 
                            "RR-Cassini".equalsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE)) && 
                            "NORMAL".equalsIgnoreCase(nodeServer.get(StateConstants.ADMINSTATUS))) {
                        String title = String.format("Asset has the following fault: %s. But the server is NORMAL.", faultdesc); 
                        TraceService traceService = TraceService.getService();
                        String ticketId = traceService.createSASRV(rackid, asset.getName(), null, ipaddress, 
                                asset.get(StateConstants.CLASS_OF_SERVICE), null, title, title, TraceService.SEARCH_TYPE,
                                TraceService.SEARCH_SUBTYPE, TraceService.SEARCH_APP, null, 
                                r.getUser(), null, null);
                        r.getStatus().setStatusCode(PaasStatus.OK);
                        r.getStatus().setMessage(String.format("Cassini Server is in NORMAL state. Opening ticket %s to Search Ops.", ticketId));
                        return r.finish(output, callback, "/dashboard/asset.jsp");
                    }*/

                    // Don't open ticket if we are ignoring the fault for this compute type.
                    // For example, on ESX we ignore degraded disks and fan issues
                    if (isIgnoreFault(nodeServer.get(StateConstants.COMPUTETYPE), null,
                        faultdesc, r.getUser())) { 
                        r.getStatus().setStatusCode(PaasStatus.ERROR);
                        r.getStatus().setMessage("Fault suppressed for this compute type by Reparo administrator.");
                        return r.finish(output, callback, "/dashboard/asset.jsp");
                    }
                }

                JSONObject health = new JSONObject();
                health.put("errorCode", 99999);
                health.put("exceptionDesc", faultdesc);
                health.put("faultCode", faultcode);
                health.put("owner", r.getUser());
                
                //check for compute type
                if (DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,id)) {
                	String serverType = nodeServer.get("type");
                	/*
                	JobsManager.getInstance().disableC3Hypervisor(r, id, rackid, asset.get(StateConstants.CLASS_OF_SERVICE), 
                			id, fqdn, ipaddress, serverType, faultdesc, null, PaasContext.getProperty("phantom.offboard.true"), true);
                	*/
                } else {
                	JobsManager.getInstance().markMaintenance(r, id, rid, fqdn, 
                			asset.get(StateConstants.CLASS_OF_SERVICE), ipaddress, 
                			adminstatus, health.toString());
                }
                if ((r.getStatus().getStatusCode() == PaasStatus.OK) &&
	                !Validator.isStratusRack(rack.get(StateConstants.OWNER))) {
                    LOG.DEBUG(this, "Move to maintenance called on non-Stratus rack: " + 
                        rid + " / " + id);
                    r.getStatus().setStatusCode(PaasStatus.ACCEPTED);
                } else if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage(r.getStatus().getMessage());
                    return r.finish(output, callback, "/dashboard/asset.jsp");
                }
                r.setResult(result);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset health status change failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }

    /**
     * Change the asset and node server state as directed.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to reboot
     * @param healthstatus  Change the healthstatus of the asset: Healthy, Maintenance (optional)
     * @param adminstatus  Change the adminstatus of the node server: SACHECK, NORMAL, BRCHECK (optional)
     * @param assetstatus  Change the assetstatus of the node server: live, prep, sunset (optional)
     * @param vmsacheck  Move all VMs to SACHECK: true|false (optional)
     * @param reason  The reason for the state change.
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("status/{rackid}/{assetid}")
    @Produces("application/json")
    public Response status(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @FormParam("healthstatus") String healthstatus,
        @FormParam("adminstatus") String adminstatus,
        @FormParam("assetstatus") String assetstatus,
        @FormParam("vmsacheck") String vmsacheck,
        @FormParam("reason") String reason,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("status", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            Validate.notEmpty(reason, "Change reason may not be empty");
            Validate.isTrue(StringUtils.isBlank(healthstatus) || StateServerUtil.isHealthstatus(healthstatus), 
                "The healthstatus is not a valid value: " + 
                StringUtils.join(StateServerUtil.HEALTHSTATUS.values(), ", "));
            Validate.isTrue(StringUtils.isBlank(adminstatus) || StateServerUtil.isAdminstatus(adminstatus), 
                "The adminstatus is not a valid value: " + 
                StringUtils.join(StateServerUtil.ADMINSTATUS.values(), ", "));
            Validate.isTrue(StringUtils.isBlank(assetstatus) || StateServerUtil.isAssetstatus(assetstatus), 
                "The assetstatus is not a valid value: " + 
                StringUtils.join(StateServerUtil.ASSETSTATUS.values(), ", "));

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r)) {

                Assets.loadAsset(r, rackid.trim(), id.trim(), true, true, false);

                EntityResult result = r.getResult();
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                String fqdn = null;
                String ipaddress = null;
                if (asset.hasSingleChild("phy_server")) {
                    Entity nodeServer = asset.getSingleChild("phy_server");
                    fqdn = nodeServer.get("fqdn");
                    ipaddress = nodeServer.get("ipaddress");
                    if(StringUtils.isBlank(fqdn)) {
                    	fqdn = ipaddress;
                    }
                    Validate.isTrue(!StringUtils.isBlank(fqdn),
                        String.format("Node Server for asset '%s' doesn't have a FQDN", id));
                }

                JobsManager.getInstance().changeStatus(r, id, rackid, fqdn, 
                    asset.get(StateConstants.CLASS_OF_SERVICE), ipaddress, 
                    healthstatus, adminstatus, assetstatus, 
                    ServletUtils.parseBoolean(vmsacheck), 
                    "Manual user change. " + reason);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset status change failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }

    /**
     * Reboot a server.
     *
     * @param id  The identifier of the asset: ASSETID, FQDN or IP address of the server.
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("reboot/{id}")
    @Produces("application/json")
    public Response reboot(
        @PathParam("id") final String id,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("reboot", id, uriInfo, headers, request);
        r.setLabel(id);
        try {
            Validate.notEmpty(id, "The id may not be empty.");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            String rackid = null;
            String assetid = null;
            EntityResult sresult = IndexManager.getInstance().find(r.getSource(), id, 5, true);
            if (sresult != null && sresult.getResult() != null) {
                for (Entity s : sresult.getResult()) {
                    if (s.contains(StateConstants.ASSETID) &&
                        s.contains(StateConstants.RACKID)) {
                        assetid = s.get(StateConstants.ASSETID);
                        rackid = s.get(StateConstants.RACKID);
                        break;
                    }
                }
            }

            if (StringUtils.isBlank(rackid) || StringUtils.isBlank(assetid)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Asset not found for " + id);
            } else {
                reboot(r, rackid, assetid, null, false, false);
                if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                    return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset reboot failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }

    /**
     * Reboot an asset.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to reboot
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("reboot/{rackid}/{assetid}")
    @Produces("application/json")
    public Response rebootAsset(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("rebootAsset", id, uriInfo, headers, request);

        try {
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            reboot(r, rackid, id, null, false, false);
            if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset reboot failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
//    /**
//     * Patch a HV
//     *
//     * @param rackid  The rackid to which the asset resides
//     * @param id  The assetid identifies the asset to reset
//     * @param output   Optional output type: json (default) | html
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("/patchhv/{rackid}/{assetid}/")
//    @Produces("application/json")
//    public Response patchC3HV(
//            @PathParam("rackid") final String rackid,
//            @PathParam("assetid") final String id,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo
//    ) {
//        EntityResponse r = new EntityResponse("patchv3hv", id, uriInfo, headers, request);
//        r.setLabel(id);
//        r.setParent(rackid);
//        try {
//            Validate.notEmpty(rackid, "rackid may not be empty");
//            Validate.notEmpty(id, "assetid may not be empty");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
//            if (!r.hasPermission(request, true)) {
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//
//            if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {
//
//                EntityResult result = StateServer.getInstance().asset(rackid, id,
//                    StateServer.SOURCE.DEFAULT);
//                r.setResult(result);
//                Validate.isTrue((result.getTotalNum() == 1),
//                        String.format("Asset '%s' doesn't exist in CMS", id));
//                Entity asset = result.getSingle();
//                EntityResult nodeserver = StateServer.getInstance().nodeServerLogicalOnAsset(id, SOURCE.DEFAULT);
//                if (nodeserver != null && nodeserver.getTotalNum() == 1) {
//                	String computeip = nodeserver.getSingle().get("ipaddress");
//                	String fqdn = nodeserver.getSingle().get("fqdn");
//                	JobsManager.getInstance().patchC3Hypervisor(r, id, rackid,
//                			computeip, fqdn, asset.get(StateConstants.CLASS_OF_SERVICE));
//                }
//                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
//            }
//
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/asset.jsp", e);
//        }
//
//        return r.finish(output, callback, "/dashboard/asset.jsp");
//    }
    
    /**
     * BM maintenance job
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to reset
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/bmmaintenance/{rackid}/{assetid}/")
    @Produces("application/json")
    public Response bmMaintenance(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
	) {
		EntityResponse r = new EntityResponse("bmMaintenance", id, uriInfo, headers, request);
		r.setLabel(id);
		r.setParent(rackid);
		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(id, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
			if (!r.hasPermission(request, true)) {
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {
				EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
				r.setResult(result);
				Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
				Entity asset = result.getSingle();
				String computeip = null;
				String fqdn = null;
				EntityResult nodeserver = StateServer.getInstance().nodeServerLogicalOnAsset(id, SOURCE.DEFAULT);
				if (nodeserver != null && nodeserver.getTotalNum() == 1) {
					computeip = nodeserver.getSingle().get("ipaddress");
					fqdn = nodeserver.getSingle().get("fqdn");
				}
				String type = null;
				String az = null;
				String rr = null;
				Entity node = MafDao.getNodeDetails(id);
				Entity maintType = MafDao.getMaintenanceType(id);
				String maintId = maintType.get("maint_id");
				if (node != null) {
					type = node.get("type");
					az = node.get("az");
					rr = node.get("rr");
				}
				Entity tc = MafDao.getTasks(maintId);
				String tasks = tc.get("tasks");
				String cmnd = tc.get("command");

				if (StringUtils.isBlank(cmnd)) {
					cmnd = maintType.get("cmnd");
				}

				JobsManager.getInstance().BMMaintenanceJob(r, id, rackid, computeip, fqdn, type,
						maintId, tasks, cmnd, az, rr, null, asset.get(StateConstants.CLASS_OF_SERVICE));
				return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/asset.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/asset.jsp");
	}
    
    /**
     * Upload bulk of reboot schedule
     *
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @SuppressWarnings("unchecked")
    /**
     * Bulk schedule reboot
     *
     * @param validate Optional query parameter: validate
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
	@POST
    @Path("bulk_schedule_reboot")
    @Produces("application/json")
    public Response bulkScheduleReboot(
            @QueryParam("validate") String validate,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("bulk_schedule_reboot", "bulk_schedule_reboot", uriInfo, headers, request);
        if (ServletFileUpload.isMultipartContent(request)) {
            try {
                List <FileItem> multiparts = new ServletFileUpload(
                        new DiskFileItemFactory()).parseRequest(request);
                boolean isValidate = "true".equals(validate);

                if (!multiparts.isEmpty()) {
                    FileItem item = multiparts.get(0);
                    String content = item.getString();
                    if (!StringUtils.isBlank(content)) {
                        String[] lines = content.split("\n");
                        StringBuffer hvnamesSB = new StringBuffer();
                        StringBuffer timeSB = new StringBuffer();
                        for (int i = 0; i < lines.length; i++) {
                            String line = lines[i];
                            line = line.trim();
                            if (!line.endsWith(",")) {
                                String[] items = line.split(",");
                                if (items.length != 2) {
                                    LOG.ERROR(this, "Invalid schedule for " + line);
                                    if (isValidate) {
                                        r.getStatus().setStatusCode(PaasStatus.ERROR);
                                        r.getStatus().setMessage("Invalid schedule for line " + (i + 1));
                                        return r.finish(output, callback, "/dashboard/index.jsp");
                                    }
                                    else {
                                        continue;
                                    }
                                }
                                Date date = RebootInfo.parseScheduledTime(items[1]);
                                if (date == null) {
                                    LOG.ERROR(this, "Invalid date for " + items[1]);
                                    if (isValidate) {
                                        r.getStatus().setStatusCode(PaasStatus.ERROR);
                                        r.getStatus().setMessage("Invalid date for line " + (i + 1));
                                        return r.finish(output, callback, "/dashboard/index.jsp");
                                    }
                                    else {
                                        continue;
                                    }
                                }
                                hvnamesSB.append(items[0]);
                                timeSB.append(items[1]);
                            }
                            else {
                                String[] items = line.split(",");
                                if (items.length != 1) {
                                    LOG.ERROR(this, "Invalid schedule for " + line);
                                    if (isValidate) {
                                        r.getStatus().setStatusCode(PaasStatus.ERROR);
                                        r.getStatus().setMessage("Invalid schedule for line " + (i + 1));
                                        return r.finish(output, callback, "/dashboard/index.jsp");
                                    }
                                    else {
                                        continue;
                                    }
                                }
                                hvnamesSB.append(items[0]);
                                timeSB.append("");
                            }

                            if (i != lines.length - 1) {
                                hvnamesSB.append(",");
                                timeSB.append(",");
                            }
                        }

                        if (!isValidate) {
                            scheduleRebootHV(hvnamesSB.toString(), timeSB.toString(), "", output, callback, headers, request, uriInfo);
                        }
                        else {
                            r.getStatus().setStatusCode(PaasStatus.OK);
                            return r.finish(output, callback, "/dashboard/index.jsp");
                        }
                    }
                }

                LOG.INFO(this, "bulk schedule uploaded sucessfully");
            } catch (Exception ex) {
                LOG.INFO(this, "bulk schedule upload failed due to - " + ex.getMessage());
            }

        } else {
            LOG.DEBUG(this, "This servlet only handles file upload request");
        }

        return r.redirectSeeOther("/search/rebootable_hvs/*");
    }

    /**
     * Schedule to reboot a hypervisor.
     *
     * @param hvnames   The name of the hypervisors
     * @param time     The time of the scheduled reboot
     * @param output   Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param jobs Form parameter: jobs
     * @return the json status object
     * @response.representation.200.mediaType application/json
     */
    @POST
    @Path("schedule_reboot_hv")
    @Produces("application/json")
    public Response scheduleRebootHV(
            @FormParam("hvnames") final String hvnames,
            @FormParam("time") String time,
            @FormParam("jobs") String jobs,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        Validate.notEmpty(hvnames, "HV name should not be empty");

        EntityResponse r = new EntityResponse("scheduleRebootHV", hvnames, uriInfo, headers, request);

        try {
            String loginUser = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
            if (StringUtils.isBlank(loginUser)) {
                r.getStatus().setStatusCode(PaasStatus.NOTFOUND);
                r.getStatus().setMessage("You need to login.");
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            boolean isAdmin = "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN));

            List<String> fqdns = new ArrayList<String>();
            for (String fqdn : hvnames.split(",")) {
                fqdns.add(fqdn);
            }

            if (time.endsWith(",")) {
                time = time + " ";
            }
            String[] timeArray = time.split(",");
            if (timeArray.length != fqdns.size()) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The size of scheduled hvnames and time do not match");
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            String[] jobsArray;
            if (StringUtils.isBlank(jobs)) //allow jobs to be empty
            	jobsArray = new String[fqdns.size()];
            else{
	            if (jobs.endsWith(",")) {
	            	jobs = jobs + " ";
	            }
	            jobsArray = jobs.split(",");
	            if (jobsArray.length != fqdns.size()) {
	                r.getStatus().setStatusCode(PaasStatus.ERROR);
	                r.getStatus().setMessage("The size of scheduled hvnames and time do not match");
	                return r.finish(output, callback, "/dashboard/index.jsp");
	            }
            }

            Map<String, String> timeMap = new HashMap<String, String>();
            for(int i = 0; i < timeArray.length; i++) {
                String fqdn = fqdns.get(i);
                String t = timeArray[i];
                timeMap.put(fqdn, t);
            }

            Map<String, String> jobMap = new HashMap<String, String>();
            for(int i = 0; i < jobsArray.length; i++) {
                String fqdn = fqdns.get(i);
                String t = jobsArray[i];
                jobMap.put(fqdn, t);
            }

            boolean canBoot = RebootSelfServiceManager.getInstance().isUserAllowedForReboot(r, loginUser, isAdmin,
                    fqdns);

            if (!canBoot) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The user " + loginUser + " has no permission to the given server(s).");
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            EntityResult all = RebootSelfServiceManager.getInstance().getRebootableServers(r);

            if (all == null || all.getResult() == null || all.getResult().size() == 0) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            EntityResult result = RebootSelfServiceManager.filterHVbyFQDN(all, fqdns);
            List<Entity> entities = result.getResult();
            if (entities.isEmpty()) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Cannot find server to be rebooted.");
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            List<String> jobIdList = new ArrayList<String>();
            List<String> jobStatusList = new ArrayList<String>();
            Map<String,JobStatusDetails> recentJobList = findRestartServerJob(fqdns);
            for (Entity en : entities) {
            	try{
	                String assetid = en.get(StateConstants.ASSETID);
	                String rackid = en.get(StateConstants.RACKID);
	                String hvname = en.get(StateConstants.HOSTNAME);

	                String t = timeMap.get(hvname);
	                boolean removeSchedule = false;
	                if (t == null || "".equals(t.trim())) {
	                    removeSchedule = true;
	                }

	                String jobId = jobMap.get(hvname);

	                if(StringUtils.isBlank(jobId)){
	                	JobStatusDetails detail = recentJobList.get(hvname);
	                	if (detail == null)
	                		jobId = null;
	                	else
	                		jobId = detail.getId().toString();
	                }

	                else{
	                	JobStatusDetails status = SchedulerManager.getInstance().getJobStatus(JobId.createFromString(jobId));
	                	if (status == null) //make sure the job is valid
	                		jobId = null;
	                }

	                Date scheduledTime = RebootInfo.parseScheduledTime(t);
	                EntityResponse subResponse = new EntityResponse("scheduleReboot", assetid, uriInfo, headers, request);
	                subResponse.getStatus().setStatusCode(PaasStatus.ERROR);
	                if (jobId == null) {
	                    if (!removeSchedule) {
	                        //START JOB
	                    	reboot(subResponse, rackid, assetid, scheduledTime, true, true);
	//                        JobsManager.getInstance().cleanupDisk(subResponse, hvname, "test", "/dumb", "90", "phx", scheduledTime);
	                        if (PaasStatus.OK == subResponse.getStatus().getStatusCode()){
		                    	LOG.INFO(this, "Scheduled reboot HV for " + hvname + "/" + rackid + "/" + assetid + " at " + t);

		                        jobId = subResponse.getId();

		                        JobId jId = JobId.createFromString(jobId);
		                        JobStatusDetails status = SchedulerManager.getInstance().getJobStatus(jId);
		                        jobStatusList.add(status.getStatus().name());

		                        jobIdList.add(jobId);
	                        }
	                        else{
	                        	LOG.WARN(this, String.format("failed to schedule HV %s due to %s",
	                        			hvname, subResponse.getStatus().getMessage()));
	                        	throw new Exception(subResponse.getStatus().getMessage());
	                        }
	                    }
	                    else {
	                        //DO NOT DO ANYTHING
	                    }
	                }
	                else {
                        JobId jId = null;
                        try {
                        	jId = JobId.createFromString(jobId);

                        }catch(Exception e){
                        	LOG.WARN(this, String.format("failed to operate on reboot for HV %s due to specified JobId is wrong: " + jobId));
                        	throw e;
                        }

                        if(jId != null){
	                    	if (!removeSchedule) {
		                        //UPDATE JOB
		                        SchedulerManager.getInstance().rescheduleJob(jId, scheduledTime);
	                    	}
		                    else {
		                        //REMOVE JOB
		                        SchedulerManager.getInstance().cancelJob(jId, true);
		                    }
	                    	subResponse.getStatus().setStatusCode(PaasStatus.OK);
	                        JobStatusDetails status = SchedulerManager.getInstance().getJobStatus(jId);
	                        jobStatusList.add(status.getStatus().name());

	                        jobIdList.add(jobId);
                        }
                        else{
                        	LOG.WARN(this, String.format("failed to operate on reboot for HV %s due to specified JobId is wrong: " + jobId));
                        	throw new Exception("Wrong jobId: " + jobId);
                        }
	                }

	                if (subResponse.getStatus().getStatusCode() != PaasStatus.OK) {
	                    r.getStatus().setStatusCode(subResponse.getStatus().getStatusCode());
	                }
            	}
	            catch(Exception e){
	            	LOG.ERROR(this, e, "Encountered error in scheduling: " + en.get(StateConstants.HOSTNAME));
	            	jobIdList.add("");
                	jobStatusList.add("Schedule Failed");
	            	//continue with next if failed
	            }
            }

            StringBuffer sb = new StringBuffer();
            for(int i = 0; i < jobIdList.size(); i++) {
                sb.append(jobIdList.get(i));
                if (i != jobIdList.size() - 1) {
                    sb.append(";");
                }
            }
            result.setMetadata("job_id", sb.toString());

            sb = new StringBuffer();
            for(int i = 0; i < jobStatusList.size(); i++) {
                sb.append(jobStatusList.get(i));
                if (i != jobStatusList.size() - 1) {
                    sb.append(";");
                }
            }
            result.setMetadata("job_status", sb.toString());

            r.getStatus().setStatusCode(PaasStatus.OK);
            r.setResult(result);
            return r.finish(output, callback, "/dashboard/index.jsp");
        } catch (Exception e) {
            LOG.ERROR(this, e, "Schedule reboot HV failure: " + uriInfo.getPath());
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.getStatus().setMessage("Schedule reboot HV failed");
            return r.finish(output, callback, "/dashboard/index.jsp", e);
        }
    }

    private Map<String, JobStatusDetails> findRestartServerJob(List<String> hvnames) {
        Map<String, JobStatusDetails> details = RebootInfo.getRestartServerJobInfo(hvnames);
        if (details == null) {
            return null;
        } else {
            return details;
        }
    }

	/***
	 * The only thing that differs from the standard rebootAsset is the
	 * permission check
	 *
     * @param servers
	 * @param output
	 * @param callback
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @return
	 */
	@POST
	@Path("selfreboot")
	@Produces("application/json")
	public Response selfRebootAsset(
			@FormParam("fqdns") final String servers,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		Validate.notEmpty(servers, "fqdns may not be empty");

		EntityResponse r = new EntityResponse("selfreboot", servers, uriInfo, headers, request);

		try {
			String loginUser = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
			if (StringUtils.isBlank(loginUser)) {
				r.getStatus().setStatusCode(PaasStatus.NOTFOUND);
				r.getStatus().setMessage("You need to login.");
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			boolean isAdmin = "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN));

			List<String> fqdns = new ArrayList<String>();
			for (String s : StringUtils.split(servers, ",")) {
				fqdns.add(s.trim());
			}

			if (fqdns.size() > RebootSelfServiceManager.getInstance().getBatchMax() ){
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(String.format("You can only boot %d servers at most for 1 time",
						RebootSelfServiceManager.getInstance().getBatchMax()));
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			boolean canBoot = RebootSelfServiceManager.getInstance().isUserAllowedForReboot(r, loginUser, isAdmin,
					fqdns);

			if (!canBoot) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("The user " + loginUser + " has no permission to the given server(s).");
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			EntityResult all = RebootSelfServiceManager.getInstance().getRebootableServers(r);

			if (all == null || all.getResult() == null || all.getResult().size() == 0) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("The search index is currently offline.");
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			EntityResult result = RebootSelfServiceManager.filterHVbyFQDN(all, fqdns);

			for (Entity en : result.getResult()) {
				String assetid = en.get(StateConstants.ASSETID);
				String rackid = en.get(StateConstants.RACKID);
				EntityResponse subresponse = new EntityResponse("selfreboot", assetid, uriInfo, headers, request);
				r.getStatus().setStatusCode(PaasStatus.OK);
				try {
					reboot(subresponse, rackid, assetid, null, true, true);
					LOG.INFO(this, "Self Reboot:" + en.getName() + "/" + rackid + "/" + assetid);

				} catch (Exception e) {
					LOG.ERROR(this, e, "Asset reboot failure: " + assetid);
				}

				if (subresponse.getStatus().getStatusCode() != PaasStatus.OK)
					r.getStatus().setStatusCode(subresponse.getStatus().getStatusCode());

			}

			if (r.getStatus().getStatusCode() == PaasStatus.OK) {
				return r.redirectSeeOther("/jobs/search/RestartServerJob");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "self reboot failure " + uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("The self reboot failed.");
			return r.finish(output, callback, "/dashboard/index.jsp");
		}

		return r.redirectSeeOther("/jobs/search/RestartServerJob");
	}


    private void reboot(final EntityResponse r, final String rackid,
                        final String assetid, Date startTime, boolean skipPingCheck, boolean notifyEnduser) throws Exception {
        r.setLabel(assetid);
        r.setParent(rackid);

        Validate.notEmpty(rackid, "rackid may not be empty");
        Validate.notEmpty(assetid, "assetid may not be empty");
        Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
        Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

        if (StateServer.getInstance().isHealthy(r) && 
            JobsManager.getInstance().isHealthy(r) && 
            IaasManager.getInstance().isHealthy(r)) {

            EntityResult result = StateServer.getInstance().asset(rackid, assetid, 
                StateServer.SOURCE.DEFAULT);
            r.setResult(result);
            Validate.isTrue((result.getTotalNum() == 1),
                String.format("Asset '%s' doesn't exist in CMS", assetid));
            Entity asset = result.getSingle();
            EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
                StateServer.SOURCE.DEFAULT);
            Validate.isTrue((noderesult.getTotalNum() == 1),
                String.format("Asset '%s' doesn't have a node server", assetid));
            Entity nodeServer = noderesult.getSingle();
            String fqdn = nodeServer.get("fqdn");
            Validate.isTrue(!StringUtils.isBlank(fqdn),
                String.format("Node Server for asset '%s' doesn't have a FQDN", assetid));
            BMC bmc = new BMC(rackid, assetid,
                asset.get(StateConstants.MANUFACTURER), 
                asset.get(StateConstants.MAC),
                asset.get(StateConstants.ETHMAC),
                null,
                asset.get(StateConstants.BMC_IPADDRESS),
                null);
            JobsManager.getInstance().rebootAsset(r, assetid, rackid, 
                nodeServer.getName(), fqdn, 
                StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer),
                asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER), 
                bmc.getLOMIP(), asset.get(StateConstants.CLASS_OF_SERVICE), startTime, skipPingCheck, notifyEnduser);
            r.getStatus().setStatusCode(PaasStatus.OK);
        }
    }

    
    /**
     * Reset an asset.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to reboot
     * @param bypasscompute Other than Stratus servers, use this attribute to skip testing create and delete test compute.
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/reset/{rackid}/{assetid}")
    @Produces("application/json")
    public Response reset(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("bypasscompute")  @DefaultValue("false") final boolean bypasscompute,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("reset", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r) &&
                    IaasManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id,
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                String assetTag = asset.get("tag");
                Validate.isTrue(!StringUtils.isBlank(assetTag),
                        String.format("Asset '%s' doesn't have a tag", id));
                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
                    StateServer.SOURCE.DEFAULT);
                String phy_ip = null;
                Entity nodeServer = noderesult.getFirst();
                if (nodeServer != null) {
                    phy_ip = nodeServer.get("ipaddress");
                }
                JobsManager.getInstance().resetAsset(r, id, rackid, assetTag, r.getUser(),
                    asset.get(StateConstants.CLASS_OF_SERVICE),
                    phy_ip, asset.get(StateConstants.MAC),
                    asset.get(StateConstants.MANUFACTURER),
                    asset.get(StateConstants.BMC_IPADDRESS),
                    asset.get(StateConstants.SERIAL),
                    asset.get(StateConstants.RESERVED_RESOURCE),
                    asset.get(StateConstants.ACCOUNT_LABEL),
                    asset.get(StateConstants.ACCOUNT_ODB_ID),
                    asset.get(StateConstants.SKU));
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }

    /**
     * Powercycle an asset.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to powercycle
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/powercycle/{rackid}/{assetid}")
    @Produces("application/json")
    public Response powercycle(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("powercycle", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {

            LOG.INFO(this, "Powercycling Asset:" + id);
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id, 
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
                    StateServer.SOURCE.DEFAULT);
                String fqdn = "";
                String ipaddress = "";
                Entity nodeServer = noderesult.getFirst();
                if (nodeServer != null) {
                    fqdn = nodeServer.get("fqdn");
                    ipaddress = nodeServer.get("ipaddress");
                    Validate.isTrue(!StringUtils.isBlank(fqdn),
                        String.format("Node Server for asset '%s' doesn't have a FQDN", id));
                }
                BMC bmc = new BMC(rackid, id,
                    asset.get(StateConstants.MANUFACTURER), 
                    asset.get(StateConstants.MAC),
                    asset.get(StateConstants.ETHMAC),
                    null,
                    asset.get(StateConstants.BMC_IPADDRESS),
                    null);
                JobsManager.getInstance().powercycleAsset(r, id, 
                    rackid, asset.get(StateConstants.MAC), 
                    asset.get(StateConstants.MANUFACTURER), bmc.getLOMIP(), 
                    asset.get(StateConstants.CLASS_OF_SERVICE), fqdn, ipaddress, null, true, true);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
    
//    /**
//     * run ipmi command on an asset.
//     *
//     * @param rackid  The rackid to which the asset resides
//     * @param id  The assetid identifies the asset to poweroff
//     * @param output   Optional output type: json (default) | html
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @POST
//    @Path("/executeipmi/{rackid}/{assetid}")
//    @Produces("application/json")
//    public Response poweroff(
//            @PathParam("rackid") final String rackid,
//            @PathParam("assetid") final String id,
//            @FormParam("command") final String command,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo
//    ) {
//        EntityResponse r = new EntityResponse("executeipmi", id, uriInfo, headers, request);
//        r.setLabel(id);
//        r.setParent(rackid);
//        try {
//
//            LOG.INFO(this, "Execute ipmi command on asset:" + id);
//            Validate.notEmpty(rackid, "rackid may not be empty");
//            Validate.notEmpty(id, "assetid may not be empty");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
//
//            if (!r.hasPermission(request, true, false)) {
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//
//            List<Entity> results = new ArrayList<Entity>();
//	        try {
//	        	EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
//	            Entity asset = result.getSingle();
//	        	BMC bmc = new BMC(rackid, id, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC),
//						asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
//	        	String serial = null;
//	        	boolean serialMissMatch = false;
//	        	String serial_num =  asset.get(StateConstants.SERIAL);
//	        	String response = bmc.exeCommonIPMICommand("fru print 0 |grep -m 1 \"Product Serial\"", 15, 2);
//				if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
//					serial = response.substring(response.indexOf(":")+1, response.length()).trim();
//					if(StringUtils.isNotBlank(serial) && !serial.equalsIgnoreCase(serial_num)){
//						serialMissMatch = true;
//					}
//				}
//				if(serialMissMatch) {
//					response = "serial number in cms ("+serial_num+") not match with ipmi result ("+serial+")";
//				}else {
//					response = bmc.exeCommonIPMICommand(command, 15, 2);
//				}
//
//
//				Entity e = new Entity("executeipmiresponse", null, null);
//				e.set("assetid", id);
//				e.set("rackid", rackid);
//				e.set("command", command);
//				e.set("response", response);
//				results.add(e);
//	        	EntityResult entityResult = new EntityResult(results);
//				r.setResult(entityResult);
//				r.getStatus().setStatusCode(PaasStatus.OK);
//	        } catch (Exception e) {
//	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//	            return r.finish(output, callback, null, e);
//	        }
//
//
//        } catch (Exception e) {
//        	LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null, e);
//        }
//
//        return r.finish(output, callback, null);
//    }
    
    
    
    /**
     * Poweroff an asset.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to poweroff
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/poweroff/{rackid}/{assetid}")
    @Produces("application/json")
    public Response poweroff(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("poweroff", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {

            LOG.INFO(this, "Poweringoff Asset:" + id);
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id, 
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                BMC bmc = new BMC(rackid, id,
                    asset.get(StateConstants.MANUFACTURER), 
                    asset.get(StateConstants.MAC),
                    asset.get(StateConstants.ETHMAC),
                    null, 
                    asset.get(StateConstants.BMC_IPADDRESS),
                    null);
                JobsManager.getInstance().poweroffAsset(r, id, rackid, asset.get(StateConstants.MAC), 
                    asset.get(StateConstants.MANUFACTURER), bmc.getLOMIP(), 
                    asset.get(StateConstants.CLASS_OF_SERVICE), true, false);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
    
    /**
     * Soft power off asset
     *
     * @param rackid Path parameter: rackid
     * @param id Path parameter: assetid
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/powersoftoff/{rackid}/{assetid}")
    @Produces("application/json")
    public Response powersoftoff(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("powersoftoff", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {

            LOG.INFO(this, "gracefully poweringoff Asset:" + id);
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id, 
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                BMC bmc = new BMC(rackid, id,
                    asset.get(StateConstants.MANUFACTURER), 
                    asset.get(StateConstants.MAC),
                    asset.get(StateConstants.ETHMAC),
                    null, 
                    asset.get(StateConstants.BMC_IPADDRESS),
                    null);
                JobsManager.getInstance().poweroffAsset(r, id, rackid, asset.get(StateConstants.MAC), 
                    asset.get(StateConstants.MANUFACTURER), bmc.getLOMIP(), 
                    asset.get(StateConstants.CLASS_OF_SERVICE), true, true);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
    /**
     * Poweron an asset.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to poweron
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/poweron/{rackid}/{assetid}")
    @Produces("application/json")
    public Response poweron(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("poweron", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {

            LOG.INFO(this, "Poweringon Asset:" + id);
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id, 
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                BMC bmc = new BMC(rackid, id,
                    asset.get(StateConstants.MANUFACTURER), 
                    asset.get(StateConstants.MAC),
                    asset.get(StateConstants.ETHMAC),
                    null, 
                    asset.get(StateConstants.BMC_IPADDRESS),
                    null);
                JobsManager.getInstance().poweronAsset(r, id, rackid, asset.get(StateConstants.MAC), 
                    asset.get(StateConstants.MANUFACTURER), bmc.getLOMIP(), 
                    asset.get(StateConstants.CLASS_OF_SERVICE));
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
    /**
     * Delete compute
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to delete compute
     * @param computeip The ip or fqdn of compute that needs to be deleted
     * @param reason   The reason for the deletion of compute
     * @param notifytenants Boolean variable to notify tenants while deleting compute
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param force Optional query parameter: false
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/deletecompute/{rackid}/{assetid}/{computeip}")
    @Produces("application/json")
    public Response deletecompute(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @PathParam("computeip") final String computeip,
            @QueryParam("reason") String reason,
            @QueryParam("notifytenants") String notifytenants,
            @DefaultValue("false") @QueryParam("force") boolean force,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("deletecompute", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {

            LOG.INFO(this, "Deleting compute:" + computeip);
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.notEmpty(computeip, "compute ip may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && 
                    JobsManager.getInstance().isHealthy(r) && 
                    IaasManager.getInstance().isHealthy(r)) {
                
                EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                Assets.assetExtensions(r.getSource(), asset);
                
                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
                String fqdn = null;
                Entity nodeServer = noderesult.getFirst();
                if (nodeServer != null) {
                    if ("Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)) &&
                        "SACHECK".equalsIgnoreCase(nodeServer.get(StateConstants.ADMINSTATUS))) {
                        force = true;
                    }

                	fqdn = nodeServer.get("fqdn");
                	Validate.isTrue(!StringUtils.isBlank(fqdn),	String.format("Node Server for asset '%s' doesn't have a FQDN", id));
                	Assets.fqdnExtensions(r.getSource(), nodeServer);
                	
                	//check if the compute is managed by PAAS
                	String envi = "";
                	String appid = "";
                	String instanceid = "";
                	boolean managedByPaas = false;
                	boolean managedByOthers = false;
                	boolean emailNotify = false;
                	EntityResult sresult = IndexManager.getInstance().find(r.getSource(), "inst:"+fqdn, 1, true);
                    if (sresult != null && sresult.getResult() != null && sresult.getTotalNum() == 1) {
                        Entity instance = sresult.getSingle();
                        if (StateConstants.MANAGEDBY_PaaS.equalsIgnoreCase(instance.get(StateConstants.MANAGEDBY))) { 
                            envi = instance.get(StateConstants.ENVIRONMENT_ID);
                            appid = URLDecoder.decode(instance.get(StateConstants.APPSERVICE), "UTF-8");
                            instanceid = URLDecoder.decode(instance.get(StateConstants.INSTANCE_ID), "UTF-8"); 
                            managedByPaas = true;
                            if (ServletUtils.parseBoolean(notifytenants)) {
                                emailNotify = true;
                            }
                        } else {
                            managedByOthers = true;
                        }     
                    }
                	JobsManager.getInstance().deletecompute(r, id, rackid, computeip, 
                            fqdn, asset.get(StateConstants.COMPUTETYPE),
                            asset.get(StateConstants.MODEL), managedByPaas, managedByOthers, 
                            envi, appid, instanceid, reason, emailNotify,
                            force, null);
                }
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
    
    /**
     * Do provisiontest for asset
     *
     * @param id Path parameter: assetid
     * @param rackid Path parameter: rackid
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/provisiontest/{rackid}/{assetid}")
    @Produces("application/json")
    public Response provisiontest(            
            @PathParam("assetid") final String id, 
            @PathParam("rackid") final String rackid, 
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("provisiontest", id, uriInfo, headers, request);
        r.setLabel(id);
        try {

            LOG.INFO(this, "provision test asset:" + id);
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && 
                    JobsManager.getInstance().isHealthy(r) && 
                    IaasManager.getInstance().isHealthy(r)) {
            	
                JobsManager.getInstance().provisiontest(r, rackid, id, null);
            
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
    
    /**
     * Create vendor RMA for asset
     *
     * @param id Path parameter: assetid
     * @param rackid Path parameter: rackid
     * @param issue Form parameter: issue
     * @param description Form parameter: description
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("/createvendorrma/{rackid}/{assetid}")
    @Produces("application/json")
    public Response createvendorrma(
            @PathParam("assetid") final String id,
            @PathParam("rackid") final String rackid,
            @FormParam("issue") final String issue,
            @FormParam("description") final String description,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("createvendorrma", id, uriInfo, headers, request);
        r.setLabel(id);
        try {

            LOG.INFO(this, "create vendor rma on asset:" + id);
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r)) {

                JobsManager.getInstance().createvendorrma(r, rackid, id, issue, description);

                return r.redirectJob(output, callback, "/dashboard/asset.jsp", false);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }

    /**
     * Unregister/PXE boot an asset with no node server
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to pxe reset
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/pxereset/{rackid}/{assetid}")
    @Produces("application/json")
    public Response pxereset(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("pxereset", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r) &&
                    IaasManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id,
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();

                EntityResult rackResult = StateServer.getInstance().rack(rackid, false, SOURCE.DEFAULT);
                Validate.isTrue((rackResult.getTotalNum() == 1),
                        String.format("Rack '%s' doesn't exist in CMS", id));
                Entity rack = rackResult.getSingle();
	            Validate.isTrue(Validator.isStratusRack(rack.get(StateConstants.OWNER)), "Unable to pxe: Asset does not belong to a Stratus rack");
                String fqdn = null;
                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
                    StateServer.SOURCE.DEFAULT);
                Entity nodeServer = noderesult.getFirst();
                if (nodeServer != null) {
                    fqdn = nodeServer.get("fqdn");
                }
                JobsManager.getInstance().pxereset(r, id, rackid,
                    asset.get(StateConstants.SERIAL),
                    asset.get(StateConstants.MAC),
                    asset.get(StateConstants.MANUFACTURER),
                    asset.get(StateConstants.BMC_IPADDRESS),
                    asset.get(StateConstants.CLASS_OF_SERVICE),
                    asset.get("tag"), asset.get(StateConstants.FAULTDOMAIN),
                    asset.get(StateConstants.RESERVED_RESOURCE),
                    asset.get(StateConstants.ACCOUNT_LABEL),
                    asset.get(StateConstants.ACCOUNT_ODB_ID),
                    fqdn, asset.get(StateConstants.SKU));
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }

    /**
     * PXE boot the asset and then reboot the node server if one exists
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to pxe boot and reboot
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/pxereboot/{rackid}/{assetid}")
    @Produces("application/json")
    public Response pxereboot(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("pxereboot", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r) &&
                    IaasManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id,
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
                    StateServer.SOURCE.DEFAULT);
                Validate.isTrue((noderesult.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't have a node server in CMS", id));
                Entity nodeServer = noderesult.getSingle();
                String fqdn = nodeServer.get("fqdn");
                Validate.isTrue(!StringUtils.isBlank(fqdn),
                        String.format("Asset '%s' doesn't have a node server (fqdn)", id));
                JobsManager.getInstance().pxereboot(r, id, rackid, asset.get(StateConstants.SERIAL),
                    asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER),
                    asset.get(StateConstants.BMC_IPADDRESS),
                    fqdn, asset.get(StateConstants.CLASS_OF_SERVICE));
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }

    /**
     * PXE boot the asset
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to pxe boot 
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/pxeboot/{rackid}/{assetid}")
    @Produces("application/json")
    public Response pxeboot(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("pxeboot", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && 
                    JobsManager.getInstance().isHealthy(r) && 
                    IaasManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id, 
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                JobsManager.getInstance().pxeboot(r, id, rackid, asset.get(StateConstants.SERIAL), 
                    asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER), 
                    asset.get(StateConstants.BMC_IPADDRESS), asset.get(StateConstants.CLASS_OF_SERVICE), false);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
    
    /**
     * Boot the asset to it's BIOS
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to pxe boot 
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/biosboot/{rackid}/{assetid}")
    @Produces("application/json")
    public Response biosboot(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("biosboot", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id, 
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                JobsManager.getInstance().biosboot(r, id, rackid, asset.get(StateConstants.SERIAL), 
                    asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER), 
                    asset.get(StateConstants.BMC_IPADDRESS), asset.get(StateConstants.CLASS_OF_SERVICE));
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
    /**
     * Reset ESX
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to reset
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("/resetesx/{rackid}/{assetid}/")
    @Produces("application/json")
    public Response resetesx(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("resetesx", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id,
                    StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                EntityResult nodeserver = StateServer.getInstance().nodeServerLogicalOnAsset(id, SOURCE.DEFAULT);
                if (nodeserver != null && nodeserver.getTotalNum() == 1) {
                	String computeip = nodeserver.getSingle().get("ipaddress");
                	JobsManager.getInstance().resetesx(r, id, rackid, computeip, asset.get(StateConstants.SERIAL),
                            asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER),
                            asset.get(StateConstants.BMC_IPADDRESS), asset.get(StateConstants.CLASS_OF_SERVICE));
                }
                r.setResult(result);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
*/
    /**
     * Test Create VM and delete VM.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to pxe boot
     * @param computehost Hostname of the ESX node server
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("/testvm/{rackid}/{assetid}/{computehost}")
    @Produces("application/json")
    public Response testvm(
            @PathParam("rackid") final String rackid,
            @PathParam("assetid") final String id,
            @PathParam("computehost") final String computehost,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        EntityResponse r = new EntityResponse("testvm", id, uriInfo, headers, request);
        r.setLabel(id);
        r.setParent(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.notEmpty(computehost, "ESX node server hostname may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r) &&
                    IaasManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id,
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
                Validate.notEmpty(availabilityZone, "availabilityZone may not be empty");
                Entity asset = result.getSingle();
                JobsManager.getInstance().testvm(r, id, rackid, computehost,
                    availabilityZone, asset.get(StateConstants.CLASS_OF_SERVICE));
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
//
//
//    /**
//     * fix asset automatic and open bf tickets if failed
//     *
//     * @param rackid  The rackid to which the asset resides
//     * @param id  The assetid identifies the asset to reboot
//     * @param faultcode  The fault code used to diagnostic and write to assetServer.health
//     * @param faultdesc  The fault description used to diagnostic and write to assetServer.health
//     * @param osprofile  The osprofile used to reimage
//     * @param imageversion  The image version used to reimage
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @POST
//    @Path("bulkfixasset")
//    @Produces("application/json")
//    public Response bulkfixasset(
//        @FormParam("AssetIDs") String AssetIDs,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//
//    	Validate.notEmpty(AssetIDs, "AssetIDs may not be empty");
//    	EntityResponse r = new EntityResponse("bulkfixasset", AssetIDs, uriInfo, headers, request);
//    	if (!r.hasPermission(request, false)) {
//            return r.finish(output, callback, "/dashboard/index.jsp");
//        }
//    	List<Entity> jobList = new ArrayList<Entity>();
//    	try{
//    		for (String assetid : AssetIDs.split("[\\s,]+")) {
//    			Entity jobEntity = new Entity(Entity.JOB_SERVICE, "fixasset", assetid);
//    			try{
//	    			assetid = assetid.trim();
//	    			Validate.isTrue(Validator.isAsset(assetid), "This is not a valid asset: " + assetid);
//	    			String rackid = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
//	    			StateUpdate.setHealthstatus(assetid,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), r.getUser(), "request by user "+r.getUser()+" in bulk fixassetjob kick off tool");
//	    			doFixAsset(r, rackid, assetid, output, callback, headers, request, uriInfo, null, null, null, null, null, null, null, null, null, null, null);
//
//	    			if (r!=null && StringUtils.isNotBlank(r.getId()) && !assetid.equalsIgnoreCase(r.getId())){
//
//	    				jobEntity.set("jobid", r.getId());
//	    				jobList.add(jobEntity);
//	    	    	}else{
//	    	    		jobEntity.set("jobid", "new job creation failed. a job is running.");
//	    				jobList.add(jobEntity);
//	    	    	}
//    			}catch(Exception e){
//    	        	LOG.ERROR(this, e, "Fix asset job failed: " + uriInfo.getPath());
//    	        	jobEntity.set("jobid", "job creation failed: "+e.getMessage());
//    				jobList.add(jobEntity);
//
//    	        }
//        	}
//    		EntityResult entityresult = new EntityResult();
//    		entityresult.setResult(jobList);
//    		r.setResult(entityresult);
//    		r.getStatus().setStatusCode(PaasStatus.OK);
//
//        }catch(Exception e){
//        	LOG.ERROR(this, e, e.getMessage());
//        	LOG.ERROR(this, e, "Could not mark maintenance and run fixassetjob on the assets entered: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/tools/createbreakfix.jsp", e);
//        }
//
//		return r.finish(output, callback, "/dashboard/tools/createbreakfix.jsp");
//
//    }
//
//
//    /**
//     * fix asset automatic and open bf tickets if failed
//     *
//     * @param rackid  The rackid to which the asset resides
//     * @param id  The assetid identifies the asset to reboot
//     * @param faultcode  The fault code used to diagnostic and write to assetServer.health
//     * @param faultdesc  The fault description used to diagnostic and write to assetServer.health
//     * @param osprofile  The osprofile used to reimage
//     * @param imageversion  The image version used to reimage
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @POST
//    @Path("fixassetbyfqdn/{fqdn}")
//    @Produces("application/json")
//    public Response fixassetbyfqdn(
//        @PathParam("fqdn") final String fqdn,
//        @QueryParam("markrepaired") String markrepaired,
//        @QueryParam("markerror") String markerror,
//        @FormParam("faultcode") String faultcode,
//        @FormParam("faultdesc") String faultdesc,
//        @FormParam("osprofile") String osprofile,
//        @FormParam("imageversion") String imageversion,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//    	String id = null;
//    	String rackid = null;
//    	Validate.notEmpty(fqdn, "FQDN or AssetID may not be empty");
//    	EntityResponse r = new EntityResponse("fixasset", fqdn, uriInfo, headers, request);
//    	if (!r.hasPermission(request, false)) {
//            return r.finish(output, callback, "/dashboard/index.jsp");
//        }
//    	EntityResult result = null;
//    	if(Validator.isAsset(fqdn)){
//    		result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ fqdn.toLowerCase(), 1, false);
//    		Validate.isTrue(result.getTotalNum() ==1,
//    				"Asset not found. " + fqdn);
//    		Entity asset = result.getFirst();
//    		rackid =  asset.get(StateConstants.RACKID);
//    		id = fqdn;
//    	}else{
//    		result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+ fqdn, 1, false);
//    		Validate.isTrue(result.getTotalNum() ==1,
//    				"NodeServer not found." + fqdn);
//    		Entity nodeserver = result.getFirst();
//    		id =  nodeserver.get(StateConstants.ASSETID);
//    		rackid =  nodeserver.get(StateConstants.RACKID);
//    	}
//
//        try{
//        	doFixAsset(r, rackid, id, output, callback, headers, request, uriInfo, markrepaired, markerror, null, faultdesc, faultcode, osprofile, imageversion, null, null, null, null);
//	    	if (r!=null && StringUtils.isNotBlank(r.getId())){
//	    		return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
//	    	}else{
//	    		return r.finish(output, callback, "/dashboard/asset.jsp");
//	    	}
//        }catch(Exception e){
//        	LOG.ERROR(this, e, "Fix asset job failed: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/asset.jsp", e);
//        }
//    }
    
    /**
     * fix asset automatic and open bf tickets if failed
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to reboot
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param markrepaired Optional query parameter: markrepaired
     * @param markerror Optional query parameter: markerror
     * @param skipresolutioncheck Optional query parameter: skipresolutioncheck
     * @param updatestatus Optional query parameter: updatestatus
     * @param fwupgradeonly Optional query parameter: fwupgradeonly
     * @param clean Optional query parameter: clean
     * @param skipmigrationcheck Optional query parameter: skipmigrationcheck
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("fixasset/{rackid}/{assetid}")
    @Produces("application/json")
    public Response fixasset(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @QueryParam("markrepaired") String markrepaired,
        @QueryParam("markerror") String markerror,
        @QueryParam("skipresolutioncheck") String skipresolutioncheck,
        @QueryParam("updatestatus") String updatestatus,
        @QueryParam("fwupgradeonly") String fwupgradeonly,
        @QueryParam("clean") String clean,
        @QueryParam("skipmigrationcheck") String skipmigrationcheck,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	EntityResponse r = new EntityResponse("fixasset", id, uriInfo, headers, request);
    	if (!r.hasPermission(request, false)) {
            return r.finish(output, callback, "/dashboard/index.jsp");
        }
        try{
        	doFixAsset(r, rackid, id, output, callback, headers, request, uriInfo, markrepaired, markerror, skipresolutioncheck, null, null, null, null, updatestatus, fwupgradeonly, clean, skipmigrationcheck);
	    	if (r!=null && StringUtils.isNotBlank(r.getId())){
	    		return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
	    	}else{
	    		return r.finish(output, callback, "/dashboard/asset.jsp");
	    	}
        }catch(Exception e){
        	LOG.ERROR(this, e, "Fix asset job failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }
    }
    
    
    /**
     * Trigger fixasset job for asset
     *
     * @param rackid Path parameter: rackid
     * @param id Path parameter: assetid
     * @param faultcode Form parameter: faultcode
     * @param faultdesc Form parameter: faultdesc
     * @param markrepaired Optional query parameter: markrepaired
     * @param markerror Optional query parameter: markerror
     * @param skipresolutioncheck Optional query parameter: skipresolutioncheck
     * @param updatestatus Optional query parameter: updatestatus
     * @param fwupgradeonly Optional query parameter: fwupgradeonly
     * @param clean Optional query parameter: clean
     * @param skipmigrationcheck Optional query parameter: skipmigrationcheck
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("fixasset/{rackid}/{assetid}")
    @Produces("application/json")
    public Response fixassetWithError(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @FormParam("faultcode") String faultcode,
        @FormParam("faultdesc") String faultdesc,
        @QueryParam("markrepaired") String markrepaired,
        @QueryParam("markerror") String markerror,
        @QueryParam("skipresolutioncheck") String skipresolutioncheck,
        @QueryParam("updatestatus") String updatestatus,
        @QueryParam("fwupgradeonly") String fwupgradeonly,
        @QueryParam("clean") String clean,
        @QueryParam("skipmigrationcheck") String skipmigrationcheck,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	EntityResponse r = new EntityResponse("fixasset", id, uriInfo, headers, request);
    	if (!r.hasPermission(request, false)) {
            return r.finish(output, callback, "/dashboard/index.jsp");
        }
        try{
        	doFixAsset(r, rackid, id, output, callback, headers, request, uriInfo, markrepaired, markerror, skipresolutioncheck, faultdesc, faultcode, null, null, updatestatus, fwupgradeonly, clean, skipmigrationcheck);
	    	if (r!=null && StringUtils.isNotBlank(r.getId())){
	    		return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
	    	}else{
	    		return r.finish(output, callback, "/dashboard/asset.jsp");
	    	}
        }catch(Exception e){
        	LOG.ERROR(this, e, "Fix asset job failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }
    }
    
    /**
     * fix asset automatic and open bf tickets if failed
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to reboot
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param faultcode Form parameter: faultcode
     * @param faultdesc Form parameter: faultdesc
     * @param markrepaired Optional query parameter: markrepaired
     * @param markerror Optional query parameter: markerror
     * @param skipresolutioncheck Optional query parameter: skipresolutioncheck
     * @param updatestatus Optional query parameter: updatestatus
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("fixassetwitherror/{rackid}/{assetid}")
    @Produces("application/json")
    public Response fixassetwitherror(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @FormParam("faultcode") String faultcode,
        @FormParam("faultdesc") String faultdesc,
        @QueryParam("markrepaired") String markrepaired,
        @QueryParam("markerror") String markerror,
        @QueryParam("skipresolutioncheck") String skipresolutioncheck,
        @QueryParam("updatestatus") String updatestatus,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("fixasset", id, uriInfo, headers, request);
        if (!r.hasPermission(request, false)) {
            return r.finish(output, callback, "/dashboard/index.jsp");
        }
        try{
            doFixAsset(r, rackid, id, output, callback, headers, request, uriInfo, markrepaired, markerror, skipresolutioncheck, faultdesc, faultcode, null, null, updatestatus, null, null, null);
            if (r!=null && StringUtils.isNotBlank(r.getId())){
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }else{
                return r.finish(output, callback, "/dashboard/asset.jsp");
            }
        }catch(Exception e){
            LOG.ERROR(this, e, "Fix asset job failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }
    }
    
    public static EntityResponse doFixAsset(
    		EntityResponse r,
            final String rackid,
            final String id,
            String output,
            String callback,
            HttpHeaders headers,
            HttpServletRequest request,
            UriInfo uriInfo, String markrepaired, String markerror, String skipresolutioncheck, String faultdesc, String faultcode, 
            String osprofile, String imageversion, String updatestatus, String fwupgradeonly, String clean, String skipMigrateCheck) throws Exception {

            
            r.setLabel(id);
            r.setParent(rackid);
            LCMState markStatus = null;
            
            if (ServletUtils.parseBoolean(markrepaired)){             		
            	markStatus = LCMState.Repaired;
            }
            if (ServletUtils.parseBoolean(markerror)){             		
            	markStatus = LCMState.Error;
            }
            
            
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if(faultcode!=null && faultcode.length()>0){
                Validate.isTrue(FaultReport.isFault(faultcode), 
                        "The faultcode is not a valid value: " + 
                        StringUtils.join(FaultReport.FAULT.values(), ", "));
                Validate.notEmpty(faultdesc, "Fault description may not be empty if faultcode given " + faultcode);
            }
            
            
            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r) && 
                    IaasManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id, 
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                
                EntityResult rackResult = StateServer.getInstance().rack(rackid, false, SOURCE.DEFAULT);
                Validate.isTrue((rackResult.getTotalNum() == 1),
                        String.format("Rack '%s' doesn't exist in CMS", id));
                
                Entity rack = rackResult.getSingle();
                if (!Validator.isStratusRack(rack.get(StateConstants.OWNER))) {
                	//throw new IllegalArgumentException("rack is not managed by stratus");
                }
                
                Assets.assetExtensions(r.getSource(), asset);                
                String assetTag = asset.get("tag");
                String fqdn = null;
                String ipaddress = null;
                String serverType = null;
                String adminStatus = null;
                String computeType = null;
                boolean hasCapacity = false;
                boolean hasVMs = false;
                
                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
                    StateServer.SOURCE.DEFAULT);
                Entity nodeServer = noderesult.getFirst();
                if (nodeServer != null) {
                	if(!StringUtils.equalsIgnoreCase(clean, "temp")) {
                		clean = null;
                	}
                    fqdn = nodeServer.get(StateConstants.FQDN);
                    ipaddress = nodeServer.get(StateConstants.IPADDRESS);
                    serverType = nodeServer.get(StateConstants.TYPE);
                    adminStatus = nodeServer.get(StateConstants.ADMINSTATUS);
                    if(StringUtils.isBlank(fqdn)){
                    	fqdn = ipaddress;
                    }
                    Assets.fqdnExtensions(r.getSource(), nodeServer);
                    if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer)) {
                        List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), 
                                StateServer.SOURCE.DEFAULT).getResult();
                        if (virtualMachines != null && virtualMachines.size() <= 4) {
                            hasCapacity = true;
                        }
                        if (virtualMachines != null && virtualMachines.size() > 0) {
                        	hasVMs = true;
                        }
                    }
                    computeType =  nodeServer.get(StateConstants.COMPUTETYPE);
                }
                if (StringUtils.isBlank(computeType)) {
                    computeType = asset.get(StateConstants.COMPUTETYPE);
                }
                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
                
                try {
	                if (StringUtils.equalsIgnoreCase((String)request.getAttribute(LoginUtil.AUTH_REGION), "SDDZ") && !StringUtils.containsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE),"-ISO")) {
	                	throw new IllegalArgumentException("sddz token only allowed to execute FAJ on sddz assets but not in "+asset.get(StateConstants.RESERVED_RESOURCE));
	                }
                }catch(Exception ignore) {}
                
                
                JobsManager.getInstance().fixAsset(r, id, rackid, fqdn, 
                        asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC), 
                        asset.get(StateConstants.MANUFACTURER), 
                        asset.get(StateConstants.ETHMAC),
                        asset.get(StateConstants.BMC_IPADDRESS), 
                        asset.get(StateConstants.CLASS_OF_SERVICE), 
                        assetTag, ipaddress, 
                        asset.get(StateConstants.RESERVED_RESOURCE),
                        asset.get(StateConstants.ACCOUNT_LABEL),
                        asset.get(StateConstants.ACCOUNT_ODB_ID),
                        availabilityZone, hasVMs, hasCapacity, serverType, adminStatus,
                        asset.get(StateConstants.SKU), computeType,
                        asset.get(StateConstants.MODEL), markStatus, skipresolutioncheck, faultcode, faultdesc, osprofile, imageversion, updatestatus, fwupgradeonly, clean, skipMigrateCheck);
                	
            }
            

            return r;
        }
    
    /**
     * Check asset and mark healthy if all diagnostics pass.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to reboot
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("healthyasset/{rackid}/{assetid}")
    @Produces("application/json")
    public Response healthyasset(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        return this.doHealthyAsset(rackid, id, false, output, callback, headers, request, uriInfo);
    }
    
    public Response doHealthyAsset(
            final String rackid,
            final String id,
            boolean markRepaired,
            String output,
            String callback,
            HttpHeaders headers,
            HttpServletRequest request,
            UriInfo uriInfo) {

            EntityResponse r = new EntityResponse("healthyasset", id, uriInfo, headers, request);
            r.setLabel(id);
            r.setParent(rackid);

            try {
                Validate.notEmpty(rackid, "rackid may not be empty");
                Validate.notEmpty(id, "assetid may not be empty");
                Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
                Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
                if (!r.hasPermission(request, false)) {
                    return r.finish(output, callback, "/dashboard/index.jsp");
                }
                LCMState markStatus = null;
                if(markRepaired){
                	markStatus = LCMState.Repaired;
                }                

                if (StateServer.getInstance().isHealthy(r) &&
                        JobsManager.getInstance().isHealthy(r) && 
                        IaasManager.getInstance().isHealthy(r)) {

                    EntityResult result = StateServer.getInstance().asset(rackid, id, 
                        StateServer.SOURCE.DEFAULT);
                    r.setResult(result);
                    Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                    Entity asset = result.getSingle();
                    
                    EntityResult rackResult = StateServer.getInstance().rack(rackid, false, SOURCE.DEFAULT);
                    Validate.isTrue((rackResult.getTotalNum() == 1),
                            String.format("Rack '%s' doesn't exist in CMS", id));
                    
                    Entity rack = rackResult.getSingle();
                    //Validate.isTrue(Validator.isStratusRack(rack.get(StateConstants.OWNER)), "Unable to pxe: Asset does not belong to a Stratus rack");
                    
                    Assets.assetExtensions(r.getSource(), asset);                
                    String assetTag = asset.get("tag");
                    String fqdn = null;
                    String ipaddress = null;
                    String serverType = null;
                    String computeType = null;
                    String adminStatus = null;
                    boolean hasCapacity = false;
                    
                    EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
                        StateServer.SOURCE.DEFAULT);                    
                    Entity nodeServer = noderesult.getFirst();
                    if (nodeServer != null) {
                        fqdn = nodeServer.get(StateConstants.FQDN);
                        ipaddress = nodeServer.get(StateConstants.IPADDRESS);
                        serverType = nodeServer.get(StateConstants.TYPE);
                        adminStatus = nodeServer.get(StateConstants.ADMINSTATUS);
                        Assets.fqdnExtensions(r.getSource(), nodeServer);
                        if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer)) {
                            List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), 
                                    StateServer.SOURCE.DEFAULT).getResult();
                            if (virtualMachines != null && virtualMachines.size() <= 4) {
                                hasCapacity = true;
                            }
                        }
                        computeType =  nodeServer.get(StateConstants.COMPUTETYPE);
                    }
                    if (StringUtils.isBlank(computeType)) {
                        computeType = asset.get(StateConstants.COMPUTETYPE);
                    }
                    String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
                    
                    JobsManager.getInstance().healthyasset(r, id, rackid, fqdn, 
                        asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC), 
                        asset.get(StateConstants.MANUFACTURER), 
                        asset.get(StateConstants.ETHMAC),
                        asset.get(StateConstants.BMC_IPADDRESS), 
                        asset.get(StateConstants.CLASS_OF_SERVICE), 
                        assetTag, ipaddress, 
                        asset.get(StateConstants.RESERVED_RESOURCE),
                        asset.get(StateConstants.ACCOUNT_LABEL),
                        asset.get(StateConstants.ACCOUNT_ODB_ID),
                        availabilityZone, hasCapacity, serverType, 
                        asset.get(StateConstants.SKU), adminStatus, computeType,
                        asset.get(StateConstants.MODEL), markStatus);
                    return r.redirectJob(output, callback, "/dashboard/asset.jsp",true);
                }
            } catch (Exception e) {
                LOG.ERROR(this, e, "Asset health status change failed: " + uriInfo.getPath());
                return r.finish(output, callback, "/dashboard/asset.jsp", e);
            }

            return r.finish(output, callback, "/dashboard/asset.jsp");
        }
    
    /**
     * Mark repaired and check asset and mark healthy if all diagnostics pass.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to reboot
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("repaired_healthyasset/{rackid}/{assetid}")
    @Produces("application/json")
    public Response repairedHealthyasset(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
        return this.doHealthyAsset(rackid, id, true, output, callback, headers, request, uriInfo);
    }
    
//    /**
//     * Mark the asset as repaired.
//     *
//     * @param rackid  The rackid to which the asset resides
//     * @param id  The assetid identifies the asset to reboot
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("mark_repaired/{rackid}/{assetid}")
//    @Produces("application/json")
//    public Response markRepaired(
//        @PathParam("rackid") final String rackid,
//        @PathParam("assetid") final String id,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//        EntityResponse r = new EntityResponse("mark_repaired", id, uriInfo, headers, request);
//        r.setLabel(id);
//        r.setParent(rackid);
//
//        try {
//            Validate.notEmpty(rackid, "rackid may not be empty");
//            Validate.notEmpty(id, "assetid may not be empty");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
//            if (!r.hasPermission(request, false)) {
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//
//            if (StateServer.getInstance().isHealthy(r) &&
//                    JobsManager.getInstance().isHealthy(r)) {
//                //JobsManager.getInstance().markRepaired(r, id, rackid);
//            	return r.finish(output, callback, "/dashboard/index.jsp");
//
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Asset mark repaired change failed: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/asset.jsp", e);
//        }
//
//        return r.finish(output, callback, "/dashboard/asset.jsp");
//    }
//
//    /**
//     * Initiate the migration of the faulty esx asset.
//     *
//     * @param rackid  The rackid to which the asset resides
//     * @param id  The assetid identifies the asset to migrate
//     * @param isopenstratus  Set this to true if flexed up vm needs to be open stratus. Default is stratus.
//     * @param dontnotifytenants  Check this option to not notify tenants as part of C3 migration. Default option is false;
//     * @param reservedResource Reserved Resource to which it needs to move when migration is complete
//     * @param livemigration Check if you want to perform live migration
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
////    @GET
////    @Path("faultyesxmigrate/{rackid}/{assetid}")
////    @Produces("application/json")
////    public Response faultyesxmigrate(
////        @PathParam("rackid") final String rackid,
////        @PathParam("assetid") final String id,
////        @QueryParam("isopenstratus") String isopenstratus,
////        @QueryParam("dontnotifytenants") String dontnotifytenants,
////        @QueryParam("reservedResource") String reservedresource,
////        @QueryParam("livemigration") String isLiveMigration,
////        @QueryParam("output") String output,
////        @QueryParam("callback") String callback,
////        @Context HttpHeaders headers,
////        @Context HttpServletRequest request,
////        @Context UriInfo uriInfo)
////    {
////        EntityResponse r = new EntityResponse("faultyesxmigrate",
////            id, uriInfo, headers, request);
////        try {
////            Validate.notEmpty(rackid, "rackid may not be empty");
////            Validate.notEmpty(id, "assetid may not be empty");
////            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
////            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
////
////            if (!r.hasPermission(request, false)) {
////                return r.finish(output, callback, "/dashboard/index.jsp");
////            }
////
////            if (!(PaasContext.getBooleanProperty("job.migration.enable", false))) {
////                r.getStatus().setStatusCode(PaasStatus.ERROR);
////                r.getStatus().setMessage("Migration is currently disabled due to a bug in our dependent services");
////                return r.finish(output, callback, "/dashboard/index.jsp");
////            }
////
////            if (StateServer.getInstance().isHealthy(r) &&
////                    JobsManager.getInstance().isHealthy(r) &&
////                    IaasManager.getInstance().isHealthy(r) &&
////                    CLAWManager.getInstance().isHealthy(r)) {
////
////                EntityResult result = StateServer.getInstance().asset(rackid, id,
////                    StateServer.SOURCE.DEFAULT);
////                Validate.isTrue((result.getTotalNum() == 1),
////                    String.format("Asset '%s' doesn't exist in CMS", id));
////                r.setResult(result);
////                Entity asset = result.getSingle();
////
////                boolean notifyTenants = StringUtils.isBlank(dontnotifytenants) || "false".equalsIgnoreCase(dontnotifytenants) ? true : false;
////                if (asset != null) {
////                    EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
////                        StateServer.SOURCE.DEFAULT);
////                    Validate.isTrue(noderesult.getTotalNum() == 1,
////                        "Asset does not have a node server. There is nothing to migrate."+id);
////                    Validate.isTrue(!"RR-Paypal".equalsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE)),
////                            "Faulty Migration is disabled for Paypal");
////                    Entity nodeServer = noderesult.getFirst();
////
////                    //if not Open stratus, skip this validation
////                    if (ServletUtils.parseBoolean(isopenstratus) ||
////                    		DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,id)) {
////                        //Validate.isTrue("Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)),
////                        //        "Asset has to be in Maintenance to run Migration job");
////                        isopenstratus = "true";
////                    }
////                    String fqdn = nodeServer.get("fqdn");
////                    String ipaddress = nodeServer.get("ipaddress");
////                    String serverType = nodeServer.get("type");
////                    reservedresource = asset.get(StateConstants.RESERVED_RESOURCE);
////                    JobsManager.getInstance().faultyesxmigrate(r, id, rackid,
////                            asset.get(StateConstants.CLASS_OF_SERVICE), id, fqdn, ipaddress,
////                            serverType, ServletUtils.parseBoolean(isopenstratus), notifyTenants,
////                            reservedresource, ServletUtils.parseBoolean(isLiveMigration),
////                            asset.get(StateConstants.SERIAL),
////                            asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER),
////                            asset.get(StateConstants.BMC_IPADDRESS), nodeServer.get(StateConstants.COMPUTETYPE), true,false);
////                }
////                return r.redirectJob(output, callback, "/dashboard/index.jsp", true);
////            } else {
////                r.getStatus().setStatusCode(PaasStatus.ERROR);
////                r.getStatus().setMessage("Migration is currently disabled because one of the underlying service is down.");
////            }
////
////        } catch (Exception e) {
////            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
////            return r.finish(output, callback, "/dashboard/asset.jsp", e);
////        }
////        return r.finish(output, callback, "/dashboard/asset.jsp");
////    }
//
//
//    /**
//     * Initiate the migration of the faulty asset. It will handle all kinds of node servers including hadoop, cassini and is going to take replace of FaultyESXMigrateJob
//     *
//     * @param rackid  The rackid to which the asset resides
//     * @param id  The assetid identifies the asset to migrate
//     * @param isopenstratus  Set this to true if flexed up vm needs to be open stratus. Default is stratus.
//     * @param dontnotifytenants  Check this option to not notify tenants as part of C3 migration. Default option is false;
//     * @param reservedResource Reserved Resource to which it needs to move when migration is complete
//     * @param livemigration Check if you want to perform live migration
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @Deprecated
//    @GET
//    @Path("offboard/{rackid}/{assetid}")
//    @Produces("application/json")
//    public Response offboard(
//        @PathParam("rackid") final String rackid,
//        @PathParam("assetid") final String id,
//        @QueryParam("isopenstratus") String isopenstratus,
//        @QueryParam("dontnotifytenants") String dontnotifytenants,
//        @QueryParam("reservedResource") String reservedresource,
//        @QueryParam("livemigration") String isLiveMigration,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo)
//    {
//        EntityResponse r = new EntityResponse("offboard",
//            id, uriInfo, headers, request);
//        try {
//            Validate.notEmpty(rackid, "rackid may not be empty");
//            Validate.notEmpty(id, "assetid may not be empty");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
//
//            if (!r.hasPermission(request, false)) {
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//
//            if (!(PaasContext.getBooleanProperty("job.migration.enable", false))) {
//                r.getStatus().setStatusCode(PaasStatus.ERROR);
//                r.getStatus().setMessage("Migration is currently disabled due to a bug in our dependent services");
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//
//            if (StateServer.getInstance().isHealthy(r) &&
//                    JobsManager.getInstance().isHealthy(r) &&
//                    IaasManager.getInstance().isHealthy(r) &&
//                    CLAWManager.getInstance().isHealthy(r)) {
//
//                EntityResult result = StateServer.getInstance().asset(rackid, id,
//                    StateServer.SOURCE.DEFAULT);
//                Validate.isTrue((result.getTotalNum() == 1),
//                    String.format("Asset '%s' doesn't exist in CMS", id));
//                r.setResult(result);
//                Entity asset = result.getSingle();
//
//                boolean notifyTenants = StringUtils.isBlank(dontnotifytenants) || "false".equalsIgnoreCase(dontnotifytenants) ? true : false;
//                if (asset != null) {
//                    EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
//                        StateServer.SOURCE.DEFAULT);
//                    Validate.isTrue(noderesult.getTotalNum() == 1,
//                        "Asset does not have a node server. There is nothing to migrate."+id);
//                    Validate.isTrue(!"RR-Paypal".equalsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE)),
//                            "Faulty Migration is disabled for Paypal");
//                    Entity nodeServer = noderesult.getFirst();
//
//                    //if not Open stratus, skip this validation
//                    if (ServletUtils.parseBoolean(isopenstratus) ||
//                    		DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,id)) {
//                        Validate.isTrue("Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)),
//                                "Asset has to be in Maintenance to run Migration job");
//                        isopenstratus = "true";
//                    }
//                    String fqdn = nodeServer.get("fqdn");
//                    String ipaddress = nodeServer.get("ipaddress");
//                    String serverType = nodeServer.get("type");
//                    reservedresource = asset.get(StateConstants.RESERVED_RESOURCE);
//                    JobsManager.getInstance().offboard(r, id, rackid,
//                            asset.get(StateConstants.CLASS_OF_SERVICE), id, fqdn, ipaddress,
//                            serverType, ServletUtils.parseBoolean(isopenstratus), notifyTenants,
//                            reservedresource, ServletUtils.parseBoolean(isLiveMigration),
//                            asset.get(StateConstants.SERIAL),
//                            asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER),
//                            asset.get(StateConstants.BMC_IPADDRESS), nodeServer.get(StateConstants.COMPUTETYPE), true,false);
//                }
//                return r.redirectJob(output, callback, "/dashboard/index.jsp", true);
//            } else {
//                r.getStatus().setStatusCode(PaasStatus.ERROR);
//                r.getStatus().setMessage("Migration is currently disabled because one of the underlying service is down.");
//            }
//
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/asset.jsp", e);
//        }
//        return r.finish(output, callback, "/dashboard/asset.jsp");
//    }
    
    /**
     * Recalculate fault domain and update in CMS if it does not match with the current fault domain.
     *
     * @param rackid  The rackid to which the asset resides
     * @param assetid  The assetid identifies the asset for which fault domain should be reclaculated
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
	@Path("fixfaultdomain/{rackid}/{assetid}")
	@Produces("application/json")
	public Response fixFaultDomain(
			@PathParam("rackid") String rackid,
			@PathParam("assetid") String assetid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("fixassetfd", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		String fd = null;
		try {
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			if (!r.hasPermission(request, false)) {
				return r.finish(null, callback, "/dashboard/index.jsp");
			}

			if (StateServer.getInstance().isHealthy(r)) {
				EntityResult result = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);
				Entity ent = result.getSingle();
				try {
					Set<String> switches = FixFaultDomainTask.getAssetSwitches(ent.getName(), ent.get("serial"), rackid.substring(0, 3)
							.toLowerCase());
					if (switches == null || switches.size() == 0) {
						throw new Exception("Could not retrieve switch info from netdb or odb");
					}
					fd = new UpdateAssetAttrsTask().getFaultDomain(ent.getName(), ent.get("locationcode"), switches);
					if (!StringUtils.isEmpty(fd)) {
						StateUpdate.setFaultDomain(ent.getName(), fd, "fixFd",
								"Updating FD for asset");
						r.getStatus().setStatusCode(PaasStatus.OK);
		                r.getStatus().setMessage("Fault Domain updated: " + 
		                		(StringUtils.isBlank(ent.get(StateConstants.FAULTDOMAIN)) ? "N/A" : ent.get(StateConstants.FAULTDOMAIN)) 
		                		+ " -> " + (StringUtils.isBlank(fd) ? "N/A" : fd));
		                MessagingManager.getInstance().send(MessagingManager.CATEGORY.remediate, 
		                        MessagingManager.TYPE.ASSET, assetid, 
		                        "Fault Domain updated: " + 
		                		(StringUtils.isBlank(ent.get(StateConstants.FAULTDOMAIN)) ? "N/A" : ent.get(StateConstants.FAULTDOMAIN)) 
		                		+ " -> " + (StringUtils.isBlank(fd) ? "N/A" : fd),
		                        r.getUser());
						Assets.loadAsset(r, rackid.trim(), assetid.trim(), true, true, false);
		                return r.finish(output, callback, "/dashboard/asset.jsp");
					}
				} catch (Throwable t) {
					LOG.ERROR(this, t, "Error Occured In fixFd");
				}				
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Fix Fault Domain operation Failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/asset.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/asset.jsp");
	}
    
    /**
     * Initiate the offboarding of C3 hypervisor.
     *
     * @param rackid  The rackid to which the asset resides
     * @param id  The assetid identifies the asset to migrate
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("offboardc3/{rackid}/{assetid}")
    @Produces("application/json")
    public Response offboardc3(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String id,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("offboardc3",
            id, uriInfo, headers, request);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(id, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r) &&
                    IaasManager.getInstance().isHealthy(r) &&
                    CLAWManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().asset(rackid, id,
                    StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Asset '%s' doesn't exist in CMS", id));
                r.setResult(result);
                Entity asset = result.getSingle();

                if (asset != null) {
                    EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
                        StateServer.SOURCE.DEFAULT);
                    Validate.isTrue(noderesult.getTotalNum() == 1,
                        "Asset does not have a node server. There is nothing to offboard."+id);
                    Entity nodeServer = noderesult.getFirst();
                    Validate.isTrue(DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,id),
                            "OpenStratus servers can only be offboarded.");
                    String fqdn = nodeServer.get("fqdn");
                    String ipaddress = nodeServer.get("ipaddress");
                    String serverType = nodeServer.get("type");
                    JobsManager.getInstance().offboardC3Hypervisor(r, id, rackid,
                            asset.get(StateConstants.CLASS_OF_SERVICE), id, fqdn, ipaddress,
                            serverType, null);
                }
                return r.redirectJob(output, callback, "/dashboard/index.jsp", true);
            } else {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Migration is currently disabled because one of the underlying service is down.");
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
*/
    /**
     * Initiate C3 Enable Hypervisor through phantom
     *
     * @param rackid  The rackid to which this asset belongs
     * @param assetid  The assetid on which enable hypervisor needs to be performed
     * @param reason  The reason for enabling the hypervisor
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @POST
    @Path("enablec3Hypervisor/{rackid}/{assetid}")
    @Produces("application/json")
    public Response enablec3Hypervisor(
    		@PathParam("rackid")  final String rackid,
    		@PathParam("assetid") final String assetid,
    		@FormParam("reason") String reason,
    		@QueryParam("output") String output,
    		@QueryParam("callback") String callback,
    		@Context HttpHeaders headers,
    		@Context HttpServletRequest request,
    		@Context UriInfo uriInfo) {
    	EntityResponse r = new EntityResponse("enablec3Hypervisor",
    			assetid, uriInfo, headers, request);
    	try {
    		Validate.notEmpty(rackid, "rackid may not be empty");
    		Validate.notEmpty(assetid, "assetid may not be empty");
    		Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
    		Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
    		Validate.notEmpty(reason, "reason may not be empty");

    		if (!r.hasPermission(request, true)) {
    			return r.finish(output, callback, "/dashboard/index.jsp");
    		}

    		if (StateServer.getInstance().isHealthy(r) &&
    				JobsManager.getInstance().isHealthy(r)) {
    			EntityResult result = StateServer.getInstance().asset(rackid, assetid,
    					StateServer.SOURCE.DEFAULT);
    			Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", assetid));
    			Entity asset = result.getSingle();

    			if (asset != null) {
    				EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid,
    						StateServer.SOURCE.DEFAULT);
    				Validate.isTrue(noderesult.getTotalNum() ==1,
    					"Since the asset doesnt have nodeserver, we wont be able to enable the hypervisor." + assetid);
    				Entity nodeserver = noderesult.getFirst();
    				Validate.isTrue(DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,assetid),
    						"Only OpenStratus Servers can be enabled");
    				r.setResult(result);
    				String fqdn = nodeserver.get("fqdn");
    				String ipaddress = nodeserver.get("ipaddress");
    				String serverType = nodeserver.get("type");
    				JobsManager.getInstance().enableC3Hypervisor(r, assetid, rackid,
    						asset.get(StateConstants.CLASS_OF_SERVICE), assetid, fqdn, ipaddress,
    						serverType, reason);
    			}
    			return r.redirectJob(output, callback, "/dashboard/index.jsp", false);
    		} else {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    			r.getStatus().setMessage("Enable hypervisor option is disabled because one of the underlying service is down.");
    		}
    	} catch (Exception e) {
    		LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
    		return r.finish(output, callback, "/dashboard/asset.jsp", e);
    	}
    	return r.finish(output, callback, "/dashboard/asset.jsp");
    }
*/
    /**
     * Initiate C3 Disable Hypervisor through phantom
     *
     * @param rackid  The rackid to which this asset belongs
     * @param assetid  The assetid on which disable hypervisor needs to be performed
     * @param reason  The reason for disabling the hypervisor
     * @param offboard  The offboard HV option selected by the user
     * @param ticketid  The CR ticket provided by the user
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param otherreason Form parameter: otherreason
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @POST
    @Path("disablec3Hypervisor/{rackid}/{assetid}")
    @Produces("application/json")
    public Response disablec3Hypervisor(
    		@PathParam("rackid")  final String rackid,
    		@PathParam("assetid") final String assetid,
    		@FormParam("reason") String reason,
    		@FormParam("otherreason")  final String otherreason,
    		@FormParam("offboard")  final String offboard,
    		@FormParam("ticketid")  final String ticketid,
    		@QueryParam("output") String output,
    		@QueryParam("callback") String callback,
    		@Context HttpHeaders headers,
    		@Context HttpServletRequest request,
    		@Context UriInfo uriInfo) {
    	EntityResponse r = new EntityResponse("disablec3Hypervisor",
    			assetid, uriInfo, headers, request);
    	try {
    		Validate.notEmpty(rackid, "rackid may not be empty");
    		Validate.notEmpty(assetid, "assetid may not be empty");
    		Validate.notEmpty(offboard, "offboard selection may not be empty");
    		Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
    		Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

    		if (StringUtils.equals(reason, "Other")) {
    			reason = otherreason;
    		}
    		Validate.notEmpty(reason, "reason may not be empty");

    		if (!r.hasPermission(request, true)) {
    			return r.finish(output, callback, "/dashboard/index.jsp");
    		}

    		String status = null;
    		String offboardCode = null;
    		if(StringUtils.equals(offboard, "offboard allowed")) {
    			offboardCode = PaasContext.getProperty("phantom.offboard.true");
    		} else {
    			offboardCode = PaasContext.getProperty("phantom.offboard.false");
    			Validate.notEmpty(ticketid, "CR ticket may not be empty");
    		}

    		if(!StringUtils.isBlank(ticketid)) {
    			Validate.isTrue(Validator.isChangeRequest(ticketid), "The ticket entered is not a valid Change Request ticket");
	    		status = TraceAndSnowService.getService().getCHGTicketStatus(ticketid);
	    		if(!(StringUtils.equals(status, "Approved/Scheduled") || StringUtils.equals(status, "ReadyToStart") || StringUtils.equals(status, "InProgress") || StringUtils
						.containsIgnoreCase(status, "Schedule") || StringUtils
						.containsIgnoreCase(status, "Implement"))) {
	    			r.getStatus().setStatusCode(PaasStatus.ERROR);
	                r.getStatus().setMessage("The ticket entered is not in APPROVED state. Hence Disable HV action is not allowed.");
	                Assets.loadAsset(r, rackid.trim(), assetid.trim(), true, true, false);
	                return r.finish(output, callback, "/dashboard/asset.jsp");
	    		}
    		}

    		if (StateServer.getInstance().isHealthy(r) &&
    				JobsManager.getInstance().isHealthy(r)) {
    			EntityResult result = StateServer.getInstance().asset(rackid, assetid,
    					StateServer.SOURCE.DEFAULT);
    			Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", assetid));
    			Entity asset = result.getSingle();

    			if (asset != null) {
    				EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid,
    						StateServer.SOURCE.DEFAULT);
    				Validate.isTrue(noderesult.getTotalNum() ==1,
    					"Since the asset doesnt have nodeserver, we wont be able to disable the hypervisor." + assetid);
    				Entity nodeserver = noderesult.getFirst();
    				Validate.isTrue(DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,assetid),
    						"Only OpenStratus Servers can be disabled");
    				r.setResult(result);
    				String fqdn = nodeserver.get("fqdn");
    				String ipaddress = nodeserver.get("ipaddress");
    				String serverType = nodeserver.get("type");
    				JobsManager.getInstance().disableC3Hypervisor(r, assetid, rackid,
    						asset.get(StateConstants.CLASS_OF_SERVICE), assetid, fqdn, ipaddress,
    						serverType, reason, ticketid, offboardCode, true);
    			}
    			return r.redirectJob(output, callback, "/dashboard/index.jsp", false);
    		} else {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    			r.getStatus().setMessage("Disable hypervisor option is disabled because one of the underlying service is down.");
    		}
    	} catch (Exception e) {
    		LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
    		return r.finish(output, callback, "/dashboard/asset.jsp", e);
    	}
    	return r.finish(output, callback, "/dashboard/asset.jsp");
    }
*/
    // See if the maintenance fault code contains a string we are ignoring for this
    // compute type.
    private boolean isIgnoreFault(final String computetype, final String reservedResource,
        final String faultdesc, final String user) { 
        
        if (StringUtils.isBlank(faultdesc)) {
            return false;
        }

        List<String> ignoreusers = PaasContext.getListProperty("maintenance." + 
            computetype + ".ignoreUsers");
        if ((ignoreusers != null) && ignoreusers.contains(user)) {
            return true;
        }
        if (!StringUtils.isBlank(reservedResource)) {
            ignoreusers = PaasContext.getListProperty("maintenance." + 
                reservedResource + ".ignoreUsers");
            if ((ignoreusers != null) && ignoreusers.contains(user)) {
                return true;
            }
        }

        List<String> ignorelist = PaasContext.getListProperty("maintenance." + 
            computetype + ".ignore");
        if (ignorelist != null) {
            for (String ifault : ignorelist) {
                String fault = PaasContext.getProperty("maintenance.ignore." + ifault);
                if (StringUtils.isBlank(fault)) {
                    continue;
                }
                if (faultdesc.indexOf(fault) >= 0) {
                    return true;
                }
            }
        }

        if (!StringUtils.isBlank(reservedResource)) {
            ignorelist = PaasContext.getListProperty("maintenance." + 
                reservedResource + ".ignore");
            if (ignorelist != null) {
                for (String ifault : ignorelist) {
                    String fault = PaasContext.getProperty("maintenance.ignore." + ifault);
                    if (StringUtils.isBlank(fault)) {
                        continue;
                    }
                    if (faultdesc.indexOf(fault) >= 0) {
                        return true;
                    }
                }
            }
        }

        return false;
    }
    
    public static final class Counters {
		public static final RollingCounter
		HVAlerts = RollingCounter.getCounter("HVDown.Alerts", "Total HV Down Alerts", false),
		HVAlertsAccepted = RollingCounter.getCounter("HVDown.Alerts.Accepted", "Total HV Down alerts accepted", false),
		HVAlertsQueued = RollingCounter.getCounter("HVDown.Alerts.Queued", "Total HV Down alerts queued", false),
		HVAlertsMissed = RollingCounter.getCounter("HVDown.Alerts.Missed", "Total HV Down alerts missed", false),
		HVAlertsFlapping= RollingCounter.getCounter("HVDown.Alerts.Flapping", "Total HV Down alerts flapping", false);
	}
    


//    /**
//    * Initiate Fix C3 Hypervisor through phantom
//    *
//    * @param fqdn  The fqdn of the hypervisor
//    * @param reason  reason for disabling the hypervisor
//    * @param type  the type for disabling the hypervisor
//    * @param event  the alert id for disabling the hypervisor
//    * @param output   Optional output type: json | html (default)
//    * @param callback   The JSON callback method to be returned with the response object (optional)
//    * @param headers
//    * @param request
//    * @param uriInfo
//    * @response.representation.200.mediaType application/json
//    * @return the json status object
//    */
//   @POST
//   @Path("fixC3Hypervisor/{fqdn}")
//   @Produces("application/json")
//   public Response fixC3Hypervisor(
//   		@PathParam("fqdn")  final String fqdn,
//   		@FormParam("reason")  final String reason,
//   		@QueryParam("type") final String type,
//   		@QueryParam("alert") final String alertId,
//   		@QueryParam("output") String output,
//   		@QueryParam("callback") String callback,
//   		@Context final HttpHeaders headers,
//   		@Context HttpServletRequest request,
//   		@Context final UriInfo uriInfo) {
//
//   	RollingTimer rt = Timers.API.copy();
//   	rt.start();
//   	final EntityResponse r = new EntityResponse("fixC3Hypervisor",
//   			fqdn, uriInfo, headers, request);
//
//   	try {
//   		Validate.notEmpty(fqdn, "fqdn may not be empty");
//   		Validate.notEmpty(reason, "reason may not be empty");
//
//   		if (!r.hasPermission(request, true)) {
//   			return r.finish(output, callback, "/dashboard/index.jsp");
//   		}
//
//   		Counters.HVAlerts.increment();
//
//		if(StringUtils.containsIgnoreCase(reason, "KafkaEvent")){
//			LOG.INFO(this, "Hypervisor down alert from Kafka. FQDN: "+fqdn);
//		} else if(StringUtils.containsIgnoreCase(reason, "SharkJob")){
//			LOG.INFO(this, "Hypervisor down alert from SharkJob. FQDN: "+fqdn);
//		} else {
//   			LOG.INFO(this, "Hypervisor down alert from AMS. FQDN: "+fqdn);
//		}
//
//   		ExecutorService executor = PaasContext.newFixedThreadPool(1, 300000);
//
//   		Future<String> jobFuture = executor.submit(new Callable<String>() {
//   		@Override
//		public String call() throws Exception {
//   			String jobid = null;
//   			long start = System.currentTimeMillis();
//   			try{
//   				if (StateServer.getInstance().isHealthy(r) &&
//   						JobsManager.getInstance().isHealthy(r)) {
//
//						EntityResult noderesult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+ fqdn, 1, false);
//
//						Validate.isTrue(noderesult.getTotalNum() ==1,
//								"Hypervisor not found." + fqdn);
//						Entity nodeserver = noderesult.getFirst();
//						String assetid =  nodeserver.get(StateConstants.ASSETID);
//						Validate.isTrue(DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,assetid),
//								"Only OpenStratus Servers can be worked on");
//						r.setResult(noderesult);
//						String ipaddress = nodeserver.get(StateConstants.IP);
//						String serverType = nodeserver.get("servertype");
//
//
//
//						String rrLabel = null;
//						Entity rrEntity = StateServer.getInstance().reservedResourceOnAsset(assetid, SOURCE.CMS);
//						if(rrEntity != null){
//							rrLabel = rrEntity.getName();
//						}
//
//						if(StringUtils.isNotBlank(rrLabel)) {
//							Validate.isTrue("RR-OpenStratus".equalsIgnoreCase(rrLabel),
//							"Only RR-OpenStratus hypervisors can be worked on");
//						}
//
//						if(PaasContext.getBooleanProperty("fixC3Hypervisor.enable.flapping", false)){
//							//If you reach the threshold queue the request
//							List<Alert> alertsLastDay = AlertAccess.getAlertsLastDay(fqdn);
//							if(alertsLastDay != null && alertsLastDay.size() > PaasContext.getIntProperty("fixC3Hypervisor.maxjobs.asset", 2)){
//								//Hypervisor is flapping
//								LOG.INFO(this, "Hypervisor :"+fqdn+" on asset: "+assetid+" alerting 3rd time in a row. Ignoring the request as hypervisor may be in flapping state");
//								Counters.HVAlertsFlapping.increment();
//								JiraClient jclient = JiraClient.getJiraClient();
//								EntityResult openTickets = jclient.findOpenTicketsWithKeyword(JiraClient.TYPES.CLDINFRA, "Flapping hv for "+fqdn);
//								if(null == openTickets || null == openTickets.getResult() || openTickets.getTotalNum() == 0){
//									jclient.createTicket(JiraClient.TYPES.CLDINFRA, null, assetid, null, null, "Flapping hv for "+fqdn, "Flapping hv for "+fqdn, PaasContext.getProperty("kafka.fixc3hypervisor.username"));
//								}
//								return null;
//							}
//						}
//						Alert alert = new Alert();
//						alert.setAlertId(!StringUtils.isBlank(alertId) ? alertId : UUID.randomUUID().toString());
//						alert.setGroupId("Hypervisor");
//						alert.setType(!StringUtils.isBlank(type) ? type : "HypervisorDown");
//						if(StringUtils.containsIgnoreCase(reason, "KafkaEvent")){
//							alert.setSource("Kafka");
//						} else if(StringUtils.containsIgnoreCase(reason, "SharkJob")){
//							alert.setSource("SharkJob");
//						} else {
//							alert.setSource("AMS");
//						}
//						alert.setTargetId(fqdn);
//						alert.setLevel("Default");
//						JSONObject jsonObject = new JSONObject();
//						jsonObject.put("assetid", assetid);
//						alert.setExtension(jsonObject.toString());
//						alert.setPayload("{}");
//
//						if (!HypervisorAvailabilityUtil.isHypervisorDownByAlert(alert.getType(), fqdn,ipaddress)) {
//
//							alert.setState(Alert.STATES.DECLINED.toString());
//
//							if (AlertAccess.insert(alert)){
//   								LOG.INFO(this, "Declined alert for hypervisor: "+fqdn+" on asset: "+assetid);
//   								return Alert.STATES.DECLINED.toString();
//   							} else {
//   								Counters.HVAlertsMissed.increment();
//   								LOG.ERROR(this, "Failed to update db with Declined status for alerted hypervisor: "+fqdn+" on asset: "+assetid);
//   								return null;
//   							}
//						}
//
//						//If you reach the threshold queue the request
//						if (AlertAccess.reachedThreshold(alert.getType())) {
//							try{
//								if(!AlertAccess.isExcessAlertsNotified(alert.getType())){
//									EmailNotify.notifyExcessHVDown();
//								}
//								//Adding to be more conservative on any missing hypervisors alerts.
//								//EmailClient.getInstance().sendHTML("Queing hypervisor alert. Threshold reached.", "Queing hypervisor alert: FQDN: "+fqdn+" Asset id: "+assetid, "DL-eBay-Cloud-Remediation@corp.ebay.com");
//							} catch(Exception e) {
//								StringWriter sw = new StringWriter();
//								e.printStackTrace(new PrintWriter(sw));
//								String exceptionAsString = sw.toString();
//								EmailClient.getInstance().sendHTML("Failed alerting on excess hypervisors", "Failed alerting on excess hypervisors: "+e.getMessage()+" "+exceptionAsString, "DL-eBay-Cloud-Remediation@corp.ebay.com", null, null);
//								LOG.ERROR(this,"Failed alerting on excess hypervisors: "+e.getMessage());
//							}
//
//							alert.setState(Alert.STATES.QUEUED.toString());
//   							if (AlertAccess.insert(alert)){
//   								Counters.HVAlertsQueued.increment();
//   								LOG.INFO(this, "Queued alert for hypervisor: "+fqdn+" on asset: "+assetid);
//   								return Alert.STATES.QUEUED.toString();
//   							} else {
//   								Counters.HVAlertsMissed.increment();
//   								LOG.ERROR(this, "Failed queuing alert for hypervisor: "+fqdn+" on asset: "+assetid);
//   								return null;
//   							}
//   						} else {
//   						    List<Alert> alertsLastDay = AlertAccess.getAlertsLastDay(fqdn);
//   						    if(alertsLastDay != null && alertsLastDay.size() > PaasContext.getIntProperty("fixC3Hypervisor.maxjobs.asset", 2)){
//   						        //Hypervisor is flapping
//   						        LOG.INFO(this, "Hypervisor :"+fqdn+" on asset: "+assetid+" alerting 3rd time in a row. Ignoring the request as hypervisor");
//   						        alert.setState(Alert.STATES.DECLINED.toString());
//
//   						        if (AlertAccess.insert(alert)){
//   						            LOG.INFO(this, "Declined alert for hypervisor: "+fqdn+" on asset: "+assetid);
//   						            return Alert.STATES.DECLINED.toString();
//   						        } else {
//   						            Counters.HVAlertsMissed.increment();
//   						            LOG.ERROR(this, "Failed to update db with Declined status for alerted hypervisor: "+fqdn+" on asset: "+assetid);
//   						            return null;
//   						        }
//   						    } else {
//   						        alert.setState(Alert.STATES.ACCEPTED.toString());
//   						        if(AlertAccess.insert(alert)){
//   						            Counters.HVAlertsAccepted.increment();
//   						            LOG.INFO(this, "Accepted alert for hypervisor: "+fqdn+" on asset: "+assetid);
//   						        } else {
//   						            Counters.HVAlertsMissed.increment();
//   						            LOG.ERROR(this, "Failed accepting alert for hypervisor: "+fqdn+" on asset: "+assetid);
//   						            return null;
//   						        }
//   						    }
//   						}
//
//						boolean dryrun = PaasContext.getBooleanProperty("fixC3Hypervisor.dryrun", false);
//
//						//powercycle
//						String rackid = nodeserver.get(StateConstants.RACKID);
//						EntityResult result = StateServer.getInstance().asset(rackid, assetid,
//			                    StateServer.SOURCE.DEFAULT);
//		                r.setResult(result);
//		                Validate.isTrue((result.getTotalNum() == 1),
//		                        String.format("Asset '%s' doesn't exist in CMS", assetid));
//		                //Entity asset = result.getSingle();
//		                //String mac = asset.contains(StateConstants.MAC) ? asset.get(StateConstants.MAC) : null;
//		                //String manufacturer = asset.contains(StateConstants.MANUFACTURER) ? asset.get(StateConstants.MANUFACTURER) : null;
//		                //String bmcip = asset.contains(StateConstants.BMC_IPADDRESS) ? asset.get(StateConstants.BMC_IPADDRESS) : null;
//		                //String healthStatus = asset.contains(StateConstants.HEALTHSTATUS) ? asset.get(StateConstants.HEALTHSTATUS):null;
//
//
//                        JobsManager.getInstance().hypervisorAutoRemediation(r,fqdn, true);
//						//JobsManager.getInstance().fixC3Hypervisor(r, assetid, nodeserver.get(StateConstants.RACKID), nodeserver.get(StateConstants.CLASS_OF_SERVICE),
//								//assetid, fqdn, ipaddress, serverType, reason, dryrun, mac, manufacturer, bmcip,healthStatus);
//						jobid = r.getId();
//						if(StringUtils.isNotBlank(jobid) && jobid.contains("WorkFlowJob")) {
//							LOG.INFO(this, "Hypervisor auto remediation job kicked off for hypervisor: "+fqdn+" Job id: "+jobid);
//							AlertAccess.updateExtension(alert, "jobId", r.getId());
//						} else {
//							LOG.ERROR(this, "Could not kick off Hypervisor auto remediation job for hypervisor: "+fqdn);
//						}
//
//   				} else {
//   					r.getStatus().setStatusCode(PaasStatus.ERROR);
//   					r.getStatus().setMessage("Fix hypervisor job is disabled because one of the underlying service is down.");
//   				}
//   				long end = System.currentTimeMillis();
//   				LOG.INFO(this, "Duration in millis to spawn job: "+(end-start));
//   			} catch(Exception e) {
//   				LOG.ERROR(this, "Fix hypervisor job could not be instantiated due to internal error for " +fqdn+" - "+e.getMessage());
//   			}
//   			return jobid;
//			}
//		});
//
//   		try {
//   			//Wait for 2 secs if the job can be created
//       		String resp = jobFuture.get(2, TimeUnit.SECONDS);
//       		if(StringUtils.isNotBlank(resp)) {
//       			return r.redirectJob(output, callback, "/dashboard/index.jsp", false);
//       		}
//       	} catch (InterruptedException e) {
//       		LOG.ERROR(this, e.getMessage());
//       	} catch (TimeoutException e) {
//       		LOG.ERROR(this, e.getMessage());
//       	} catch (Exception e) {
//       		LOG.ERROR(this, e.getMessage());
//       	}finally {
//       		rt.stop();
//		}
//       	r.getStatus().setStatusCode(PaasStatus.ACCEPTED);
//			r.getStatus().setMessage("Acknowledging Zabbix/AMS event for hypervisor: "+fqdn);
//			rt.stop();
//   	} catch (Exception e) {
//   		LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//   		rt.stop();
//   		return r.finish(output, callback, "/dashboard/asset.jsp", e);
//   	}
//   	return r.finish(output, callback, "/dashboard/asset.jsp");
//   }

   
	/**
	 * Trigger remediation for vm
	 *
	 * @param downVmInfo Request parameter
	 * @param alertId Optional query parameter: alertId
	 * @param type Optional query parameter: type
	 * @param reason Optional query parameter: reason
	 * @param output Optional output type: json | html (default)
	 * @param request The HTTP servlet request
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
    /*
	@POST
	@Path("vmremediation")
	@Consumes({ MediaType.APPLICATION_JSON })
	@Produces({ MediaType.APPLICATION_JSON })
	public Response vmRemediation(
			final String downVmInfo,
			@QueryParam("alertId") String alertId,
			@QueryParam("type") String type,
			@QueryParam("reason") String reason,
			@QueryParam("output") String output,
			@Context HttpServletRequest request, 
			@Context HttpHeaders headers, 
			@QueryParam("callback") String callback,
			@Context final UriInfo uriInfo) {

		String content = downVmInfo;
		EntityResponse resp = new EntityResponse("vmremediation", content, uriInfo, headers, request);
		if (StringUtils.isBlank(content)) {
			String msg = "Input Json is null for vmRemediation.";
			LOG.ERROR(Remediate.class, msg);
			return resp.finish(msg);
		}
		boolean isEnabled = PaasContext.getBooleanProperty("remediation.vm.enabled", false);
		if (!resp.hasPermission(request, true) || !isEnabled) {
			return resp.finish(output, callback, "/dashboard/index.jsp");
		}
		
		JSONObject json = null;
		try {
			json = JSONObject.fromObject(content);
		} catch (Exception e) {
			String msg = "Input json[" + content + "] is invalid.\n";
			LOG.ERROR(Remediate.class, msg + e.getMessage());
			return resp.finish(msg);
		}
		if (json == null || !json.containsKey("vm_uuid") || !json.containsKey("vm_ip") || !json.containsKey("az")
				|| !json.containsKey("action")) {
			String msg = "Input json[" + json + "] is invalid.\n";
			LOG.ERROR(Remediate.class, msg);
			return resp.finish(msg);
		}
		Alert alert = new Alert();
		alert.setAlertId(!StringUtils.isBlank(alertId) ? alertId : UUID.randomUUID().toString());
		alert.setGroupId("DownVm");
		alert.setType(!StringUtils.isBlank(type) ? type : "DownVm");
		if(StringUtils.containsIgnoreCase(reason, "KafkaEvent")){
			alert.setSource("Kafka");
		} else if(StringUtils.containsIgnoreCase(reason, "SharkJob")){
			alert.setSource("SharkJob");
		} else {
			alert.setSource("AMS");
		}
		alert.setTargetId(json.getString("vm_uuid"));
		alert.setLevel("Default");
		alert.setPayload("{}");
		
		if(!VmRemediationTask.support(json.getString("action"))){
			String mString = "unsupport remediation action";
			resp.setStatusMessage(PaasStatus.ERROR, mString);
			return resp.finish(mString);
		}
		int threshold = PaasContext.getIntProperty("remediation.vm.threshold", 50);
		if(VmRemedationHepler.reachedDownvmTodayThreshold(alert.getType(),threshold)){
			alert.setState(Alert.STATES.DECLINED.toString());
			AlertAccess.insert(alert);
			String msg = "The count of down vm is over " + threshold +" on  day "+ DateUtil.day(new Date(System.currentTimeMillis()));
			LOG.ERROR(this, msg);
			resp.setStatusMessage(PaasStatus.ERROR, msg);
			return resp.finish(callback);
		}else if(VmRemedationHepler.downvmFlapping(json.getString("vm_uuid"),PaasContext.getIntProperty("vmremedation.pervm.threshold", 3))) {
			String msg = "vm "+json.getString("vm_uuid")+" has already rebooted thrice in the day, decline this remediation request";
			LOG.ERROR(this,msg);
//			try {
//				EmailNotify.notifyDownVmFlapping(json.getString("vm_uuid"), json.getString("vm_ip"), PaasContext.getProperty("fixC3Hypervisor.hypervisorflapping.notify","DL-eBay-C3-CRE-CN@ebay.com"), null, null);
//			} catch (Exception e) {
//				LOG.ERROR(this, "send downvm flapping notification error :"+json.getString("vm_uuid"));
//			}
			resp.setStatusMessage(PaasStatus.ERROR, msg);
			return resp.finish(callback);
		}else{
			
			try {
				JobsManager.getInstance().vmRemediation(json.getString("vm_uuid"), json.getString("vm_ip"),
						json.getString("az"), json.getString("action"),content, resp);
				String jobid = resp.getId();
				if(StringUtils.isNotBlank(jobid) && jobid.contains("DownVmRemediationJob")) {
					alert.setState(Alert.STATES.ACCEPTED.toString());
					try {
						String extension = alert.getExtension();
						JSONObject extensionjson = JSONObject.fromObject(extension);
						extensionjson.put("jobId", jobid);
						alert.setExtension(extensionjson.toString());
					} catch (Exception e) {
						JSONObject extensionjson = new JSONObject();
						extensionjson.put("jobId", jobid);
						alert.setExtension(extensionjson.toString());
					}
					
					if(AlertAccess.insert(alert)){
						Counters.HVAlertsAccepted.increment();
						LOG.DEBUG(this, "Accepted alert for vm: "+json.getString("vm_uuid"));
					} else {
						Counters.HVAlertsMissed.increment();
						LOG.ERROR(this, "Failed accepting alert for vm: "+json.getString("vm_uuid"));
						
					}
					resp.setStatusMessage(PaasStatus.OK, "ack and kick off vm remedation job "+jobid);
				} else {
					alert.setState(Alert.STATES.DECLINED.toString());
					if(AlertAccess.insert(alert)){
						Counters.HVAlertsAccepted.increment();
						LOG.DEBUG(this, "Accepted alert for vm: "+json.getString("vm_uuid"));
					} else {
						Counters.HVAlertsMissed.increment();
						LOG.ERROR(this, "Failed accepting alert for vm: "+json.getString("vm_uuid"));
					}
					resp.setStatusMessage(PaasStatus.OK, "ack but fail to  kick off DownVmRemediationJob  "+json.getString("vm_uuid"));
				}
				return resp.finish(callback);
			} catch (Exception e) {
				String msg = "Failed to set up VmRemediation Job for vm[ip:" + json.getString("vm_ip") + "]."
						+ e.getMessage();
				LOG.ERROR(Remediate.class, msg);
				resp.setStatusMessage(PaasStatus.ERROR, "ack but fail to  kick off DownVmRemediationJob  "+json.getString("vm_uuid"));
				return resp.finish(callback);
			}
		}
		
	}*/
//	
//	@POST
//	@Path("vmremediationnotification")
//	@Consumes({ MediaType.APPLICATION_JSON })
//	@Produces({ MediaType.APPLICATION_JSON })
//	public Response vmRemdiationNotification(
//			final VmRemediationNotificationInfo info,
//			@QueryParam("output") String output, 
//			@Context HttpServletRequest request, 
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback, 
//			@Context UriInfo uriInfo) {
//		String content = info.getVmRemediationNotificationInfo();
//		EntityResponse resp = new EntityResponse("vmRemediationNotification", content, uriInfo, headers, request);
//		if (StringUtils.isBlank(content)) {
//			String msg = "Input Json is null for vmRemediationNotification.";
//			LOG.ERROR(Remediate.class, msg);
//			return resp.finish(msg);
//		}
//		if (!resp.hasPermission(request, true)) {
//			return resp.finish(output, callback, "/dashboard/index.jsp");
//		}
//		JSONObject json = null;
//		try {
//			json = JSONObject.fromObject(content);
//		} catch (Exception e) {
//			String msg = "Input json[" + content + "] is invalid.\n";
//			LOG.ERROR(Remediate.class, msg + e.getMessage());
//			return resp.finish(msg);
//		}
//		if (!json.containsKey("vm_uuid") || !json.containsKey("az") || !json.containsKey("user_id")
//				|| !json.containsKey("down_reason") || !json.containsKey("action") || !json.containsKey("vm_ip") || !json.containsKey("type")) {
//			String msg = "Input json[" + content + "] is invalid.\n";
//			LOG.ERROR(Remediate.class, msg);
//			return resp.finish(msg);
//		}
//		String type = json.getString("type");
//		Topic topic = null;
//		try {
//			topic = Topic.fromVal(type);
//		} catch (Exception e) {
//			String msg = "Transform failed for " + type + ".";
//			LOG.ERROR(this, e, msg);
//			return resp.finish(msg);
//		}
//		if (topic == null) {
//			String msg = "Transform failed for " + type + ".";
//			LOG.ERROR(this, msg);
//			return resp.finish(msg);
//		}
//		String vmIp = json.getString("vm_ip");
//		String az = json.getString("az");
//		String userId = json.getString("user_id");
//		String vmUuid = json.getString("vm_uuid");
//		String downReason = json.getString("down_reason");
//		String remediationAction = json.getString("action");
//		boolean isSuccessful = VmRemediationNotificationUtils.sendEmail(topic, vmIp, userId, az, vmUuid, downReason, remediationAction);
//		if (!isSuccessful) {
//			String msg = "Email sending failed.";
//			LOG.ERROR(this, msg);
//			return resp.finish(msg);
//		}
//		resp.getStatus().setStatusCode(PaasStatus.OK);
//		resp.getStatus().setMessage("Vm Remediation Notification Send.");
//		return resp.finish(output, callback, "/dashboard/index.jsp");
//	}
	
	/**
	 * the remediaton flow of Hypervisor Registration drift
	 * @param driftInfo	the information of drift hypervisor	
	 * @param output		Optional output type: json | html (default)
	 * @param request
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param callback	he JSON callback method to be returned with the response object (optional)
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
    *  @return the json status object
	 */
    /*
	@POST
	@Path("regDrift")
	@Consumes({ MediaType.APPLICATION_JSON })
	@Produces({ MediaType.APPLICATION_JSON })
	public Response regDrift(final RegDriftInfo driftInfo, @QueryParam("output") String output,
			@Context HttpServletRequest request, @Context HttpHeaders headers,
	   		@QueryParam("callback") String callback, @Context final UriInfo uriInfo) {
		LOG.INFO(Remediate.class, "hypervisor registration drift remediation begins!");
		String driftJson = driftInfo.getDrifts();
		LOG.INFO(Remediate.class, (driftJson==null ? "Failed" : "Successful") + " to get the input json: " + driftJson);
		EntityResponse resp = new EntityResponse("regdrift", driftJson, uriInfo, headers, request);
		if (!resp.hasPermission(request, true)) {
   			return resp.finish(output, callback, "/dashboard/index.jsp");
   		}
		JSONObject json = null;
		try {
			json = checkAndTransfer(driftJson);
		} catch (Exception e) {
			String msg = "Input drift json[" + json + "] is invalid.\n";
			LOG.ERROR(Remediate.class,  msg+e.getMessage());
			return resp.finish(msg);
		}
		boolean doDrift = PaasContext.getBooleanProperty("hv.drift.isRemediation", false);
		final String fqdn = json.getString("host_name");
		if (!doDrift) {
			String msg = "Job is not been setted up cause remediation feature is closed.";
			LOG.INFO(Remediate.class, msg);
			return resp.finish(msg);
		}
		Map<C3Drift, Boolean> isRemediationMap = null;
		try {
			isRemediationMap = checkDriftByIndMgr(json);
		} catch (Exception e1) {
			LOG.ERROR(Remediate.class, "Failed to check the input drift hypervisor[fqdn:" + 
		             fqdn + "] cause of the exception.\n" + e1.getMessage());
		}
		if (isRemediationMap==null || isRemediationMap.isEmpty()) {
			String msg= "Missing the result of check for hypervisor[fqdn:" + fqdn + "]";
			LOG.ERROR(Remediate.class, msg);
			return resp.finish(msg);
		}
		try {
			JobsManager.getInstance().regDrift(fqdn, resp, driftJson, isRemediationMap);
		} catch (Exception e) {
			String msg = "Failed to start the job for c3 hypervisor[fqdn:" + fqdn + "] registration "
					+ "drift remediation of " + (JSONObject.fromObject(driftJson)).getString("time") 
					+".\n" + e.getMessage();
			LOG.ERROR(Remediate.class, msg);
			return resp.finish("Failed to set up c3 hv drift job for hypervisor[fqdn: " + fqdn + 
					"]cause of the exception.\n" + e.getMessage());
		}
		String msg = "c3 drift remediation Job for hypervisor[fqdn:" + fqdn +"] has been set up!";
		LOG.INFO(Remediate.class, msg);
		return resp.finish(output, callback, "/dashboard/index.jsp");
	}
	
	/**
	 * set all drift types in the input <Code>array</Code> to be input value <Code>isRemediated</Code>
	 * @param fqdn
	 * @param array
	 * @param isRemediated
	 * @return
	 */
	private Map<C3Drift, Boolean> setDriftMaps(final String fqdn, JSONArray array , boolean isRemediated) {
		Map<C3Drift, Boolean> driftMaps = new HashMap<C3Drift, Boolean>(16);
		for (int i=0; i<array.size(); i++) {
			JSONObject driftCatJson = array.getJSONObject(i);
			String driftType = driftCatJson.getString("drift_category");
			C3Drift type = null;
			try {
				type = C3Drift.valueOf(driftType);
			} catch (Exception e) {
				LOG.INFO(Remediate.class, "Failed to transfer String : " + driftType + " to enum "
						+ "class for hypervisor[fqdn:" + fqdn + "].\n" + e.getMessage());
			}
			if (type == null) {
				type = C3Drift.transform(driftType);
				if (type==null) {
					continue;
				}
			}
			driftMaps.put(type, isRemediated);
		}
		return driftMaps;
	}
	
	/**
	 * get only date 
	 * @param dateWithTime
	 * @return
	 */
	public static String getDateOnly(String dateWithTime) {
		try {
			Date d = new SimpleDateFormat("yyyy-MM-dd").parse(dateWithTime);
			SimpleDateFormat generalDateFormat = new SimpleDateFormat("yyyy-MM-dd");
			return generalDateFormat.format(d);
		} catch (Exception e) {
			return null;
		}
	}
   
//   /**
//    * List all the alerted hypervisors in the db.
//    *
//    * @param page   Optional page to display output: /dashboard/alertedhypervisors.jsp (default)
//    * @param output   Optional output type: json | html (default)
//    * @param callback   The JSON callback method to be returned with the response object (optional)
//    * @param tyoe The type of the alerts to be queried
//    * @param headers
//    * @param uriInfo
//    * @response.representation.200.mediaType application/json
//    * @return the json status object
//    */
//   @GET
//   @Path("alertedhypervisors")
//   @Produces("application/json")
//   public Response alertedhypervisors(
//       @QueryParam("page") String page,
//       @QueryParam("output") String output,
//       @QueryParam("callback") String callback,
//       @QueryParam("type") String alertType,
//       @QueryParam("start") String startTime,
//       @QueryParam("end") String endTime,
//       @Context HttpHeaders headers,
//       @Context HttpServletRequest request,
//       @Context UriInfo uriInfo)
//   {
//       return alertedServers(page, output, callback, alertType, null,startTime, endTime, null,null,null,headers, request, uriInfo);
//   }

   /**
    * List all the alerted hypervisors in the db.
    *
    * @param page   Optional page to display output: /dashboard/alertedhypervisors.jsp (default)
    * @param output   Optional output type: json | html (default)
    * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
    * @param uriInfo
	 * @param alertType Optional query parameter: type
	 * @param state Optional query parameter: state
	 * @param startTime Optional query parameter: start
	 * @param endTime Optional query parameter: end
	 * @param skip Optional query parameter: 0
	 * @param limt Optional query parameter: 500
	 * @param target Optional query parameter: target
	 * @param request The HTTP servlet request
    * @response.representation.200.mediaType application/json
    * @return the json status object
    */
	@GET
	@Path("alertedservers")
	@Produces("application/json")
	public Response alertedServers(@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @QueryParam("type") String alertType,@QueryParam("state") String state,
			@QueryParam("start") String startTime, @QueryParam("end") String endTime,
			@DefaultValue("0")@QueryParam("skip")Integer skip,@DefaultValue("500")@QueryParam("limit") Integer limt,
			@QueryParam("target")String target,
			@Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("alertedhypervisors", "alertedhypervisors", uriInfo, headers, request);
		String opage = "/dashboard/alertedhypervisors.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			if(StringUtils.equalsIgnoreCase(alertType, "all")){
				alertType = null;
			}
			if(StringUtils.equalsIgnoreCase(state, "all")){
				state=null;
			}
			String[] types = null;
			if(!StringUtils.isBlank(alertType) && StringUtils.contains(alertType, ",")) {
				types = StringUtils.split(alertType, ",");
			}
			if(StringUtils.equalsIgnoreCase(target, "null")) target = null;
			List<Alert> totalAlerts = (types == null) ? AlertAccess.getAlerts(alertType, state, startTime, endTime,target,null,null) : AlertAccess.getAlerts(types, state, startTime, endTime,target,null,null);
			boolean ismore = false;
			List<Alert> alerts = (types == null) ? AlertAccess.getAlerts(alertType, state, startTime, endTime,target,skip,limt) : AlertAccess.getAlerts(types, state, startTime, endTime,target,skip,limt);
			int currentIndex = skip+1;
			int newIndex = skip;
			if (alerts != null) {
				newIndex = newIndex + alerts.size();
				if(null != totalAlerts){
					ismore =  newIndex < totalAlerts.size();
				}
				List<Entity> elist = new ArrayList<Entity>();
				int queuedCount = 0;
				int acceptedCount = 0;
				int declinedCount = 0;
				Collections.sort(alerts, Collections.reverseOrder());

				SearchIndex sindex = (SearchIndex) IndexManager.getInstance()
						.getIndex(IndexManager.getInstance().getMaster(), IndexManager.TYPEAHEAD_INDEX);

				for(Alert alert : totalAlerts){
					if (alert.getState().equalsIgnoreCase("ACCEPTED")) {
						acceptedCount++;
					}
					if (alert.getState().equalsIgnoreCase("QUEUED")) {
						queuedCount++;
					}
					if (alert.getState().equalsIgnoreCase("DECLINED")) {
						declinedCount++;
					}
				}
				for (Alert alert : alerts) {
					Entity e = new Entity("alertedhypervisors", alert.getType(), alert.getTargetId());
					e.set("alertDate", AlertAccess.getStringDate(alert.getCreatedAt()));
					e.set("updatedDate", AlertAccess.getStringDate(alert.getUpdatedAt()));
					e.set("target", alert.getTargetId());
					e.set("state", alert.getState());
					e.set("source", alert.getSource());
					e.set("type", alert.getType());
					String assetid = alert.getExtensionAttribute("assetid");
					if (!StringUtils.isBlank(assetid)) {
						e.set(StateConstants.ASSETID, assetid);
						if (sindex != null) {
							Entity entity = sindex.get(assetid, IndexManager.ASSET);
							if (entity != null) {
								if (entity.contains(StateConstants.RACKID)) {
									e.set(StateConstants.RACKID, entity.get(StateConstants.RACKID));
								}
							}
						}
					}
					String jobId = alert.getExtensionAttribute("jobId");
					if (!StringUtils.isBlank(jobId)) {
						e.set("jobid", jobId);
			        	String[] jobIdSplit = null;
						if(!StringUtils.isBlank(jobId) && StringUtils.contains(jobId, "|")) {
							jobIdSplit = StringUtils.split(jobId, "|");
						}
						if(jobIdSplit != null && jobIdSplit.length > 1 && !StringUtils.isBlank(jobIdSplit[1])) {
							e.set("jobname", StringUtils.substringBefore(jobIdSplit[1], "."));
						}
					}
					e.set("alertid", alert.getAlertId());
					elist.add(e);
				}

				Entity e = new Entity("metrics", null, null);
				e.set("totalcount", String.valueOf(totalAlerts.size()));
				e.set("ACCEPTED", String.valueOf(acceptedCount));
				e.set("QUEUED", String.valueOf(queuedCount));
				e.set("DECLINED", String.valueOf(declinedCount));
				e.set("ismore", String.valueOf(ismore));
				e.set("currentIndex", String.valueOf(currentIndex));
				e.set("newIndex", String.valueOf(newIndex));
				e.set("target", target);
				List<Alert.AlertType> alertTypes= AlertAccess.getAlertTypes();
				List<String> alertNameTypes = new ArrayList<>();
				if(null != alertTypes && !alertTypes.isEmpty()){
					for(Alert.AlertType type : alertTypes){
						alertNameTypes.add(type.getType());
					}
				}
				e.set("alertTypes", StringUtils.join(alertNameTypes, ","));
				EntityResult er = new EntityResult();
				er.setMetadata(e);
				er.setResult(elist);
				r.setResult(er);
				r.getStatus().setStatusCode(PaasStatus.OK);
				return r.finish(output, callback, opage);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
//
//   /**
//    * show the page of report which presents the remediated hypervisors.
//    * @param page
//    * @param output
//    * @param callback
//    * @param headers
//    * @param request
//    * @param uriInfo
//    * @response.representation.200.mediaType application/json
//    * @return the json status object
//    */
//	@GET
//	@Path("c3DriftRemediatedHypervisors")
//	@Produces("application/json")
//	public Response c3DriftRemediatedHypervisors(
//			@QueryParam("page") String page,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//		EntityResponse response = new EntityResponse("c3DriftRemediatedHypervisors", "c3DriftRemediatedHypervisors", uriInfo, headers, request);
//		String opage = "/dashboard/c3DriftRemediatedHypervisors.jsp";
//		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
//			opage = page;
//		}
//		Map<C3Drift, EntityResult> result = Chart.getDriftInfoFromIndexManager();
//		EntityResult entityResult = this.filterByDate(result);
//		response.setResult(entityResult);
//		return response.finish(output, callback, opage);
//	}
	
	/**
	 * add data of remediated hypervisors into entityresult.
	 * @author wennhe
	 * @param data
	 * @return
	 */
	/*
	private EntityResult filterByDate(Map<C3Drift, EntityResult> data) {
		Iterator<Entry<C3Drift, EntityResult>> iterator = data.entrySet().iterator();
		Calendar cal = Calendar.getInstance();
		int range = PaasContext.getIntProperty("hv.drift.range", -30);
		cal.add(Calendar.DATE, range);
		List<Entity> entities = new ArrayList<Entity>();
		SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.SERVER);
		Map<String, Entity> entitiesByFqdn = new HashMap<String, Entity>();
		while (iterator.hasNext()) {
			Entry<C3Drift, EntityResult> entry = iterator.next();
			C3Drift driftType = entry.getKey();
			EntityResult jobResult = entry.getValue();
			if (jobResult != null) {
				List<Entity> jobEntities = null;
				try {
					jobEntities = jobResult.getResult();
				} catch (Exception e) {
					LOG.ERROR(Remediate.class, "Exception occured.\n" + e.getMessage());
					continue;
				}
				if (jobEntities == null) {
					LOG.ERROR(Remediate.class, "JobEntities is null.");
					continue;
				}
				if (jobEntities != null) {
					for (Entity entity : jobEntities) {
						String fqdn = entity.get("id");
						Entity new_entity = new Entity("c3DriftRemediatedHypervisor", driftType.getName(), fqdn);
						String remediatedDate = getDateOnly(entity.get("date"));
						if (!StringUtils.isBlank(remediatedDate)) {
							new_entity.set("Date", remediatedDate);
						}
						new_entity.set("id", fqdn);
						new_entity.set("Drift Type", driftType.getName());
						entities.add(new_entity);
						entitiesByFqdn.put(fqdn, new_entity);
					}
				}
			}
		}
		if (sindex != null && sindex.getList() != null) {
			for (Entity entity : sindex.getList()) {
				if (!IndexManager.SERVER.equals(entity.getType())) {
					continue;
				}
				String fqdn = entity.get(StateConstants.SERVERHOSTNAME);
				if (entitiesByFqdn.containsKey(fqdn)) {
					Entity entityFromMap = entitiesByFqdn.get(fqdn);
					if (entity.contains(StateConstants.RACKID)) {
						entityFromMap.set("rackId", entity.get(StateConstants.RACKID));
					}
					if (entity.contains(StateConstants.ASSETID)) {
						entityFromMap.set("assetId", entity.get(StateConstants.RACKID));
					}
				}
			}
		}
		EntityResult entityResult = new EntityResult();
		entityResult.appendResult(entities);
		return entityResult;
	}
*/
	/**
	 * Upload reboot Self Service Info.
	 *
	 * @param servers
	 * @param tenants
	 * @param output
	 * @param callback
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @return
	 */
	@POST
	@Path("uploadrebootserviceinfo")
	@Produces("application/json")
	public Response uploadRebootableInfo(
			@FormParam("servers") String servers,
			@FormParam("tenants") String tenants,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("uploadrebootserviceinfo", "uploadRebootableInfo", uriInfo, headers, request);

		String page = "/dashboard/tools/rebooteditor.jsp";
		LOG.INFO(this, "uploading reboot self service info.");
		LOG.INFO(this, "servers: " + servers);
		LOG.INFO(this, "tenants: " + tenants);
		try {
			Validate.notEmpty(servers, "servers may not be empty");
			Validate.notEmpty(tenants, "tenants may not be empty");

			if (!r.hasPermission(request, false)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("The user is not allowed to update this configuration");

				return r.finish(output, callback, page);
			}

			List<String> serverList = new ArrayList<String>();

			for (String server : servers.split("[\\s,;]+")) {
				server = StringUtils.strip(server, " \n\r\t\b");
				if (StringUtils.isBlank(server))
					continue;
				if (!Validator.isFQDN(server)) {
					// hostname? we do it simple to make the fqdn
					String region = server.substring(0, 3);
					server = server + ".stratus." + region + ".ebay.com";
				}

				serverList.add(server);
			}
			Map<String, String> tenantNameMap = new HashMap<String, String>();
			Map<String, String> tenantDLMap = new HashMap<String, String>();

			for (String tenantInfo : tenants.split("[\\n]+")) {
				tenantInfo = StringUtils.strip(tenantInfo, " \n\r\t\b");
				String[] info = tenantInfo.split("[/]+");
				if (info.length != 3)
					continue;

				if (StringUtils.isBlank(info[0]))
					continue;
				if (!StringUtils.isBlank(info[1]))

					tenantNameMap.put(info[0], info[1].trim());
				if (!StringUtils.isBlank(info[2]))
					tenantDLMap.put(info[0], info[2].toUpperCase());

			}

			RebootSelfServiceManager.getInstance().updateRebootInfo(serverList, tenantNameMap, tenantDLMap);

			EntityResult result = buildRebootSelfServiceInfoResult();

			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.INFO(this, e, "Update Reboot Self Service info execution failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/index.jsp", e);
		}

		return r.finish(output, callback, page);

	}

	/**
	 * Get the configuration info of Reboot Self Service
	 *
	 * @param output
	 * @param callback
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @return
	 */
	@GET
	@Path("getrebootserviceinfo")
	@Produces("application/json")
	public Response getRebootableInfo(
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("uploadrebootserviceinfo", "uploadRebootableInfo", uriInfo, headers, request);

		String page = "/dashboard/tools/rebooteditor.jsp";

		try {
			EntityResult result = buildRebootSelfServiceInfoResult();
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.INFO(this, e, "Update Reboot Self Service info execution failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/index.jsp", e);
		}

		return r.finish(output, callback, page);

	}

	private EntityResult buildRebootSelfServiceInfoResult() {
		List<String> serverList = RebootSelfServiceManager.getInstance().getServerList();
		Map<String, String> tenantNameMap = RebootSelfServiceManager.getInstance().getTenantNameMap();
		Map<String, String> tenantDlNamp = RebootSelfServiceManager.getInstance().getTenantDLMap();

		EntityResult result = new EntityResult(new ArrayList<Entity>());
		Entity info = new Entity("RebootSelfService", "rebootInfo", "rebootInfo");

		for (String server : serverList) {
			Entity sEntity = new Entity("RebootSelfService", "server", server);
			info.addChild("server", sEntity);
		}

		for (String tenant : tenantNameMap.keySet()) {
			Entity tEntity = new Entity("RebootSelfService", "tenant", tenant);
			tEntity.set("tenantName", tenantNameMap.get(tenant));
			tEntity.set("ownerDL", tenantDlNamp.get(tenant));
			info.addChild("tenant", tEntity);
		}

		result.setResult(info);
		result.setIndexTime(System.currentTimeMillis());
		return result;
	}

	/**
	 * Flip ironic network for asset
	 *
	 * @param assetId Path parameter: assetid
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	/*
	@GET
	@Path("ironic/vrf/{assetid}/flippingnetwork")
	@Produces("application/json")
	public Response flippingNetwork(@PathParam("assetid") final String assetId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("vrf", assetId, uriInfo, headers, request);
		if (!r.hasPermission(request, false)) {
			return r.finish(output, callback, "/dashboard/index.jsp");
		}
		try {
			Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(assetId);
			if (ironicNodeInfo != null) {
				try {
					String region = (String) ironicNodeInfo.get("region");
					Node node = (Node) ironicNodeInfo.get("node");
					if (node.getProperties() == null || !node.getProperties().isFlipVlan()) {
						throw new Exception("Not Ironic VRF node, operation abandon: " + assetId);
					}

					Map hostBinding = IronMan.getInstance().enableProvisioningNetwork(region, assetId);

					EntityResult result = new EntityResult();
					List<Entity> entities = new ArrayList<>();
					Entity entity = new Entity("IronicNode", "IronicNodeInfo", assetId);
					entity.set("assetid", assetId);
					entity.set("region", (String) ironicNodeInfo.get("region"));
					entity.set("node", JacksonUtil.toJSon(ironicNodeInfo.get("node")));
					entity.set("hostbinding", JacksonUtil.toJSon(hostBinding));
					entities.add(entity);
					result.setResult(entities);
					r.setResult(result);
					r.getStatus().setStatusCode(PaasStatus.OK);
					// Only json support
					output = "json";
				} catch (Exception e) {
					String errorMessage = "Failed to enable provison network, details:" + e.getMessage();
					LOG.ERROR(this, errorMessage);
					r.setStatusMessage(PaasStatus.ERROR, errorMessage);
				}
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "Not ironic node, operation abandon");
			}
			return r.finish(output, callback, "/dashboard/asset.jsp");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Enable Provisioning Network failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/asset.jsp", e);
		}
	}
*/
	/**
	 * Rollback ironic network for asset
	 *
	 * @param assetId Path parameter: assetid
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	/*
	@GET
	@Path("ironic/vrf/{assetid}/rollbacknetwork")
	@Produces("application/json")
	public Response rollbackNetwork(@PathParam("assetid") final String assetId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("vrf", assetId, uriInfo, headers, request);
		if (!r.hasPermission(request, false)) {
			return r.finish(output, callback, "/dashboard/index.jsp");
		}
		try {
			Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(assetId);
			if (ironicNodeInfo != null) {
				try {
					String region = (String) ironicNodeInfo.get("region");
					Node node = (Node) ironicNodeInfo.get("node");
					if (node.getProperties() == null || !node.getProperties().isFlipVlan()) {
						throw new Exception("Not Ironic VRF node, operation abandon: " + assetId);
					}

					Map hostBinding = IronMan.getInstance().disableProvisioningNetwork(region, assetId);

					EntityResult result = new EntityResult();
					List<Entity> entities = new ArrayList<>();
					Entity entity = new Entity("IronicNode", "IronicNodeInfo", assetId);
					entity.set("assetid", assetId);
					entity.set("region", (String) ironicNodeInfo.get("region"));
					entity.set("node", JacksonUtil.toJSon(ironicNodeInfo.get("node")));
					entity.set("hostbinding", JacksonUtil.toJSon(hostBinding));
					entities.add(entity);
					result.setResult(entities);
					r.setResult(result);
					r.getStatus().setStatusCode(PaasStatus.OK);
					// Only json support
					output = "json";
				} catch (Exception e) {
					String errorMessage = "Failed to disable provison network, details:" + e.getMessage();
					LOG.ERROR(this, errorMessage);
					r.setStatusMessage(PaasStatus.ERROR, errorMessage);
				}
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "Not ironic node, operation abandon");
			}
			return r.finish(output, callback, "/dashboard/asset.jsp");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Disable Provisioning Network failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/asset.jsp", e);
		}
	}
*/
	/**
	 * Get ironic vrf for asset
	 *
	 * @param assetId Path parameter: assetid
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	/*
	@GET
	@Path("ironic/vrf/{assetid}")
	@Produces("application/json")
	public Response getIronicVrfNode(@PathParam("assetid") final String assetId, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("vrf", assetId, uriInfo, headers, request);
		if (!r.hasPermission(request, false)) {
			return r.finish(output, callback, "/dashboard/index.jsp");
		}
		try {
			Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(assetId);
			if (ironicNodeInfo != null) {
				try {
					String region = (String) ironicNodeInfo.get("region");
					Node node = (Node) ironicNodeInfo.get("node");
					HostBinding hostBinding = IronMan.getInstance().findHostBinding(region, assetId);
					List<String> networks = new ArrayList<>();
					if (hostBinding != null) {
						List<SegmentBinding> segmentBindings = hostBinding.getSegmentBindings();
						if (segmentBindings != null && segmentBindings.size() > 0) {
							for (SegmentBinding segmentBinding : segmentBindings) {
								String networkId = segmentBinding.getNetworkId();
								if (StringUtils.isBlank(networkId)) {
									Segment segment = IronMan.getInstance().getSegment(region,
											segmentBinding.getSegmentId());
									if (segment != null) {
										networkId = segment.getNetworkId();
										segmentBinding.setNetworkId(networkId);
										try {
											String networkName = IronMan.getInstance().getRoutedNetworkById(region,
													networkId);
											networks.add(networkName);
										} catch (Exception e) {
										}
									}
								}
							}
						}
					}

					EntityResult result = new EntityResult();
					List<Entity> entities = new ArrayList<>();
					Entity entity = new Entity("IronicNode", "IronicNodeInfo", assetId);
					entity.set("assetid", assetId);
					entity.set("region", region);
					entity.set("vrf", Boolean.toString(node.getProperties().isFlipVlan()));
					entity.set("node", JacksonUtil.toJSon(node));
					entity.set("hostbinding", JacksonUtil.toJSon(hostBinding));
					entity.set("networks", JacksonUtil.toJSon(networks));

					entities.add(entity);
					result.setResult(entities);
					r.setResult(result);
					r.getStatus().setStatusCode(PaasStatus.OK);
					// Only json support
					output = "json";
				} catch (Exception e) {
					String errorMessage = "Failed to get ironic node information, details:" + e.getMessage();
					LOG.ERROR(this, errorMessage);
					r.setStatusMessage(PaasStatus.ERROR, errorMessage);
				}
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "Not Ironic node, operation abandon");
			}
			return r.finish(output, callback, "/dashboard/asset.jsp");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Disable Provisioning Network failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/asset.jsp", e);
		}
	}
*/
	/**
	 * Switch ironic vpc network for asset
	 *
	 * @param assetId Path parameter: assetid
	 * @param vpc Form parameter: vpc
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	/*
	@POST
	@Path("ironic/vrf/{assetid}/switchvpcnetwork")
	@Produces("application/json")
	public Response switchVpcNetwork(@PathParam("assetid") final String assetId, @FormParam("vpc") final String vpc,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("vrf", assetId, uriInfo, headers, request);
		if (!r.hasPermission(request, true)) {
			return r.finish(output, callback, "/dashboard/index.jsp");
		}
		try {
			Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(assetId);
			if (ironicNodeInfo != null) {
				try {
					String region = (String) ironicNodeInfo.get("region");
					Node node = (Node) ironicNodeInfo.get("node");
					if (node.getProperties() == null || !node.getProperties().isFlipVlan()) {
						throw new Exception("Not Ironic VRF node, operation abandon: " + assetId);
					}
					Map hostBinding = IronMan.getInstance().switchVpcNetwork(region, assetId, vpc);

					EntityResult result = new EntityResult();
					List<Entity> entities = new ArrayList<>();
					Entity entity = new Entity("IronicNode", "IronicNodeInfo", assetId);
					entity.set("assetid", assetId);
					entity.set("region", (String) ironicNodeInfo.get("region"));
					entity.set("node", JacksonUtil.toJSon(ironicNodeInfo.get("node")));
					entity.set("hostbinding", JacksonUtil.toJSon(hostBinding));
					entities.add(entity);
					result.setResult(entities);
					r.setResult(result);
					r.getStatus().setStatusCode(PaasStatus.OK);
					// Only json support
					output = "json";
				} catch (Exception e) {
					String errorMessage = "Failed to switch network, details:" + e.getMessage();
					LOG.ERROR(this, errorMessage);
					r.setStatusMessage(PaasStatus.ERROR, errorMessage);
				}
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "Not Ironic node, operation abandon");
			}
			return r.finish(output, callback, "/dashboard/asset.jsp");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Disable Provisioning Network failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/asset.jsp", e);
		}
	}
*/
//
//	@POST
//	@Path("ironic/{assetId}/reimage/{imageProfile}")
//	@Produces("application/json")
//	public Response reimageIronicNode(@PathParam("assetId") final String assetId,
//			@PathParam("imageProfile") final String imageProfile, @QueryParam("imageId") String imageId,
//			@QueryParam("bootFormat") String bootFormat, @QueryParam("fullFormat") String fullFormat,
//			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
//			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
//
//		EntityResponse r = new EntityResponse("ReimageIronicNode", assetId, uriInfo, headers, request);
//		if (!r.hasPermission(request, true)) {
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		try {
//			Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(assetId);
//			if (ironicNodeInfo != null) {
//				try {
//					String region = (String) ironicNodeInfo.get("region");
//
//					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId,
//							StateServer.SOURCE.DEFAULT);
//
//					Validate.isTrue((noderesult.getTotalNum() == 1),
//							String.format("NodeServer '%s' doesn't exist in CMS", assetId));
//
//					Entity nodeServer = noderesult.getSingle();
//					if (nodeServer == null) {
//						throw new Exception("No node server found by assetId: " + assetId);
//					}
//
//					if (!StringUtils.equalsIgnoreCase(nodeServer.get(StateConstants.ADMINSTATUS),
//							AdminStatus.SACHECK.name())) {
//						throw new Exception("Node server is not SACHECK: " + nodeServer.get("fqdn"));
//					}
//
//					Map server = IronMan.getInstance().reimageIronicNode(region, nodeServer.get("uuid"), imageProfile,
//							imageId, bootFormat, fullFormat);
//					if (server != null && server.containsKey("server")) {
//						Map serverDetail = (Map) server.get("server");
//						if (serverDetail.containsKey("adminPass")) {
//							serverDetail.remove("adminPass");
//						}
//					}
//
//					EntityResult result = new EntityResult();
//					List<Entity> entities = new ArrayList<>();
//					Entity entity = new Entity("IronicNode", "IronicNodeInfo", assetId);
//					entity.set("assetid", assetId);
//					entity.set("region", (String) ironicNodeInfo.get("region"));
//					entity.set("reimageResult", JacksonUtil.toJSon(server));
//					if(server.containsKey("fault")) {
//						entity.set("fault", JacksonUtil.toJSon(server.get("fault")));
//					}
//					if(server.containsKey("rawNovaRequestBody")) {
//						entity.set("rawNovaRequestBody", JacksonUtil.toJSon(server.get("rawNovaRequestBody")));
//					}
//					entities.add(entity);
//					result.setResult(entities);
//					r.setResult(result);
//					r.getStatus().setStatusCode(PaasStatus.OK);
//					// Only json support
//					output = "json";
//				} catch (Exception e) {
//					String errorMessage = "Failed to reimage, details: " + e.getMessage();
//					LOG.ERROR(this, e, errorMessage);
//					r.setStatusMessage(PaasStatus.ERROR, errorMessage);
//				}
//			} else {
//				r.setStatusMessage(PaasStatus.ERROR, "Not Ironic node, operation abandon");
//			}
//			return r.finish(output, callback, "/dashboard/asset.jsp");
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Reimage Ironic Node failed: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/asset.jsp", e);
//		}
//	}
//
//	@POST
//	@Path("ironic/{assetId}/reset-state/{targetState}")
//	@Produces("application/json")
//	public Response resetStateIronicNode(@PathParam("assetId") final String assetId,
//			@PathParam("targetState") final String targetState, @QueryParam("output") String output,
//			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//
//		EntityResponse r = new EntityResponse("ResetStateIronicNode", assetId, uriInfo, headers, request);
//		if (!r.hasPermission(request, true)) {
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		try {
//			Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(assetId);
//			if (ironicNodeInfo != null) {
//				try {
//					String region = (String) ironicNodeInfo.get("region");
//
//					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId,
//							StateServer.SOURCE.DEFAULT);
//
//					Validate.isTrue((noderesult.getTotalNum() == 1),
//							String.format("NodeServer '%s' doesn't exist in CMS", assetId));
//
//					Entity nodeServer = noderesult.getSingle();
//					if (nodeServer == null) {
//						throw new Exception("No node server found by assetId: " + assetId);
//					}
//
//					if (!StringUtils.equalsIgnoreCase(nodeServer.get(StateConstants.ADMINSTATUS),
//							AdminStatus.SACHECK.name())) {
//						throw new Exception("Node server is not SACHECK: " + nodeServer.get("fqdn"));
//					}
//
//					String resetStateResult = IronMan.getInstance().resetStateIronicNode(region, nodeServer.get("uuid"),
//							targetState);
//
//					EntityResult result = new EntityResult();
//					List<Entity> entities = new ArrayList<>();
//					Entity entity = new Entity("IronicNode", "IronicNodeInfo", assetId);
//					entity.set("assetid", assetId);
//					entity.set("region", (String) ironicNodeInfo.get("region"));
//					entity.set("resetStateResult", resetStateResult);
//					entities.add(entity);
//					result.setResult(entities);
//					r.setResult(result);
//					r.getStatus().setStatusCode(PaasStatus.OK);
//					// Only json support
//					output = "json";
//				} catch (Exception e) {
//					String errorMessage = "Failed to reset state, details: " + e.getMessage();
//					LOG.ERROR(this, errorMessage);
//					r.setStatusMessage(PaasStatus.ERROR, errorMessage);
//				}
//			} else {
//				r.setStatusMessage(PaasStatus.ERROR, "Not Ironic node, operation abandon");
//			}
//			return r.finish(output, callback, "/dashboard/asset.jsp");
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Reset state Ironic Node failed: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/asset.jsp", e);
//		}
//	}
//
//
//	@GET
//	@Path("ironic/{assetid}/compute")
//	@Produces("application/json")
//	public Response getComputeStatus(@PathParam("assetid") final String assetId, @QueryParam("output") String output,
//			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//
//		EntityResponse r = new EntityResponse("ComputeStatus", assetId, uriInfo, headers, request);
//		if (!r.hasPermission(request, false)) {
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		try {
//			Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(assetId);
//			if (ironicNodeInfo != null) {
//				try {
//					String region = (String) ironicNodeInfo.get("region");
//
//					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId,
//							StateServer.SOURCE.DEFAULT);
//
//					Validate.isTrue((noderesult.getTotalNum() == 1),
//							String.format("NodeServer '%s' doesn't exist in CMS", assetId));
//
//					Entity nodeServer = noderesult.getSingle();
//					if (nodeServer == null) {
//						throw new Exception("No node server found by assetId" + assetId);
//					}
//					Map server = IronMan.getInstance().getIronicCompute(region, nodeServer.get("uuid"),null);
//					EntityResult result = new EntityResult();
//					List<Entity> entities = new ArrayList<>();
//					Entity entity = new Entity("IronicNode", "IronicNodeInfo", assetId);
//					entity.set("assetid", assetId);
//					entity.set("region", (String) ironicNodeInfo.get("region"));
//					entity.set("compute", JacksonUtil.toJSon(server));
//					if(server.containsKey("fault")) {
//						entity.set("fault", JacksonUtil.toJSon(server.get("fault")));
//					}
//					entities.add(entity);
//					result.setResult(entities);
//					r.setResult(result);
//					r.getStatus().setStatusCode(PaasStatus.OK);
//					// Only json support
//					output = "json";
//				} catch (Exception e) {
//					String errorMessage = "Failed to get ironic compute, details:" + e.getMessage();
//					LOG.ERROR(this, errorMessage);
//					r.setStatusMessage(PaasStatus.ERROR, errorMessage);
//				}
//			} else {
//				r.setStatusMessage(PaasStatus.ERROR, "Not Ironic node, operation abandon");
//			}
//			return r.finish(output, callback, "/dashboard/asset.jsp");
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Get ironic compute failed: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/asset.jsp", e);
//		}
//	}
//
//	@GET
//    @Path("list/recent/faultyassets")
//    @Produces("application/json")
//    public Response getNewFaultyAssets(@QueryParam("startDate") final String startDate, @QueryParam("endDate") final String endDate, @Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
//
//        String output = "json";
//
//        final EntityResponse r = new EntityResponse("RecentFaultyAssets", null, uriInfo, headers, request);
//        List<Entity> entities = new ArrayList<>();
//
//        try {
//            List<String> lifeStatusDetails = AssetLifeManager.getInstance().getRecentFaultyAssets(startDate, endDate);
//            for(String asset : lifeStatusDetails) {
//                Entity entity = new Entity("RecentFaultyAssets", "get", asset);
//                entity.set("assetid", asset);
//                entities.add(entity);
//            }
//
//        } catch (Exception e) {
//            r.getStatus().setStatusCode(PaasStatus.ERROR);
//            r.getStatus().setMessage("Error happens in CMS query: " + e.getMessage());
//            return r.finish(output, null, null);
//        }
//
//        Entity entity = new Entity("RecentFaultyAsset", "list", startDate + "-" + endDate);
//        entities.add(entity);
//        EntityResult result = new EntityResult();
//        result.setResult(entities);
//        r.setResult(result);
//
//        r.getStatus().setStatusCode(PaasStatus.OK);
//        return r.finish(output, null, null);
//    }
//
//    @POST
//    @Path("bmc/reset/{fqdn}")
//    @Produces("application/json")
//    public Response resetBMC(@PathParam("fqdn") String fqdn, @Context HttpHeaders headers, @Context UriInfo uriInfo,
//            @Context HttpServletRequest hReq, @QueryParam("output") String output,
//            @QueryParam("callback") String callback) {
//        EntityResponse r = new EntityResponse("bmcReset", fqdn, uriInfo, headers, hReq);
//        String id = null;
//        String rackid = null;
//        Validate.notEmpty(fqdn, "FQDN or AssetID may not be empty");
//
//        if (!r.hasPermission(hReq, false)) {
//            return r.finish(output, callback, "/dashboard/index.jsp");
//        }
//        EntityResult result = null;
//        BMC bmc = null;
//        if (Validator.isAsset(fqdn)) {
//            result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
//                    "asset:" + fqdn.toLowerCase(), 1, false);
//            Validate.isTrue(result.getTotalNum() == 1, "Asset not found. " + fqdn);
//            Entity asset = result.getFirst();
//            rackid = asset.get(StateConstants.RACKID);
//            id = fqdn;
//            bmc = new BMC(rackid, id, asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
//                    asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
//        } else {
//            result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:" + fqdn, 1,
//                    false);
//            Validate.isTrue(result.getTotalNum() == 1, "NodeServer not found." + fqdn);
//            Entity nodeserver = result.getFirst();
//            id = nodeserver.get(StateConstants.ASSETID);
//            rackid = nodeserver.get(StateConstants.RACKID);
//            bmc = new BMC(rackid, id, nodeserver.get(StateConstants.MANUFACTURER), nodeserver.get(StateConstants.MAC),
//                    nodeserver.get(StateConstants.ETHMAC), null, nodeserver.get(StateConstants.BMC_IPADDRESS), null);
//        }
//
//        if (id == null || rackid == null || bmc == null) {
//            r.setStatusMessage(PaasStatus.ERROR, "Error happens during search for asset/server");
//            r.getStatus().setStatusCode(PaasStatus.OK);
//        }
//
//        EntityResult res = new EntityResult();
//        try {
//            boolean isReset = Boolean
//                    .valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCRESET));
//            r.setStatusMessage(PaasStatus.ERROR, "Success to send bmc reset operation");
//            Entity status = new Entity("bmcResetResult", null, null);
//            status.set("status", Boolean.toString(isReset));
//            res.setMetadata(status);
//            r.setResult(res);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//        } catch (Exception e) {
//            r.setStatusMessage(PaasStatus.ERROR, "Error happens during sending bmc reset operation");
//            r.getStatus().setStatusCode(PaasStatus.ERROR);
//            return r.finish(output, callback, "/dashboard/asset.jsp", e);
//        }
//
//        return r.finish(output, callback, null);
//    }
}

