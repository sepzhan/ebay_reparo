package com.ebay.cloud.reparo.api.v2;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.spc.smartConsole.SmartConsoleConstants;
import com.ebay.cloud.reparo.spc.smartConsole.SmartConsoleSession;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.FileUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.hazelcast.cache.HazelcastCacheManager;
import edu.emory.mathcs.backport.java.util.Collections;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

import javax.annotation.PostConstruct;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.websocket.*;
import javax.websocket.server.PathParam;
import javax.websocket.server.ServerEndpoint;
import javax.ws.rs.*;
import javax.ws.rs.core.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;

@Path("/smartproxy")
public class SmartProxy {

    @POST
    @Path("/connect")
    @Produces(MediaType.APPLICATION_JSON)
    public Response openSession(@RequestBody String assetId,
                       @QueryParam("output")String output,
                       @QueryParam("callback") String callback,
                       @Context final HttpHeaders headers,
                       @Context HttpServletRequest request,
                       @Context HttpServletResponse response,
                       @Context final UriInfo uriInfo) throws IOException {
        EntityResponse r = new EntityResponse("SmartProxy", assetId, uriInfo,
                headers, request);
        if (!r.hasPermission(request,false)) {
            return Response.status(Response.Status.FORBIDDEN).entity("You don't have the appropriate permission.").build();
        }
        //setup session id
        String uniqueID = UUID.randomUUID().toString();
        String sessionId = SmartConsoleConstants.SMART_PROXY_CHANNEL_PREFIX + uniqueID;
        String rackId = StateServer.getInstance().rackOnAsset(assetId);
        BMC.BMCFade bmcFade = HeatMapUtil.loadAssetBMC(assetId);
        if(bmcFade==null){
            return Response.status(Response.Status.BAD_REQUEST).entity("Asset's BMC information is unknown").build();
        }

        String lomValidation = checkLomIpValidity(bmcFade,rackId);
        if(StringUtils.isNotBlank(lomValidation)){
            response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.getWriter().print(lomValidation);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(lomValidation).build();
        }
        SmartConsoleSession smartConsoleSession = new SmartConsoleSession(sessionId, bmcFade);
        smartConsoleSession.startListeningCommand();
        JSONObject result = new JSONObject();
        result.put("result","Connection to "+bmcFade.getLomIp()+" is established \n" +
                "sessionId "+sessionId);
        result.put("channelId",sessionId);

        return Response.status(Response.Status.OK).entity(result).build();
    }

    private String checkLomIpValidity(BMC.BMCFade bmcFade, String rackId){
        if(StringUtils.isBlank(bmcFade.getBmc().getLOMIP())){
            LOG.INFO(this,"Lom is not present in CMS, try DHCP CGI");
            try {
                LOG.INFO(this,"Lom is not present in CMS, try DHCP CGI");
                JSONObject lom = DHCPSPCIntegrationService.getInstance().findIpByDhcpCgi(bmcFade.getBmc(),rackId, bmcFade.getMac());
                if(lom!=null&&lom.containsKey("ip")){
                    bmcFade.getBmc().setLomIp(lom.getString("ip"));
                    bmcFade.getBmc().setLomfqdn(lom.getString("hostname"));
                    LOG.INFO(this,"Lom ip has been found from DHCP CGI :"+lom.getString("ip"));
                    return "";
                }else{
                    LOG.INFO(this,"Failed to read lom from DHCP CGI, close session.");
                    return "Failed to read lom from DHCP CGI, close session.";
                }
            } catch (Exception e) {
                LOG.INFO(this,"Failed to read lom from DHCP CGI, close session.");
                return "Failed to read lom from DHCP CGI, close session.";
            }
        }else{
            return "";
        }
    }

    @POST
    @Path("/execute")
    @Produces(MediaType.APPLICATION_JSON)
    public Response sendCommand(
                            @RequestBody String body,
                            @QueryParam("output")String output,
                            @QueryParam("callback") String callback,
                            @Context final HttpHeaders headers,
                            @Context HttpServletRequest request,
                            @Context HttpServletResponse response,
                            @Context final UriInfo uriInfo){
        EntityResponse r = new EntityResponse("SmartProxy", "", uriInfo,
                headers, request);
        if (!r.hasPermission(request, false)) {
            return Response.status(Response.Status.FORBIDDEN).entity("You don't have the appropriate permission.").build();
        }

        JSONObject cmdJson = JacksonUtil.readValue(body,JSONObject.class);
        String sessionId = cmdJson.get("sessionId").toString();
        String cmd = cmdJson.get("command").toString();
        SmartConsoleSession session = (SmartConsoleSession) SmartConsoleSession.sessionCache().get(sessionId);
        if(session!=null){
            session.getInputStream().add(cmd);
            SmartConsoleSession.sessionCache().put(sessionId,session);
            return Response.status(Response.Status.OK).build();
        }else{
            return Response.status(Response.Status.NOT_FOUND).entity("Please start a session first").build();
        }
    }

    @GET
    @Path("/readOutput")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getOutput(@QueryParam("sessionId") String sessionId,
                              @QueryParam("output")String output,
                              @QueryParam("callback") String callback,
                              @Context final HttpHeaders headers,
                              @Context HttpServletRequest request,
                              @Context HttpServletResponse response,
                              @Context final UriInfo uriInfo){
        EntityResponse r = new EntityResponse("SmartProxy", sessionId, uriInfo,
                headers, request);
        if (!r.hasPermission(request, false)) {
            return Response.status(Response.Status.FORBIDDEN).entity("You don't have the appropriate permission.").build();
        }

        SmartConsoleSession session = (SmartConsoleSession) SmartConsoleSession.sessionCache().get(sessionId);
        if (session != null) {
            if (session.getOutputStream().size() > 0) {
                List<String> outputs = session.getOutputStream();
                session.setOutputStream(Collections.synchronizedList(new ArrayList()));
                session.refreshLastReadTimeStamp();
                SmartConsoleSession.sessionCache().put(sessionId, session);
                return Response.status(Response.Status.OK).entity(outputs).build();
            }
            return Response.status(Response.Status.OK).entity(new ArrayList<String>()).build();
        }else{
            return Response.status(Response.Status.NOT_FOUND).build();
        }
    }

    @POST
    @Path("/close")
    public Response closeSession(@RequestBody String sessionId,
                             @QueryParam("output")String output,
                             @QueryParam("callback") String callback,
                             @Context final HttpHeaders headers,
                             @Context HttpServletRequest request,
                             @Context HttpServletResponse response,
                             @Context final UriInfo uriInfo){
        EntityResponse r = new EntityResponse("SmartProxy", sessionId, uriInfo,
                headers, request);
        if (!r.hasPermission(request, false)) {
            return Response.status(Response.Status.FORBIDDEN).entity("You don't have the appropriate permission.").build();
        }

        SmartConsoleSession session = (SmartConsoleSession) SmartConsoleSession.sessionCache().get(sessionId);
        if(session!=null){
            session.stopSession();
            SmartConsoleSession.sessionCache().put(sessionId,session);
            return Response.status(Response.Status.OK).build();
        }else{
            return Response.status(Response.Status.NOT_FOUND).build();
        }
    }
}

