package com.ebay.cloud.reparo.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Date;

import org.apache.commons.dbutils.handlers.MapListHandler;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.helpers.JobReport;
import com.ebay.cloud.reparo.helpers.PerformanceReport;
import com.ebay.cloud.reparo.messaging.WsmClient;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.ServletUtils;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.FormParam;
import javax.ws.rs.PathParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;
import javax.servlet.http.HttpServletRequest;

import org.apache.commons.lang.Validate;
import org.apache.commons.lang.StringUtils;

/**
 * Service status
 */
@SwaggerDefinition(tags = @Tag(name = "Status",
        description = "Reparo operational status and reports: TrustFabric self-test, performance metrics, job and reclamation reports, setting or clearing the status notification message, a test email, and API access volume."))
@Api(value = "/status", tags = "Status")
@Path ("/status")
public class Status {

    /**
     * Return the service status
     *
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Produces("application/json")
    public Response status(
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        PaasResponse r = new PaasResponse("status", null, uriInfo, headers, request);
        try {
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }

    /**
     * Verify that Reparo can call its protected status API using TrustFabric authentication.
     */
    @GET
    @Path("trustfabric-self-test")
    @Produces("application/json")
    public Response trustFabricSelfTest() {
        JSONObject result = new JSONObject();
        String url = PaasContext.getProperty("reparo.uri") + "/reparo/status";
        result.put("authentication", "TrustFabric");
        result.put("target", url);

        try {
            String tfToken = DefaultPerfromRequest.getTrustFabricToken();
            if (StringUtils.isBlank(tfToken)) {
                result.put("success", false);
                result.put("message", "TrustFabric token is unavailable");
                return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(result.toString()).build();
            }

            String response = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null, null,
                    null, "Bearer " + tfToken, null, NetworkUtil.CHECK_TIMEOUT, false);
            if (StringUtils.isBlank(response)) {
                result.put("success", false);
                result.put("message", "Reparo rejected the TrustFabric self-call or returned no response");
                return Response.status(Response.Status.UNAUTHORIZED).entity(result.toString()).build();
            }

            result.put("success", true);
            result.put("response", JSONObject.fromObject(response));
            return Response.ok(result.toString()).build();
        } catch (Exception e) {
            LOG.ERROR(this, e, "TrustFabric self-test failed: " + url);
            result.put("success", false);
            result.put("message", e.getMessage());
            return Response.serverError().entity(result.toString()).build();
        }
    }

    /**
     * Generate a performance report for this server.
     *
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
    @Path("performance")
    @Produces("application/json")
    public Response performance(
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("performance",
            null, uriInfo, headers, request);
        try {
            PerformanceReport performance = new PerformanceReport();
            Entity report = performance.getReport();
            r.setResult(new EntityResult(report));
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Job report failure: " + uriInfo.getPath());
            return r.finish("json", callback, null);
        }
        return r.finish("json", callback, null);
    }

    /**
     * Generate job report details for all pools.
     *
     * @param filter  The job or Reserved Resource for which JobReport should be generated in particular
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
    @Path("jobreport")
    @Produces("application/json")
    public Response jobReportAll(
    	@QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("jobReportAll", 
            null, uriInfo, headers, request);
        r.setFilter(filter);
        try {
            JobReport report = new JobReport(r.getSource(), null, false);
            report.buildReport(filter);
            Entity entity = report.getReport();
            r.setResult(new EntityResult(entity));
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Job report failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/jobreport.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/jobreport.jsp");
    }

    /**
     * Generate reclamation report.
     *
     * @param filter   Filter the jobs based on the condition
     * @param removedups Remove the duplicate targets from the result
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
    @Path("reclamationreport")
    @Produces("application/json")
    public Response reclamationreport(
        @QueryParam("filter") String filter,
        @QueryParam("removedups") String removedups,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("reclamationreport",
            null, uriInfo, headers, request);
        try {
            Entity report = null;
            EntityResult reclamationReport = null;
            CacheManager cache = CacheManager.getInstance();
            if (cache.isRunning() && (Entity)cache.get("reclamationreport") != null) {
                report = (Entity)cache.get("reclamationreport");
                r.setResult(new EntityResult(report));
                r.getStatus().setStatusCode(PaasStatus.OK);
                LOG.DEBUG(this, "JobReport served from cache.");
            } else {
                if (StringUtils.isNotBlank(filter)) {
                    JobReport jobreport = new JobReport(r.getSource(), null, false);
                    reclamationReport = jobreport.reclamationReport(filter, ServletUtils.parseBoolean(removedups));
                    cache.set("reclamationreport", report, CacheManager.REPORT_TIMEOUT);
                    r.setResult(reclamationReport);
                    r.getStatus().setStatusCode(PaasStatus.OK);
                } else {
                    r.setResult(new EntityResult());
                    r.getStatus().setStatusCode(PaasStatus.OK);
                }
                LOG.DEBUG(this, "JobReport not served from cache.");
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Job report failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/jobreport.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/reclamationreport.jsp");
    }

    
    
    /**
     * Notify users of the dashboard to an error/issue.
     *
     * @param message  The message to alert users with.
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
    @Path("notify")
    @Produces("application/json")
    public Response notify(
        @FormParam("message") final String message,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        PaasResponse r = new PaasResponse("notify", null, uriInfo, headers, request);
        try {
            if (!r.hasPermission(request, true)) {
                return r.finish(callback);
            }

            if (StringUtils.isBlank(message)) {
                PaasContext.clearStatus(PaasContext.NOTIFY);
            } else {
                LOG.INFO(this, "Notification set to: " + message);
                PaasContext.setStatus(PaasContext.NOTIFY, message);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Notify failed: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }

    /**
     * Send a test email to the authenticated user (for SMTP connectivity testing)
     *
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
    @Path("emailtest")
    @Produces("application/json")
    public Response notify(
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        PaasResponse r = new PaasResponse("emailtest", null, uriInfo, headers, request);
        try {
            if (!r.hasPermission(request, false)) {
                return r.finish(callback);
            }

            EmailClient client = EmailClient.getInstance();
            client.sentInternalText("Reparo Email Test",
                "Reparo test email message from status request.",
                r.getUser() + PaasContext.getProperty("ctx.mail.signature"));
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Email test failed: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
//
//    /**
//     * Checks the health of a given mysql host by FQDN
//     *
//     * @param fqdn
//     * @param callback
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @return the json status object
//     */
//    @GET
//    @Path("mysqlhealth/{mysqlFqdn}")
//    @Produces("application/json")
//    public Response checkMysqlHostHealth(
//    		@PathParam("mysqlFqdn") String fqdn,
//    		@QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//
//    	PaasResponse r = new PaasResponse("mysqlcheck", null, uriInfo, headers, request);
//        if (fqdn == null || StringUtils.isBlank(fqdn)) {
//        	return r.finish("FQDN cannot be null", callback, "/index.jsp");
//        }
//    	try {
//    		r.getStatus().setMessage(PaasContext.getStatus(fqdn,"UP"));
//    		r.getStatus().setStatusCode(PaasStatus.OK);
//        } catch (Exception e) {
//        	LOG.ERROR(this, e, "Mysql health check failed: "+uriInfo.getPath());
//        	return r.finish(callback, e);
//        }
//
//    	return r.finish(callback);
//    }

    /**
     * Report API access volume from reparo_user_login, grouped by account and URI.
     * Useful for identifying high-frequency callers that may need rate limiting.
     *
     * @param accountId  Optional: filter by login_user (exact match)
     * @param uriFilter  Optional: filter by URI substring (maps to query param "uri")
     * @param fromDate   Optional: start date inclusive, format yyyy-MM-dd
     * @param toDate     Optional: end date inclusive, format yyyy-MM-dd
     * @param limit      Optional: max rows to return (default 200, max 1000)
     * @param callback   The JSON callback method for JSONP (optional)
     * @param headers    Raw HTTP headers for the request
     * @param request    The HTTP servlet request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return JSON access-volume report ordered by request_count DESC
     */
    @GET
    @Path("api-access-volume")
    @Produces("application/json")
    public Response trackApiResponse(
        @QueryParam("accountId") String accountId,
        @QueryParam("uri") String uriFilter,
        @QueryParam("fromDate") String fromDate,
        @QueryParam("toDate") String toDate,
        @QueryParam("limit") String limit,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("api-access-volume",
            null, uriInfo, headers, request);
        try {
            int rowLimit = 200;
            if (StringUtils.isNotBlank(limit)) {
                try { rowLimit = Math.min(Math.max(Integer.parseInt(limit.trim()), 1), 1000); }
                catch (NumberFormatException ignore) {}
            }

            StringBuilder sql = new StringBuilder(
                "SELECT login_user, uri, COUNT(*) AS request_count, " +
                "MIN(date_created) AS first_seen, MAX(date_created) AS last_seen " +
                "FROM reparo_user_login WHERE 1=1");
            List<Object> params = new ArrayList<Object>();

            if (StringUtils.isNotBlank(accountId)) {
                sql.append(" AND login_user = ?");
                params.add(accountId.trim());
            }
            if (StringUtils.isNotBlank(uriFilter)) {
                sql.append(" AND uri LIKE ?");
                params.add("%" + uriFilter.trim() + "%");
            }
            if (StringUtils.isNotBlank(fromDate)) {
                sql.append(" AND date_created >= ?");
                params.add(fromDate.trim() + " 00:00:00");
            }
            if (StringUtils.isNotBlank(toDate)) {
                sql.append(" AND date_created <= ?");
                params.add(toDate.trim() + " 23:59:59");
            }
            sql.append(" GROUP BY login_user, uri ORDER BY request_count DESC LIMIT ?");
            params.add(rowLimit);

            List<Map<String, Object>> rows = DBAccess.query(
                new MapListHandler(), sql.toString(), params.toArray());

            Entity report = new Entity(Entity.REPORTS_SERVICE, "apiaccessreport", "*");
            List<Entity> entries = new ArrayList<Entity>();
            long grandTotal = 0;
            if (rows == null) {
                rows = new ArrayList<Map<String, Object>>();
            }
            for (Map<String, Object> row : rows) {
                String acc   = row.get("login_user")    == null ? "" : String.valueOf(row.get("login_user"));
                String path  = row.get("uri")           == null ? "" : String.valueOf(row.get("uri"));
                String count = row.get("request_count") == null ? "0" : String.valueOf(row.get("request_count"));
                Entity e = new Entity(Entity.REPORTS_SERVICE, "access", acc + "|" + path);
                e.set("account", acc);
                e.set("uri", path);
                e.set("requestCount", count);
                e.set("firstSeen", row.get("first_seen")  == null ? "" : String.valueOf(row.get("first_seen")));
                e.set("lastSeen",  row.get("last_seen")   == null ? "" : String.valueOf(row.get("last_seen")));
                entries.add(e);
                try { grandTotal += Long.parseLong(count); } catch (NumberFormatException ignore) {}
            }
            report.addChildren("accessEntries", entries);
            report.set("totalRows", Integer.toString(rows.size()));
            report.set("grandTotalRequests", Long.toString(grandTotal));

            r.setResult(new EntityResult(report));
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "API access volume report failure: " + uriInfo.getPath());
            return r.finish("json", callback, null, e);
        }
        return r.finish("json", callback, null);
    }
}



