package com.ebay.cloud.reparo.api;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.ByteArrayOutputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.DateFormat;
import java.text.DecimalFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPOutputStream;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.peers.PeersManager;
import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

import com.ebay.cloud.reparo.ipmi.IPMIOperationAudit;
import com.ebay.cloud.reparo.util.*;
import net.sf.json.JSONArray;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.UnpingableC3VMRecordsManager;
import com.ebay.cloud.reparo.db.UnpingableC3VMRecordsManager.VMRecord;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaults;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO.FaultComponent;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.index.AltusIndex;
import com.ebay.cloud.reparo.index.DiagnosticsIndex;
import com.ebay.cloud.reparo.index.DiscoveryIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.MessagingIndex;
import com.ebay.cloud.reparo.index.SearchComparable;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.ipmi.IPMIStatus;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeAccess;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.rebootservice.RebootSelfServiceManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager.StatusDetailLevel;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonArray;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.multisku.SKUHelper;

/**
 * Search APIs
 */
@Path ("/search")
@SwaggerDefinition(tags = @Tag(name = "Search",
        description = "Search and reporting across assets, servers, VMs and instances: typeahead/grep, LOM/hardware/warm-cache status, GPU and idle-power reports, vCenter/ESX views and job design summaries."))
@Api(value = "/search", tags = "Search")
public class Search {

    /**
     * Search the in-memory typeahead query index.
     *
     * @param query  The typeahead terms to search for.
     * @param filter   Assets to filter on in ui (optional).
     * @param limit   The maximum number of results to return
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
    @Path("typeahead/{query}")
    @Produces("application/json")
    public Response typeahead(
        @PathParam("query") final String query,
        @QueryParam("filter") String filter,
        @DefaultValue("50") @QueryParam("limit") int limit,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("typeahead", query, uriInfo, headers, request);
        if (StringUtils.isNotBlank(filter)) {
            r.setFilter(filter);
        }
        try {
            if (!StringUtils.isBlank(query)) {
                String q = query.trim().replaceAll(" +", " ").toLowerCase();
                while (q.endsWith(".") || q.endsWith(",")) {
                    q = q.substring(0, q.length() - 1);
                }

                if (Validator.isLocation(q.toUpperCase())) {
                    q = Validator.getRack(q.toUpperCase());
                    if (q != null) {
                        q = q.toLowerCase();
                    }
                }


                HashMap<String, String> map = new HashMap<String, String>();
                EntityResult result = IndexManager.getInstance().find(r.getSource(),
                    q, limit, true);
                r.setLabel(q);
                if ((result != null) &&
                    (result.getResult() != null) &&
                    (result.getResult().size() > 0)) {
                    List<Entity> resultList = new ArrayList<Entity>();
                    for (Entity e : result.getResult()) {
                        map.put(e.getName(), e.getName());
                        resultList.add(e);
                    }

                    EntityResult fresult = new EntityResult(resultList);
                    fresult.setIndexTime(result.getIndexTime());
                    r.setResult(fresult);
                    r.getStatus().setStatusCode(PaasStatus.OK);
                    return r.finish(callback);
                } else {
                    for (String source : PaasContext.getListProperty("indexer.sources")) {
                        if (source.equals(r.getSource())) {
                            continue;
                        }
                        result = IndexManager.getInstance().find(source, q, limit, true);
                        if ((result != null) &&
                            (result.getResult() != null) &&
                            (result.getResult().size() > 0)) {
                            List<Entity> resultList = new ArrayList<Entity>();
                            for (Entity e : result.getResult()) {
                                map.put(e.getName(), e.getName());
                                resultList.add(e);
                            }

                            EntityResult fresult = new EntityResult(resultList);
                            fresult.setIndexTime(result.getIndexTime());
                            r.setResult(fresult);
                            r.getStatus().setStatusCode(PaasStatus.OK);
                            return r.finish(callback);
                        }
                    }
                }
            }
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(callback, e);
        }

        return r.finish(callback);
    }

//	/**
//	 * Grep through the reparo.log for the query specified within previous hour
//	 * relative to current timestamp.
//	 *
//	 * @param query
//	 *            The string to grep for in the logs.
//	 * @param headers
//	 * @param uriInfo
//	 * @response.representation.200.mediaType application/json
//	 * @return the json status object
//	 */
//	@GET
//	@Path("grephourly/{query}")
//	@Produces("application/json")
//	public Response grepHourly(@PathParam("query") final String query, @Context UriInfo uriInfo) {
//		StringBuffer stringBuffer = new StringBuffer();
//		File[] logs = Logger.getReparoLogFiles(null);
//		Integer recentDays = 1;
//		if (logs != null && logs.length > 0) {
//			int leftDays = logs.length;
//			for (File file : logs) {
//				if (recentDays != null && recentDays > 0 && recentDays < logs.length) {
//					if (leftDays > recentDays) {
//						leftDays--;
//						continue;
//					}
//				}
//				grepHourly(file.getAbsolutePath(), query, stringBuffer, uriInfo);
//				leftDays--;
//			}
//		}
//		return Response.status(PaasStatus.OK).entity(stringBuffer.toString()).build();
//	}

    /*
	private void grepHourly(String path, final String query, StringBuffer buf, UriInfo uriInfo) {
		BufferedReader is = null;
		BufferedReader ie = null;
		try {
			if (!StringUtils.isBlank(query)) {
				String q = URLDecoder.decode(query.trim());
				q = StringUtils.replace(q, "[", "\\[");
				q = StringUtils.replace(q, "]", "\\]");
				while (q.endsWith(".") || q.endsWith(","))
					q = q.substring(0, q.length() - 1);

				String[] cmd = { "grep", q, path };
				Process p = Runtime.getRuntime().exec(cmd);
				is = new BufferedReader(new InputStreamReader(p.getInputStream()));

				String line;
				int maxLen = PaasContext.getIntProperty("log.grep.buffer.length", 204800);
				Date start = getRange("start");
				Date end = getRange("end");

				while ((line = is.readLine()) != null && buf.length() < maxLen) {
					String tempextDate = line.substring(0, line.indexOf("[EROR]"));
					String extDate = tempextDate.substring(0, tempextDate.lastIndexOf(".")).replace(".", "");
					DateFormat dateFormat = new SimpleDateFormat("yyyyMMddHHmmss");
					Date parsedDate = dateFormat.parse(extDate);
					if (parsedDate.after(start) && parsedDate.before(end)) {
						buf.append(line);
						buf.append("\n");
					} else {
						continue;
					}
				}
				buf.append("\n");
				return;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Hourly Grep failure: " + uriInfo.getPath());
		} finally {
			try {
				if (is != null) {
					is.close();
				}
			} catch (Exception ioe) {
				// ignore
			}

			try {
				if (ie != null) {
					ie.close();
				}
			} catch (Exception ioe) {
				// ignore
			}
		}
		return;
	}
	*/

	public Date getRange(String range) throws ParseException {
		Calendar c = Calendar.getInstance();
		int add = 0;
		if (StringUtils.equals(range, "start")) {
			add = -1;
		}
		c.add(Calendar.HOUR_OF_DAY, add);
		c.set(Calendar.MINUTE, 0);
		c.set(Calendar.SECOND, 0);
		Date modifiedDate = c.getTime();

		DateFormat dateFormat = new SimpleDateFormat("yyyyMMddHHmmss");
		return dateFormat.parse(dateFormat.format(modifiedDate));
	}


    /**
     * Property name for the grep output budget (shared by stdout and stderr,
     * in chars) consulted by {@link #grep(String, String, StringBuffer, UriInfo)}.
     * Resurrects the default modeled by the disabled {@code grepHourly} above.
     *
     * Default sized against an assumed ~32 active peers and ~3 concurrent
     * /v2/log/grepall callers (Log.MAX_GREPALL_THREADS), since /v2/log/grepall
     * holds one full buffer per peer on the aggregating node at once:
     * 5MB chars * 2 bytes/char (Java String is UTF-16) * 32 * 3 =~ 960MB,
     * a small fraction of the 23GB prod heap. The peer count is an assumption,
     * not a measured value - confirm the real fleet size via
     * GET /v2/cluster/peers (activePeers) and revisit this default if it's
     * materially larger than 32.
     */
    private static final String GREP_BUFFER_LENGTH_PROPERTY = "log.grep.buffer.length";
    private static final int DEFAULT_GREP_BUFFER_LENGTH = 5242880;

    private static int getGrepBufferLimit() {
        return PaasContext.getIntProperty(GREP_BUFFER_LENGTH_PROPERTY, DEFAULT_GREP_BUFFER_LENGTH);
    }

    /**
     * Grep through the reparo.log for the query specified.
     *
     * @param query  The string to grep for in the logs.
     * @param uriInfo
	 * @param recentDays Optional query parameter: days
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
	@GET
	@Path("grep/{query}")
	@Produces("application/json")
	public Response grep(@PathParam("query") final String query, @QueryParam("days") final Integer recentDays,
			@Context UriInfo uriInfo) {
		StringBuffer stringBuffer = new StringBuffer();
		AtomicLong trueTotalChars = new AtomicLong(0);
		File[] logs = Logger.getReparoLogFiles(null);
		if (logs != null && logs.length > 0) {
			int leftDays = logs.length;
			for (File file : logs) {
				if (recentDays != null && recentDays > 0 && recentDays < logs.length) {
					if(leftDays > recentDays) {
						leftDays--;
						continue;
					}
				}
				grep(file.getAbsolutePath(), query, stringBuffer, trueTotalChars, uriInfo);
				leftDays--;
			}
		}
		int limit = getGrepBufferLimit();
		int returnedChars = stringBuffer.length();
		boolean truncated = returnedChars >= limit;
		// droppedChars is 0 (or a few bytes negative, from per-file stdout/stderr
		// separator newlines that aren't matched content) whenever nothing was
		// truncated - truncated=false is the real signal there, not this value.
		long droppedChars = trueTotalChars.get() - returnedChars;
		// Logged unconditionally (not just on truncation) so the real drop
		// distribution across real queries can be mined from reparo.log later
		// to size log.grep.buffer.length from data instead of a guess.
		LOG.INFO(this, "grep result size: query=" + query + " days=" + recentDays
				+ " returnedChars=" + returnedChars + " droppedChars=" + droppedChars
				+ " truncated=" + truncated);
		if (truncated) {
			stringBuffer.append("\n[RESULT TRUNCATED: output exceeded ")
					.append(limit)
					.append(" chars, ")
					.append(droppedChars)
					.append(" chars dropped - narrow your query or day range]");
		}
		return Response.status(PaasStatus.OK).entity(stringBuffer.toString()).build();
	}

    private void grep(String path, final String query, StringBuffer buf, UriInfo uriInfo) {
        grep(path, query, buf, new AtomicLong(0), uriInfo);
    }

    private void grep(String path, final String query, StringBuffer buf, AtomicLong trueTotalChars, UriInfo uriInfo) {
		BufferedReader is = null;
        BufferedReader ie = null;
        try {
            if (!StringUtils.isBlank(query)) {
	            	String q = URLDecoder.decode(query.trim());
	            	int limit = getGrepBufferLimit();

                // Use fixed-string grep and preserve trailing characters.
                // This keeps "xxx" and "xxx." as two distinct queries.
                String[] cmd = { "grep", "-a", "-F", "--", q, path};
                Process p = Runtime.getRuntime().exec(cmd);
                is = new BufferedReader(new InputStreamReader(p.getInputStream()));
                ie = new BufferedReader(new InputStreamReader(p.getErrorStream()));

                // Keep reading to EOF and counting the true size even past the
                // cap (bounded memory - only a counter, nothing extra stored)
                // instead of stopping dead, so truncated queries still report
                // their real match volume rather than just ">= limit".
                String line;
                while ((line = is.readLine()) != null) {
                    trueTotalChars.addAndGet(line.length() + 1);
                    if (buf.length() < limit) {
                        buf.append(line);
                        buf.append("\n");
                    }
                }
                buf.append("\n");
                while (ie.ready() && (line = ie.readLine()) != null) {
                    trueTotalChars.addAndGet(line.length() + "ERROR: \n".length());
                    if (buf.length() < limit) {
                        buf.append("ERROR: ");
                        buf.append(line);
                        buf.append("\n");
                    }
                }
                return;
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Grep failure: " + uriInfo.getPath());
        } finally {
            try {
                if (is != null) {
                    is.close();
                }
            } catch (Exception ioe) {
                //ignore
            }

            try {
                if (ie != null) {
                    ie.close();
                }
            } catch (Exception ioe) {
                //ignore
            }
        }
        return;
    }

    /**
     * Savelist rendering via the in-memory typeahead query index lookup of each
     * cookie value.
     *
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("savelist")
    @Produces("application/json")
    public Response savelist(
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("savelist", null, uriInfo, headers, request);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, "/dashboard/savelist.jsp");
            }

            String sl = ServletUtils.getCookie(request, "sl-reparo");
            if (!StringUtils.isBlank(sl)) {
                List<Entity> results = new ArrayList<Entity>();
                StringBuffer cookie = new StringBuffer();
                sl = URLDecoder.decode(sl, "UTF-8");
                for (String item : StringUtils.split(sl, '^')) {
                    String[] parts = StringUtils.split(item, '=');
                    if (parts.length == 2) {
                        String part = URLDecoder.decode(parts[0], "UTF-8");
                        part = part.trim().replaceAll(" +", " ").toLowerCase();
                        EntityResult subresult = IndexManager.getInstance().find(r.getSource(), part, 5, true);
                        if (subresult != null && subresult.getTotalNum() >= 1) {
                            results.addAll(subresult.getResult());
                            if (cookie.length() > 0) {
                                cookie.append('^');
                            }
                            cookie.append(item);
                        }
                    }
                }

                if (cookie.length() > 0) {
                    ServletUtils.setCookie(response, "sl-reparo",
                        URLEncoder.encode(cookie.toString(), "UTF-8"), 730);
                }

                Collections.sort(results, new SearchComparable());
                r.setResult(new EntityResult(results));
            }
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Savelist failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/savelist.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/savelist.jsp");
    }

//    /**
//     * Typeahead query index lookup of type racks and
//     * an scan based on the fault (i.e. 'Maintenance')
//     *
//     * @param type   Rack status to search: Maintenance
//     * @param filter   Assets to filter on in ui (optional).
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param response
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("racks/{type}")
//    @Produces("application/json")
//    public Response searchRacks(
//        @PathParam("type") final String type,
//        @QueryParam("filter") String filter,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context HttpServletResponse response,
//        @Context UriInfo uriInfo)
//    {
//        EntityResponse r = new EntityResponse("searchRacks",
//            "rack*" + type, uriInfo, headers, request);
//        r.setFilter(filter);
//        try {
//            Validate.notEmpty(type, "The search type may not be empty.");
//
//            if (!IndexManager.getInstance().hasIndex(r.getSource(),
//                IndexManager.TYPEAHEAD_INDEX)) {
//                r.getStatus().setStatusCode(PaasStatus.ERROR);
//                r.getStatus().setMessage("The search index is currently offline.");
//                return r.finish(output, callback, "/dashboard/faultyrack.jsp");
//            }
//
//            r.setResult(IndexManager.getInstance().find(r.getSource(), "rack*"+type, 10000, true));
//            r.getStatus().setStatusCode(PaasStatus.OK);
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Rack search failure: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/faultyrack.jsp");
//        }
//
//        return r.finish(output, callback, "/dashboard/faultyrack.jsp");
//    }

    static class ValueComparator<K extends Comparable<K>, V extends List> implements Comparator<K> {

        Map<K, V> map;

        public ValueComparator(Map<K, V> base) {
            this.map = base;
        }

        @Override
        public int compare(K o1, K o2) {
             if(map.get(o2).size() - map.get(o1).size() != 0) return map.get(o2).size() - map.get(o1).size();
             return o1.compareTo(o2);
        }
    }

    /**
     * Get recurring assets
     *
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param response Request parameter
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("recurring")
    @Produces("application/json")
    public Response searchRecurring(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context HttpServletResponse response,
            @Context UriInfo uriInfo)
   {
        EntityResponse r = new EntityResponse("searchRecurringAssets",
                "searchRecurringAssets" , uriInfo, headers, request);
        String page = "/dashboard/recurring.jsp";
        Map<String, Integer> reasonMap = new HashMap<String, Integer>();
        Map<String, List<Entity>> assetMap = new HashMap<String, List<Entity>>();
        int ticketsNum = 0;
        int recurringDay = PaasContext.getIntProperty("faulty.asset.recurring.day", 3);
        try {

            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TICKETS_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, page);
            }
            EntityResult result = IndexManager.getInstance().tickets(r.getSource());

            for(Entity e : result.getResult()) {
                if(e == null) {
                    continue;
                }
                try {
                    String id = e.get("id");
                    String assetid = e.getName();
                    String healthStatus = null;
    				try {
    					healthStatus = StateServer.getInstance().getAssetHealthState(assetid);
    				}catch(Exception ignore) {}
    				if(healthStatus==null) {
    					continue;
    				}
                    if((id.startsWith("SASRV")|| SnowClient.isSnowSCTicket(id)) && assetid.startsWith("ASSET")) {
                        ticketsNum++;
                        if("Closed".equals(e.get("status")) || "Resolved".equals(e.get("status"))){
                            String resolution = e.get("resolution");
                            if(StringUtils.isBlank(resolution)) {
                                resolution = "";
                            }
                            if(reasonMap.containsKey(resolution)) {
                                reasonMap.put(resolution, reasonMap.get(resolution) + 1);
                            } else {
                                reasonMap.put(resolution, 1);
                            }

                        }
                        if(assetMap.containsKey(assetid)) {
                            assetMap.get(assetid).add(e);
                        } else {
                            List<Entity> tickets = new ArrayList<Entity>();
                            tickets.add(e);
                            assetMap.put(assetid, tickets);
                        }
                    }
                } catch (Exception ex) {
                    LOG.ERROR(this, ex, "Error happens during parse ticket entry");
                }
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset alerts failure: " + uriInfo.getPath());
            return r.finish(output, callback, page);
        }
        EntityResult er = new EntityResult();
        Entity result = new Entity("recurringResult", null, null);
        Entity metadata = new Entity("metadata", null, null);
        try {
            ValueComparator<String, List<Entity>> comparator = new ValueComparator<String, List<Entity>>(assetMap);
            Map<String, List<Entity>> sortedMap = new TreeMap<String, List<Entity>> (comparator);
            sortedMap.putAll(assetMap);
            List<Entity> assetStatus = new ArrayList<Entity>();
            Map<Integer, Integer> recurringMap = new HashMap<Integer, Integer>();
            int max = 1;

            for(String str:sortedMap.keySet()) {
                if(sortedMap.get(str).size() >= recurringDay) {
                    Entity e = new Entity("assetStatus", "asset", str);
                    e.addChildren("tickets", assetMap.get(str));
                    String recurringReason = "";
                    try{
	                    JSONObject userData = StateServer.getInstance().getReparoUserData(str);
	                    if(userData != null && userData.containsKey("recurring_comments")) {
	        	            recurringReason = userData.getString("recurring_comments");
	        	            if(StringUtils.isBlank(recurringReason)){
	        	            	recurringReason = "";
	        	            }
	        	        }
                    }catch(Exception ignore){}
                    e.set("reason", recurringReason);
                    assetStatus.add(e);
                }
                if(recurringMap.containsKey(assetMap.get(str).size())) {
                    recurringMap.put(assetMap.get(str).size(), recurringMap.get(assetMap.get(str).size()) + 1);
                } else {
                    recurringMap.put(assetMap.get(str).size(), 1);
                }
                max = Math.max(max, assetMap.get(str).size());
            }
            result.addChildren("asset", assetStatus);

            List<Entity> reasons = new ArrayList<Entity>();
            for(String str:reasonMap.keySet()) {
                Entity e = new Entity("reason", "reason", str);
                e.set("reason", str);
                e.set("num", reasonMap.get(str).toString());
                reasons.add(e);
            }
            result.addChildren("reason", reasons);

            List<Entity> recurringTimes = new ArrayList<Entity>();
            for(Integer i:recurringMap.keySet()) {
                Entity e = new Entity("recurring", "recurring", i.toString());
                e.set("recurring", i.toString());
                e.set("num", recurringMap.get(i).toString());
                recurringTimes.add(e);
            }
            result.addChildren("recurring", recurringTimes);

            er.setResult(result);

            metadata.set("tickets", ticketsNum + "");
            int recurringAudit = 0;
            for(int i = max; i >= recurringDay; i--) {
                if(recurringMap.containsKey(i)) {
                    recurringAudit += recurringMap.get(i);
                }
            }
            metadata.set("auditNum", recurringAudit + "");
            metadata.set("reasonCount", reasonMap.keySet().size() + "");

        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset alerts failure: " + uriInfo.getPath());
            return r.finish(output, callback, page);
        }
        er.setMetadata(metadata);
        r.setResult(er);
        r.getStatus().setStatusCode(PaasStatus.OK);

        return r.finish(output, callback, page);
   }

    /**
     * Typeahead query index lookup of type asset and
     * an scan based on the type (i.e. 'Maintenance' or 'OnProbation').
     *
     * @param type   Asset type to search: Faulty | Maintenance | OnProbation | Unbootstrapped
     * @param filter   Assets to filter on in ui (optional).
     * @param fields   Selected fields to return in the response when combined with `filter` (e.g: 'filter=reservedResource:=RR-Hadoop&fields=assetid,reservedResource,rackid') (optional).
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("assets/{type}")
    @Produces("application/json")
    public Response searchAssets(
        @PathParam("type") String type,
        @QueryParam("filter") String filter,
        @QueryParam("fields") String fields,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("searchAssets",
            "asset*" + type, uriInfo, headers, request);
        if(filter==null || filter.trim().length()==0){
        	r.setFilter("none");
        }else{
        	r.setFilter(filter);
        }

        String page = "**".equalsIgnoreCase(type)? "/dashboard/tools/executejobinbulk.jsp" : "*".equalsIgnoreCase(type) ? "/dashboard/assets.jsp" :
                ("OnProbation".equalsIgnoreCase(type) || "Unbootstrapped".equalsIgnoreCase(type)) ?
                    "/dashboard/bootstrap.jsp" : "Error".equalsIgnoreCase(type) ?"/dashboard/error.jsp":"/dashboard/faulty.jsp";
        if("**".equalsIgnoreCase(type)){
        	type = "*";
        }
        try {
            Validate.notEmpty(type, "The search type may not be empty.");

            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, page);
            }

            if (StateServer.CMS_ENABLE  && "OnProbation".equalsIgnoreCase(type)) {
                r.setResult(IndexManager.getInstance().find(r.getSource(),
                    "asset*probation", 10000, true));
                Assets.assetExtensions(r.getSource(), r.getResult());
            } else if ("Maintenance".equalsIgnoreCase(type) ||
                "OnProbation".equalsIgnoreCase(type) ||
                "Unbootstrapped".equals(type)) {
                r.setResult(IndexManager.getInstance().find(r.getSource(),
                    "asset*"+type, 10000, true));
                Assets.assetExtensions(r.getSource(), r.getResult());
            } else if ("*".equals(type)) {
                EntityResult result = IndexManager.getInstance().find(r.getSource(),
                    "asset*", 999999, true);
                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                }
                if (StringUtils.isNotBlank(fields)) {
                    if (StringUtils.isBlank(filter)) {
                        r.getStatus().setStatusCode(PaasStatus.ERROR);
                        r.getStatus().setMessage("Missing filter parameter when fields are specified");
                        return r.finish(output, callback, page);
                    }
                    result = selectFields(result, fields);
                } else {
                    Assets.assetExtensions(r.getSource(), result);
                }
                r.setResult(result);
            } else if ("Faulty".equals(type)) {
                EntityResult result = IndexManager.getInstance().find(r.getSource(),
                        "asset*Maintenance", 10000, true);
                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                }
                r.setResult(result);
                Assets.assetExtensions(r.getSource(), result);
            } else if ("Error".equals(type)) {
                EntityResult result = IndexManager.getInstance().find(r.getSource(),
                        "asset*error", 10000, true);
                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                }
                r.setResult(result);
                Assets.assetExtensions(r.getSource(), result);
            }  else {
                r.setResult(IndexManager.getInstance().find(r.getSource(),
                    "asset*Maintenance", 10000, true));
                Assets.assetExtensions(r.getSource(), r.getResult());
            }
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset alerts failure: " + uriInfo.getPath());
            return r.finish(output, callback, page);
        }

        return r.finish(output, callback, page);
    }

    private EntityResult selectFields(EntityResult result, String fields) {
        if (result == null || result.getResult() == null || StringUtils.isBlank(fields)) {
            return result;
        }

        String[] wanted = StringUtils.split(fields, ',');
        List<Entity> trimmedList = new ArrayList<Entity>();
        for (Entity e : result.getResult()) {
            Entity trimmed = new Entity(e.getService(), e.getType(), e.getName());
            for (String field : wanted) {
                String key = field.trim();
                if (StringUtils.isBlank(key)
                    || "_name".equals(key) || "_type".equals(key) || "_service".equals(key)) {
                    continue;
                }
                trimmed.set(key, e.get(key));
            }
            trimmedList.add(trimmed);
        }

        EntityResult trimmedResult = new EntityResult(trimmedList);
        trimmedResult.setIndexTime(result.getIndexTime());
        trimmedResult.setTotalScanned(result.getTotalScanned());
        trimmedResult.setMetadata(result.getMetadata());
        return trimmedResult;
    }

    /**
     * Get assets lomstatus
     *
     * @param filter Optional query parameter: filter
     * @param account Optional query parameter: account
     * @param errortype Optional query parameter: errortype
     * @param rr Optional query parameter: rr
     * @param sku Optional query parameter: sku
     * @param adminstatus Optional query parameter: adminstatus
     * @param healthstatus Optional query parameter: healthstatus
     * @param ticketed Optional query parameter: ticketed
     * @param rackid Optional query parameter: rackid
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param response Request parameter
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("assets/lomstatus")
    @Produces("application/json")
    public Response searchLomStatus(
        @QueryParam("filter") String filter,
    	@QueryParam("account") String account,
        @QueryParam("errortype") String errortype,
        @QueryParam("rr") String rr,
        @QueryParam("sku") String sku,
        @QueryParam("adminstatus") String adminstatus,
        @QueryParam("healthstatus") String healthstatus,
        @QueryParam("ticketed") String ticketed,
        @QueryParam("rackid") String rackid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("searchAssets",
            "lomstatus", uriInfo, headers, request);


        String page = "/dashboard/tools/lomstatus.jsp";

        if(filter==null || filter.trim().length()==0){
        	r.setFilter("none");
        }else{
        	r.setFilter(filter);
        }

        try {
            Validate.notEmpty(errortype, "The errortype may not be empty.");
            Validate.notEmpty(account, "The account may not be empty.");
            if("All".equalsIgnoreCase(account)) {
            	account = null;
            }
            Integer errorCode = null;
            try {
            	errorCode = Integer.parseInt(errortype);
            }catch(Exception ignore) {}
            Integer hasTicket = null;
            if ("no".equalsIgnoreCase(ticketed)) {
                hasTicket = 0;
            } else if ("yes".equalsIgnoreCase(ticketed)) {
                hasTicket = 1;
            } else if ("all".equalsIgnoreCase(ticketed)) {
                hasTicket = null;
            } else {
                try {
                    hasTicket = Integer.parseInt(ticketed);
                } catch (Exception ignore) {}
            }
            List<IPMIStatus> list = IPMIStatusAccess.getAllLomStatus(account, errorCode, rackid, rr, sku, hasTicket, adminstatus, healthstatus);
            List<Entity> eList = new ArrayList<Entity>();
            if(list!=null && list.size()>0) {
	            for(IPMIStatus s : list) {
	            	Entity e = new Entity("lomstatus","","");
	            	e.set("account", s.getAccount());
	            	e.set("adminstatus", s.getAdmin_status());
	            	e.set("assetid", s.getAsset_id());
	            	e.set("healthstatus", s.getHealth_status());
	            	e.set("sku", s.getSku());
	            	e.set("rackid", s.getRack_id());
	            	e.set("rr", s.getRr());
	            	e.set("lomip", s.getLom_ip());
	            	e.set("message", s.getMessage());
	            	e.set("ticketed", s.getTicketed()+"");
	            	e.set("checkdate", s.getCheck_date().toString());
	            	eList.add(e);
	            }
            }
            EntityResult result =new EntityResult();
            result.setResult(eList);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset lomstatus failure: " + uriInfo.getPath());
            return r.finish(output, callback, page);
        }

        return r.finish(output, callback, page);
    }

    /**
     * Get assets hardware status
     *
     * @param filter Optional query parameter: filter
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param response Request parameter
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("assets/hwstatus")
    @Produces("application/json")
    public Response searchAssetsHWStatus(
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("searchAssets",
            "hwStatus", uriInfo, headers, request);
        String page = "/dashboard/tools/assetshwstatus.jsp";
        if(StringUtils.isNotBlank(filter)){
        	r.setFilter(filter);
	        try {
	            EntityResult result = IndexManager.getInstance().find(r.getSource(),
	                "asset*", 999999, true);
	            if (StringUtils.isNotBlank(filter)) {
	                result = result.applyFilter(filter, false);
	            }

	            if(result.getTotalNum()>0){
	            	List<String> idList = new ArrayList<String>();
	            	for (Entity en : result.getResult()) {
	            		String assetid = en.getName();
	            		idList.add(assetid);

	            	}
	            	List<AssetHWFaults> hwfList = AssetHWFaultsDAO.instance().getHWFaultListByIDs(idList);
	            	HashMap<String,AssetHWFaults> hwfMap = new HashMap<String,AssetHWFaults>();
	            	if(hwfList!=null && hwfList.size()>0){
	            		for (AssetHWFaults hwf : hwfList){
	            			String assetId = hwf.getAssetid();
	            			boolean active = hwf.isAnyFaultOpen();	            			;
	            			JsonObject f = null;
//	            			if(active){
//	            				f = AssetHWFaultsDAO.getAllActiveFaults(hwf.getFaults());
//	            			}
	            			if(active){
	            				hwfMap.put(assetId, hwf);
	            			}
	            		}
	            	}

	            	for (Entity en : result.getResult()) {
	            		String assetid = en.getName();
	            		ArrayList<String> tagList = new ArrayList<String>();
	            		AssetHWFaults hwf = hwfMap.get(assetid);
	            		if(hwf!=null){
	            			if(hwf.isAnyFaultOpen()){
	            				String allFaults = AssetHWFaultsDAO.getAllActiveFaults(hwf.getFaults(), true, 100);
	            				en.set("allfaults", allFaults);
	            				if(hwf.isBmcFaultOpen()){
	            					tagList.add(FaultComponent.BMC.name);
	            				}
	            				if(hwf.isCpuFaultOpen()){
	            					tagList.add(FaultComponent.CPU.name);
	            				}
	            				if(hwf.isGpuFaultOpen()){
	            					tagList.add(FaultComponent.GPU.name);
	            				}
	            				if(hwf.isDiskFaultOpen()){
	            					tagList.add(FaultComponent.DISK.name);
	            				}
	            				if(hwf.isMainboardFaultOpen()){
	            					tagList.add(FaultComponent.MAINBOARD.name);
	            				}
	            				if(hwf.isMemoryFaultOpen()){
	            					tagList.add(FaultComponent.MEMORY.name);
	            				}
	            				if(hwf.isNicFaultOpen()){
	            					tagList.add(FaultComponent.NIC.name);
	            				}
	            				if(hwf.isRaidFaultOpen()){
	            					tagList.add(FaultComponent.RAID.name);
	            				}
	            				if(hwf.isSkuFaultOpen()){
	            					tagList.add(FaultComponent.SKU.name);
	            				}
	            				if(hwf.isPowerFaultOpen()){
	            					tagList.add(FaultComponent.POWER.name);
	            				}
	            				if(hwf.isFanFaultOpen()){
	            					tagList.add(FaultComponent.FAN.name);
	            				}
	            				if(hwf.isOtherFaultOpen()){
	            					tagList.add(FaultComponent.OTHER.name);
	            				}
	            			}
	            		}
	            		if(tagList.size()==0){
	            			tagList.add("NoIssue");
	            		}
	            		String tags = tagList.toString();
	            		en.set("tags", tags);


	            	}
	        	}


	            result.setTotalNum(result.getResult().size());
	            r.setResult(result);

	            Assets.assetExtensions(r.getSource(), r.getResult());
	            r.getStatus().setStatusCode(PaasStatus.OK);
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Asset hw status search failure: " + uriInfo.getPath());
	            return r.finish(output, callback, page);
	        }
        }

        return r.finish(output, callback, page);
    }

    /**
     * Get warmcache assets
     *
     * @param filter Optional query parameter: filter
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param response Request parameter
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("assets/warmcache")
    @Produces("application/json")
    public Response searchAssets(
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("searchAssets",
            "asset*warmcache", uriInfo, headers, request);
        int verifiedDays = -1;
        int checkedDays = -1;
        int rnpci = -1;
        String region = null;
        String newFilter = "capacitystate:!Provisioned";
        Set<String> requestedAssetIds = new HashSet<>();

	    Map<String, String> jobMap = new HashMap<String, String>();
	    try {
    		String sql = "select asset_id as assetid, CONCAT(job_id,'_',job_status,'_',create_time,'_',COALESCE(ticket_id,'')) as payload from reparo_asset_job_latest where job_name='FixAssetJob'";
			List<PayloadRecord> list = DBAccess.queryNewDB(PayloadRecord.class, sql);
			for (PayloadRecord tr : list) {
				String assetId = tr.getAssetid();
				String value = tr.getPayload();
				jobMap.put(assetId, value);
			}
	    }catch(Exception ignore) {}

        if(filter==null || filter.trim().length()==0){
        	r.setFilter(newFilter);
        }else{
        	String list[]=filter.split(",");
        	for(int i=0;i<list.length;i++){
        		if(list[i].indexOf(":=")>-1){
        			String keys[] = list[i].split(":=");
        			if(keys[0].equalsIgnoreCase("verifieddays")){
        				if(keys.length==2&&keys[1].equalsIgnoreCase("all")){

        				}else if(keys.length==2 && keys[1]!=null){
        					verifiedDays = Integer.parseInt(keys[1]);
        				}
        			}else if(keys[0].equalsIgnoreCase("checkdate")){
        				if(keys.length==2&&keys[1].equalsIgnoreCase("all")){

        				}else if(keys.length==2 && keys[1]!=null){
        					checkedDays = Integer.parseInt(keys[1]);
        				}
        			}else if(keys[0].equalsIgnoreCase("rnpci")){
        				if(keys.length==2&&keys[1].equalsIgnoreCase("yes")){
        					rnpci = 1;
        				}else if(keys.length==2&&keys[1].equalsIgnoreCase("no")){
        					rnpci = 0;
        				}
        			}else if(keys[0].equalsIgnoreCase("region")){
        				if(keys.length==2&&StringUtils.isNotBlank(keys[1])){
        					region = keys[1];
        				}
        			}else{
        				newFilter+=(","+list[i]);
        			}
        		}else{
                    if (StringUtils.startsWithIgnoreCase(list[i], "assetid:")) {
                        String val = list[i].substring(8);
                        if (val.startsWith("@")) {
                            val = val.substring(1);
                        }
                        String[] ids = val.split(";");
                        for (String id : ids) {
                             if (StringUtils.isNotBlank(id)) requestedAssetIds.add(id);
                        }
                    }
        			newFilter+=(","+list[i]);
        		}
        	}
        	r.setFilter(filter);
        }

        String page = "/dashboard/tools/assetsselection.jsp";

        try {
            EntityResult result = IndexManager.getInstance().find(r.getSource(),
                "asset*", 999999, true);
            if (StringUtils.isNotBlank(newFilter)) {
                result = result.applyFilter(newFilter, false);
            }
            Set<String> missingInIndexAssetIds = new HashSet<>();
            if (!requestedAssetIds.isEmpty()) {
                 Set<String> foundIds = new HashSet<>();
                 for (Entity en : result.getResult()) {
                     foundIds.add(en.getName());
                 }
                for (String reqId : requestedAssetIds) {
                    boolean found = false;
                    for (String foundId : foundIds) {
                        if (reqId != null && foundId != null && reqId.equalsIgnoreCase(foundId)) {
                            found = true;
                            break;
                        }
                    }
                    if (!found) {
                        missingInIndexAssetIds.add(reqId);
                    }
                }
            }

            if(checkedDays!=-1){
	            for (Entity en : new ArrayList<>(result.getResult())) {
	            	if(!jobMap.containsKey(en.getName())) {
	            		result.getResult().remove(en);
	            	}
	            }
            }

//            for (Entity en : new ArrayList<>(result.getResult())) {
//            	if(en.contains(StateConstants.FAULT) || en.contains(StateConstants.TICKET)){
//            		result.getResult().remove(en);
//            	} else{
//            		EntityResult entityResult = IndexManager.getInstance().find(r.getSource(), "server:"+en.getName().toLowerCase(), 1, false);
//        			if(entityResult!=null && entityResult.getTotalNum()>0 ){
//        				result.getResult().remove(en);
//        			}
//            	}
//            }
            if(result.getTotalNum()>0){
            	/*
            	if(region!=null && !"all".equalsIgnoreCase(region)){
            		for (Entity en : new ArrayList<>(result.getResult())) {
                    	String rackId = en.get("rackid");
        				if(StringUtils.isBlank(rackId) || rackId.toLowerCase().indexOf(region.toLowerCase())==-1){
        					result.getResult().remove(en);
        				}
        			}
            	}
            	if(verifiedDays!=-1){
            		List<LifeStatusDetail> list = AssetLifeAccess.getRecentVerifiedAssets(verifiedDays);
            		if(list!=null && list.size()>0){
	        			for (Entity en : new ArrayList<>(result.getResult())) {
	                    	String assetId = en.getName();
	                    	boolean found = false;
	                    	for(LifeStatusDetail d: list){
	                    		if(d.getAssetid()!=null && d.getAssetid().equalsIgnoreCase(assetId)){
	                    			found = true;
	                    			break;
	                    		}
	                    	}
	        				if(!found){
	        					result.getResult().remove(en);
	        				}
	        			}
            		}
            	}*/

            	/*
        		List<Entity> result2 = null;
        		Date now = new Date();
        		HashMap map = (HashMap)CacheManager.getInstance().get("rnpciracks");
				if(map==null || map.get("result")==null || map.get("lastupdatetime")==null || ((now.getTime() - ((Date)map.get("lastupdatetime")).getTime())>24*3600*1000)){
					result2 = StateServer.getInstance().getRnpciRacks(StateServer.SOURCE.DEFAULT);
					Date lastupdate = new Date();
					HashMap resultMap = new HashMap();
					resultMap.put("result", result2);
					resultMap.put("lastupdatetime", lastupdate);
					CacheManager.getInstance().set("rnpciracks", resultMap, CacheManager.REPORT_TIMEOUT);

				}else{
					result2 = (List<Entity>)map.get("result");
				}
				if(result2!=null && result2.size()>0){
	        			for (Entity en : new ArrayList<>(result.getResult())) {
	                    	String rackId = en.get("rackid");
	                    	String key = en.getName();
	                    	boolean found = false;
	                    	for(Entity d: result2){
	                    		if(d.getName()!=null && d.getName().equalsIgnoreCase(rackId)){
	                    			found = true;
	                    			break;
	                    		}
	                    	}
	        				if((!found && rnpci==1) || (found && rnpci==0)){
	        					result.getResult().remove(en);
	        				}else{
	        					result.getResult().get(result.getResult().indexOf(en)).set(StateConstants.RNPCI, found?"yes":"no");
	        				}
	        			}

				}else{
					if(rnpci==1){
						for (Entity en : new ArrayList<>(result.getResult())) {
							result.getResult().remove(en);
						}
					}else{
						for (Entity en : result.getResult()) {
							en.set(StateConstants.RNPCI, "no");
						}
					}
				}*/

				//exclude assets with unhealthy lom states
				/*
	            List<Entity> assetsList = result.getResult();
	            if(null != assetsList && !assetsList.isEmpty()){
	            	List<String> assetids = new ArrayList<>();
	            	for(Entity entity : assetsList ) {
	            		assetids.add(entity.getName());
	            	}
	            	List<String> typeNameList = Arrays.asList("lom");
	            	List<String> subTypesNameList = Arrays.asList("Ping","Login");
	            	StorageManager faultyStorageManager = StorageFactory.createStorageManager();
	    			Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(assetids, typeNameList, subTypesNameList, null,null, null, FAULTY_ALERTS_QUERY_TYPE.LATEST);
	    			if (null != eMap && !eMap.isEmpty()){
	    				for (Entity en : new ArrayList<>(result.getResult())) {
		    				if(eMap.containsKey(en.getName())){
		    					result.getResult().remove(en);
		    				}
						}
	    			}
	            }*/
            }

            /*
            if(verifiedDays!=-1){
				for (Entity en : result.getResult()) {
					en.set(StateConstants.VERIFIED_DAYS, verifiedDays+"");
				}
			}*/

            if(checkedDays!=-1){
	            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
	            Calendar cal = Calendar.getInstance();
				cal.add(Calendar.DAY_OF_MONTH, -checkedDays);
				Date lastCheckTime = cal.getTime();
	            for (Entity en : new ArrayList<>(result.getResult())) {
	            	String assetId = en.getName();
	            	boolean found = false;
	            	String value = jobMap.get(assetId);
	            	if(StringUtils.isNotBlank(value) && StringUtils.contains(value,"_")) {
	        			String[] vList = value.split("_");
	        			String jobDate=vList[2];
	        			Date d = sdf.parse(jobDate);
	        			if (d.after(lastCheckTime)) {
	        				found = true;
	        			}
	        		}
					if(!found){
						result.getResult().remove(en);
					}
				}
            }
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			Calendar cal = Calendar.getInstance();
			cal.add(Calendar.DAY_OF_MONTH, -3);
			Date checkTH = cal.getTime();

			Map allocatedMap = CacheManager.getInstance().getMap("snow.allocatedmap");
			if(allocatedMap==null){
				allocatedMap = new HashMap();
			}
			Set<String> provisionedAssetIds = new HashSet<>();
			Set<String> unknownCapacityAssetIds = new HashSet<>();
			if(result.getTotalNum()>0){
				try{
					if(result!=null){
						List<String> assetIDs = new ArrayList<String>();
						for (Entity search : result.getResult()) {
					        String assetid = search.get(StateConstants.ASSETID);
					        assetIDs.add(assetid);
						}
						List<Entity> entities = SnowClient.getService().queryWCStateByIds(assetIDs);
						if(entities!=null && entities.size()>0) {
							for(Entity e: entities) {
								String state = e.get("x_ebay_dc_asset_u_capacity_state");
								String assetid = e.get("assetId");
								if(StringUtils.equalsIgnoreCase(state, "Allocated")) {
									allocatedMap.put(assetid, Boolean.TRUE);
								}else if (StringUtils.equalsIgnoreCase(state, "Provisioned")) {
									provisionedAssetIds.add(assetid);
                                }else if(!requestedAssetIds.isEmpty() && (StringUtils.isBlank(state) || StringUtils.equalsIgnoreCase(state, "n/a"))){
                                    unknownCapacityAssetIds.add(assetid);
								}else{
									allocatedMap.remove(assetid);
								}
							}
						}
					}
				}catch(Exception ignore){}
			}
            List<Entity> original = result.getResult();
            if (original != null && (!provisionedAssetIds.isEmpty() || !unknownCapacityAssetIds.isEmpty())) {
                List<Entity> newList = new ArrayList<Entity>(original);
                for (int i = newList.size() - 1; i >= 0; i--) {
                    Entity en = newList.get(i);
                    //if (en != null && (provisionedAssetIds.contains(en.getName()) || unknownCapacityAssetIds.contains(en.getName()))) {
                    //NSE-9014 - Include assets with blank capacityState too in WCHC page
                    if (en != null && (provisionedAssetIds.contains(en.getName()))) {
                        newList.remove(i);
                    }
                }
                result.setResult(new EntityResult(newList).getResult());
                result.setTotalNum(newList.size());
            }

        	for (Entity en : result.getResult()) {
        		String assetId = en.getName();
        		String value = jobMap.get(assetId);
        		String jobId = "";
        		String jobDate = "";
        		String jobStatus = "";
        		String jobTicket = "";
        		if(StringUtils.isNotBlank(value) && StringUtils.contains(value,"_")) {
        			String[] vList = value.split("_");
        			if(vList.length==4) {
        				jobId=vList[0];
        				jobStatus=vList[1];
        				if(StringUtils.equalsIgnoreCase(jobStatus, "FAILED") || StringUtils.equalsIgnoreCase(jobStatus, "PASSED")) {
        					jobStatus = "COMPLETED - "+jobStatus;
        				}
        				jobDate=vList[2];
        				jobTicket=vList[3];
        			}else if(vList.length==3) {
        				jobId=vList[0];
        				jobStatus=vList[1];
        				if(StringUtils.equalsIgnoreCase(jobStatus, "FAILED") || StringUtils.equalsIgnoreCase(jobStatus, "PASSED")) {
        					jobStatus = "COMPLETED - "+jobStatus;
        				}
        				jobDate=vList[2];
        			}
        		}
        		String status = en.get(StateConstants.HEALTHSTATUS);
        		String capsubstate = en.get(StateConstants.CAPACITY_SUBSTATE);
                LOG.INFO(this, "warmccache status check: status=" + status + ", jobStatus=" + jobStatus + ", jobDate=" + jobDate);
        		if(StringUtils.equalsIgnoreCase(status, "seedetail")) {
        			en.set(StateConstants.HEALTHSTATUS, "pending techrefresh");
        		}else if(StringUtils.equalsIgnoreCase(capsubstate, "techrefresh")) {
        			en.set(StateConstants.HEALTHSTATUS, "pending techrefresh");
        		}else if(StringUtils.equalsIgnoreCase(status, "healthy")
                        || StringUtils.equalsIgnoreCase(status, "no check in 3 days")) {
        			en.set(StateConstants.HEALTHSTATUS, "no check in 3 days");
        			try {
	        			if(StringUtils.isNotBlank(jobDate) && sdf.parse(jobDate).after(checkTH) && StringUtils.containsIgnoreCase(jobStatus, "PASSED") ) {
	        				en.set(StateConstants.HEALTHSTATUS, "healthy");
	        			}else if(StringUtils.isNotBlank(jobDate) && sdf.parse(jobDate).after(checkTH) && StringUtils.containsIgnoreCase(jobStatus, "FAILED") ) {
	        				en.set(StateConstants.HEALTHSTATUS, "failed");
	        			}else if(StringUtils.containsIgnoreCase(jobStatus, "EXECUTING") ) {
                            LOG.INFO(this, "warmccache status check: Branch: healthy + EXECUTING -> checking" + ", jobStatus=" + jobStatus);
	        				en.set(StateConstants.HEALTHSTATUS, "checking");
	        			}
        			}catch(Exception ignore) {
        			    LOG.ERROR(this, "warmccache status check: Exception in healthy branch: " + ignore.getMessage());
        			}
        		}else if(StringUtils.equalsIgnoreCase(status, "maintenance")) {
        			try {
	        			String healthState = StateServer.getInstance().getAssetHealthState(assetId);
	        			if(StringUtils.equalsIgnoreCase(StateServerUtil.HEALTHSTATUS.Healthy.name(),healthState)){
	        				en.set(StateConstants.HEALTHSTATUS, "healthy");
	        			}
        			}catch(Exception ignore) {}
        		}
				en.set(StateConstants.JOB_ID, jobId);
				en.set(StateConstants.JOB_STATUS, jobStatus);
				en.set(StateConstants.JOB_DATE, jobDate);
				en.set(StateConstants.JOB_TICKET, jobTicket);

				if (provisionedAssetIds.contains(assetId)) {
					en.set(StateConstants.SNOW_ALLOCATED, "Provisioned");
				} else {
					en.set(StateConstants.SNOW_ALLOCATED, allocatedMap.keySet().contains(assetId)?"Yes":"No");
				}

			}
            LOG.INFO(this, "Before setTotalNum: result.getResult().size()=" + result.getResult().size() + ", result.getTotalNum()=" + result.getTotalNum());
            result.setTotalNum(result.getResult().size());
            Map<String, String> rackAZMap = RackAZMapUtil.getOrLoadRackAZMap();
            for (Entity en : result.getResult()) {
                String rackId = en.get(StateConstants.RACKID);
                String azFromMap = rackAZMap.get(rackId);
                en.set("az", azFromMap != null ? azFromMap : "");
            }
            r.setResult(result);

            Assets.assetExtensions(r.getSource(), r.getResult());
            r.getStatus().setStatusCode(PaasStatus.OK);

            if (!missingInIndexAssetIds.isEmpty()) {
                try {
                    EntityResult provisionResult = IndexManager.getInstance().find(r.getSource(),
                            "asset*", 999999, true);
                    if (provisionResult != null) {
                        provisionResult = provisionResult.applyFilter("capacitystate:=Provisioned", false);
                        Set<String> provisionedInIndex = new HashSet<String>();
                        if (provisionResult.getResult() != null) {
                            for (Entity pEn : provisionResult.getResult()) {
                                String pid = pEn.get(StateConstants.ASSETID);
                                if (pid != null) provisionedInIndex.add(pid);
                            }
                        }

                        List<String> foundInProvisioned = new ArrayList<String>();
                        for (String mid : missingInIndexAssetIds) {
                            boolean found = false;
                            for (String pid : provisionedInIndex) {
                                if (StringUtils.equalsIgnoreCase(mid, pid)) {
                                    found = true;
                                    break;
                                }
                            }
                            if (found) {
                                foundInProvisioned.add(mid);
                            }
                        }
                        missingInIndexAssetIds.removeAll(foundInProvisioned);
                        provisionedAssetIds.addAll(foundInProvisioned);
                    }
                } catch (Exception e) {
                    LOG.ERROR(this, e, "Error validating missing assets against provisioned status");
                }
            }

            if (!requestedAssetIds.isEmpty() && !provisionedAssetIds.isEmpty()) {
                String existingMsg = r.getStatus().getMessage();
                String newMsg = StringUtils.join(provisionedAssetIds, ", ") + " already provisioned";
                r.getStatus().setMessage((StringUtils.isBlank(existingMsg) ? "" : existingMsg + ". ") + newMsg);
            }
            /*
            if (!unknownCapacityAssetIds.isEmpty()) {
                String existingMsg = r.getStatus().getMessage();
                String newMsg = StringUtils.join(unknownCapacityAssetIds, ", ") + " capacity state is unknown";
                r.getStatus().setMessage((StringUtils.isBlank(existingMsg) ? "" : existingMsg + ". ") + newMsg);
            }*/
            if (!missingInIndexAssetIds.isEmpty()) {
                String existingMsg = r.getStatus().getMessage();
                String newMsg = StringUtils.join(missingInIndexAssetIds, ", ") + " asset(s) not in index";
                r.getStatus().setMessage((StringUtils.isBlank(existingMsg) ? "" : existingMsg + ". ") + newMsg);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset alerts failure: " + uriInfo.getPath());
            return r.finish(output, callback, page);
        }

        return r.finish(output, callback, page);
    }


    /**
     * GET warmcache assets in lite mode
     *
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param response Request parameter
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("assets/warmcachelite")
    @Produces("application/json")
    public Response getWarmCacheInfo(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context HttpServletResponse response,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("searchAssets",
                "asset*warmcachelite", uriInfo, headers, request);
        String filter = "capacitystate:!Provisioned";
        r.setFilter(filter);
        String page = "/dashboard/tools/assetsselection.jsp";

        try {
            EntityResult result = IndexManager.getInstance().find(r.getSource(), "asset*", 999999, true);

            if (StringUtils.isNotBlank(filter)) {
                result = result.applyFilter(filter, false);
            }

            List<Entity> entities = result.getResult();
            List<Entity> simplifiedEntities = new ArrayList<>();

            for (Entity originalEntity : entities) {
                String capacity = (String) originalEntity.get("capacitystate");
                if (StringUtils.equalsIgnoreCase(capacity, "n/a")) {
                    continue;
                }
                Entity simplifiedEntity = new Entity(null, null, null);
                simplifiedEntity.set("reservedResource", originalEntity.get("reservedResource"));
                simplifiedEntity.set("sku", originalEntity.get("sku"));
                simplifiedEntity.set("assetid", originalEntity.get("assetid"));
                simplifiedEntity.set("rackid", originalEntity.get("rackid"));
                simplifiedEntities.add(simplifiedEntity);
            }

            Map<String, String> rackAZMap = RackAZMapUtil.getOrLoadRackAZMap();

            for (Entity en : simplifiedEntities) {
                String rackId = en.get(StateConstants.RACKID);
                if (rackId != null && rackAZMap != null) {
                    String az = rackAZMap.get(rackId);
                    en.set("az", az != null ? az : "");
                }
            }

            EntityResult simplifiedResult = new EntityResult(simplifiedEntities);
            simplifiedResult.setTotalNum(simplifiedEntities.size());
            r.setResult(simplifiedResult);
            r.getStatus().setStatusCode(PaasStatus.OK);

            String json = r.finish(output, callback, page).getEntity().toString();

            String acceptEncoding = null;
            List<String> encodings = headers.getRequestHeader("Accept-Encoding");
            if (encodings != null && !encodings.isEmpty()) {
                acceptEncoding = encodings.get(0);
            }            if (acceptEncoding != null && acceptEncoding.contains("gzip")) {
                ByteArrayOutputStream byteStream = new ByteArrayOutputStream();
                try (GZIPOutputStream gzipStream = new GZIPOutputStream(byteStream)) {
                    gzipStream.write(json.getBytes("UTF-8"));
                }
                byte[] gzipData = byteStream.toByteArray();
                return Response.ok(gzipData)
                        .header("Content-Encoding", "gzip")
                        .header("Content-Type", "application/json")
                        .build();
            } else {
                return Response.ok(json)
                        .header("Content-Type", "application/json")
                        .build();
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Warm cache info search failure: " + uriInfo.getPath());
            return r.finish(output, callback, page);
        }
    }

    /**
     * Retrieve all assets, racks, reserved resources, compute types, skus, fqdns, fqdn_assetid_map,
     * vmfqdns, and vmfqdn_ip_map.
     *
     * @param output   Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request  HTTP servlet request context
     * @param response HTTP servlet response context
     * @param uriInfo  URI context
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("assets/all")
    @Produces("application/json")
    public Response getAllAssets(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context HttpServletResponse response,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("searchAssets", "asset*all", uriInfo, headers, request);
        String page = null;
        boolean supportGzip = headers != null &&
                headers.getRequestHeader("Accept-Encoding") != null &&
                headers.getRequestHeader("Accept-Encoding").toString().contains("gzip");

        try {
            EntityResult assetResult = IndexManager.getInstance().find(r.getSource(), "asset*", 999999, true);


            Set<String> rackIdSet = new HashSet<>();
            Set<String> rrSet = new HashSet<>();
            Set<String> computeTypeSet = new HashSet<>();
            Set<String> serialSet = new HashSet<>();

            SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex("", IndexManager.TYPEAHEAD_INDEX);
            if (sindex != null && sindex.getList() != null) {
                for (Entity entity : sindex.getList()) {
                    if (IndexManager.RACK.equals(entity.getType())) {
                        String rackid = entity.get(StateConstants.RACKID);
                        if (rackid != null) {
                            rackIdSet.add(rackid);
                        }
                    } else if (IndexManager.ASSET.equals(entity.getType())) {
                        String rr = entity.get(StateConstants.RESERVED_RESOURCE);
                        if (rr != null) {
                            rrSet.add(rr);
                        }
                        String ct = entity.get(StateConstants.COMPUTETYPE);
                        if (ct != null) {
                            computeTypeSet.add(ct);
                        }
                        String sn = entity.get(StateConstants.SERIAL);
                        if (sn != null) {
                            serialSet.add(sn);
                        }
                    }
                }
            }

            ArrayList<String> rackIdList = new ArrayList<>(rackIdSet);
            ArrayList<String> rrList = new ArrayList<>(rrSet);
            ArrayList<String> computeTypeList = new ArrayList<>(computeTypeSet);
            ArrayList<String> serialList = new ArrayList<>(serialSet);

            // Prefer Reserved Resource list directly from CMS so UI dropdowns show all valid RR values.
            // Fallback to index-derived list if CMS query returns nothing.
            try {
                EntityResult rrResult = StateServer.getInstance().getAllReservedResourceIds(StateServer.SOURCE.DEFAULT);
                if (rrResult != null && rrResult.getResult() != null && !rrResult.getResult().isEmpty()) {
                    ArrayList<String> cmsRrList = new ArrayList<>();
                    for (Entity rrEntity : rrResult.getResult()) {
                        if (rrEntity == null) {
                            continue;
                        }
                        String rrId = rrEntity.getName();
                        if (StringUtils.isBlank(rrId)) {
                            rrId = rrEntity.get("resourceId");
                        }
                        if (StringUtils.isNotBlank(rrId) && !cmsRrList.contains(rrId)) {
                            cmsRrList.add(rrId);
                        }
                    }
                    if (!cmsRrList.isEmpty()) {
                        rrList = cmsRrList;
                    }
                }
            } catch (Exception ignore) {
                // Keep existing rrList as fallback.
            }

            Collections.sort(rackIdList);
            Collections.sort(rrList);
            Collections.sort(computeTypeList);
            Collections.sort(serialList);

            SKUHelper helper = new SKUHelper();
            List<Entity> skuEntities = helper.getAllSkuList();
            Set<String> uniqueSkus = new LinkedHashSet<>();
            for (Entity sku : skuEntities) {
                if (sku != null && sku.getName() != null) {
                    uniqueSkus.add(sku.getName());
                }
            }

            EntityResult serverResult = IndexManager.getInstance().find(r.getSource(), "server*", 999999, true);
            Set<String> uniqueFqdns = new LinkedHashSet<>();
            if (serverResult != null && serverResult.getResult() != null) {
                for (Entity entity : serverResult.getResult()) {
                    uniqueFqdns.add(entity.getName());
                }
            }
            Map<String, String> fqdnAssetIdMap = new HashMap<>();
            if (serverResult != null && serverResult.getResult() != null) {
                for (Entity entity : serverResult.getResult()) {
                    String fqdn = entity.get("hostname");
                    String assetid = entity.get("assetid");
                    if (fqdn != null && assetid != null) {
                        fqdnAssetIdMap.put(fqdn, assetid);
                    }
                }
            }

            Set<String> uniqueAssets = new LinkedHashSet<>();
            if (assetResult != null && assetResult.getResult() != null) {
                for (Entity entity : assetResult.getResult()) {
                    uniqueAssets.add(entity.getName());
                }
            }


            JsonObject result = new JsonObject();
            result.add("assets", convertToJsonArray(new ArrayList<>(uniqueAssets)));
            result.add("racks", convertToJsonArray(rackIdList));
            result.add("reservedResources", convertToJsonArray(rrList));
            result.add("computeTypes", convertToJsonArray(computeTypeList));
            result.add("serials", convertToJsonArray(serialList));
            result.add("skus", convertToJsonArray(new ArrayList<>(uniqueSkus)));
            result.add("fqdns", convertToJsonArray(new ArrayList<>(uniqueFqdns)));
            result.add("fqdn_assetid_map", new com.google.gson.Gson().toJsonTree(fqdnAssetIdMap));


            String jsonResponse = result.toString();

            if (supportGzip) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                GZIPOutputStream gzipOS = new GZIPOutputStream(baos);
                gzipOS.write(jsonResponse.getBytes("UTF-8"));
                gzipOS.close();

                byte[] compressedData = baos.toByteArray();

                return Response.ok(compressedData)
                        .header("Content-Encoding", "gzip")
                        .header("Content-Type", "application/json")
                        .build();
            } else {
                return Response.ok(jsonResponse)
                        .header("Content-Type", "application/json")
                        .build();
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get all assets data: " + uriInfo.getPath());
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            return r.finish(output, callback, page);
        }
    }

    private JsonArray convertToJsonArray(List<String> list) {
        JsonArray jsonArray = new JsonArray();
        if (list != null) {
            for (String item : list) {
                if (item != null) {
                    jsonArray.add(new JsonPrimitive(item));
                }
            }
        }
        return jsonArray;
    }

    /**
     * Retrieve all Reserved Resource (RR) IDs from CMS.
     *
     * This endpoint is used by UI dropdowns (Rack/Asset/MassQuery) so RR options are not hardcoded.
     *
     * Response shape (JSON):
     * {
     *   "reservedResources": ["RR-Example1", "RR-Example2", ...]
     * }
     *
     * Notes:
     * - Values are sourced from CMS via StateServer.getAllReservedResourceIds(DEFAULT).
     * - Values are de-duplicated and sorted (case-insensitive).
     * - For compatibility, the API accepts output/callback parameters, but always returns JSON.
     *
     * @param output   Optional output type (ignored). The API always returns JSON.
     * @param callback Optional JSONP callback (ignored). The API always returns JSON.
     * @param headers  Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request  HTTP servlet request context
     * @param uriInfo  URI context
     * @response.representation.200.mediaType application/json
     * @return a JSON object containing the RR ID list
     */
    @GET
    @Path("reservedresources")
    @Produces("application/json")
    public Response getReservedResources(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        // Only json is supported
        output = "json";

        try {
            EntityResult rrResult = StateServer.getInstance().getAllReservedResourceIds(StateServer.SOURCE.DEFAULT);
            ArrayList<String> rrIds = new ArrayList<>();
            if (rrResult != null && rrResult.getResult() != null) {
                for (Entity rrEntity : rrResult.getResult()) {
                    if (rrEntity == null) {
                        continue;
                    }
                    String rrId = rrEntity.getName();
                    if (StringUtils.isBlank(rrId)) {
                        rrId = rrEntity.get("resourceId");
                    }
                    if (StringUtils.isNotBlank(rrId) && !rrIds.contains(rrId)) {
                        rrIds.add(rrId);
                    }
                }
            }
            Collections.sort(rrIds, String.CASE_INSENSITIVE_ORDER);

            JsonObject result = new JsonObject();
            result.add("reservedResources", convertToJsonArray(rrIds));
            return Response.ok(result.toString())
                    .header("Content-Type", "application/json")
                    .build();
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get reserved resources: " + uriInfo.getPath());
            JsonObject result = new JsonObject();
            result.add("reservedResources", new JsonArray());
            return Response.ok(result.toString())
                    .header("Content-Type", "application/json")
                    .build();
        }
    }

    public static class AssetStats {
        private String stat_date;
        private String az;
        private Integer wc_asset_count;
        public String getStat_date() {
            return stat_date;
        }
        public void setStat_date(String stat_date) {
            this.stat_date = stat_date;
        }
        public String getAz() {
            return az;
        }
        public void setAz(String az) {
            this.az = az;
        }
        public Integer getWc_asset_count() {
            return wc_asset_count;
        }
        public void setWc_asset_count(Integer wc_asset_count) {
            this.wc_asset_count = wc_asset_count;
        }
        @Override
        public String toString() {
            return "AssetStats{stat_date='" + stat_date + "', az='" + az + "', wc_asset_count=" + wc_asset_count + "}";
        }
    }

    /**
     * GET warmcache asset states
     *
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param response Request parameter
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("assets/warmcacheassetstats")
    @Produces("application/json")
    public Response getWarmCacheAssetStats(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context HttpServletResponse response,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("warmcacheassetstats", null, uriInfo, headers, request);
        String page = "/dashboard/tools/assetsselection.jsp";
        try {
            String sql = "SELECT t1.stat_date, t1.az, t1.wc_asset_count " +
                    "FROM reparo_daily_az_wc_asset_records t1 " +
                    "INNER JOIN ( " +
                    "  SELECT stat_date, az, MAX(created_at) AS max_created_at " +
                    "  FROM reparo_daily_az_wc_asset_records " +
                    "  WHERE stat_date >= DATE_SUB(NOW(), INTERVAL 180 DAY) " +
                    "  GROUP BY stat_date, az " +
                    ") t2 ON t1.stat_date = t2.stat_date AND t1.az = t2.az AND t1.created_at = t2.max_created_at;";
            List<AssetStats> rowsRaw = DBAccess.queryNewDB(AssetStats.class, sql);
            List<Entity> entities = new ArrayList<>();
            for (AssetStats row : rowsRaw) {
                Entity e = new Entity(null, null, null);
                e.set("stat_date", row.stat_date);
                e.set("az", row.az);
                e.set("wc_asset_count", row.wc_asset_count == null ? null : row.wc_asset_count.toString());
                entities.add(e);
            }
            for (Entity en : entities) {
                en.remove("_name");
                en.remove("_type");
                en.remove("_service");
            }
            EntityResult result = new EntityResult(entities);
            result.setTotalNum(entities.size());
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);

            String json = r.finish(output, callback, page).getEntity().toString();

            String acceptEncoding = null;
            List<String> encodings = headers.getRequestHeader("Accept-Encoding");
            if (encodings != null && !encodings.isEmpty()) {
                acceptEncoding = encodings.get(0);
            }
            if (acceptEncoding != null && acceptEncoding.contains("gzip")) {
                ByteArrayOutputStream byteStream = new ByteArrayOutputStream();
                try (GZIPOutputStream gzipStream = new GZIPOutputStream(byteStream)) {
                    gzipStream.write(json.getBytes("UTF-8"));
                }
                byte[] gzipData = byteStream.toByteArray();
                return Response.ok(gzipData)
                        .header("Content-Encoding", "gzip")
                        .header("Content-Type", "application/json")
                        .build();
            } else {
                return Response.ok(json)
                        .header("Content-Type", "application/json")
                        .build();
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get warmcache asset stats: " + uriInfo.getPath());
            return r.finish(output, callback, page);
        }
    }

    /**
     * GET GPU asset statistics aggregated from the `reparo_gpu_assets_audit` table
     * and enriched with index data where available.
     *
     * @param output   Optional output type: json | html (default).
     * @param callback Optional JSONP callback for the response (optional).
     * @param headers  Raw HTTP headers for the request. typically include:
     *                 - Content-Type: application/json
     *                 - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request  The HTTP servlet request.
     * @param response The HTTP servlet response (optional, used by some handlers).
     * @param uriInfo  URI information for the request.
     * @response.representation.200.mediaType application/json
     * @return JSON object including per-GPU-type counts and metadata. Metadata includes:
     *         - total_assets
     *         - healthy_seedetail_count (excludes assets with GPU faults)
     *         - maintenance_count (includes maintenance status OR assets with GPU faults)
     *         - faulty_ticketed_count / faulty_non_ticketed_count (breakdown of maintenance_count)
     *         - onprobation_count (excludes assets with GPU faults)
     *         - onboarding_ticketed_count / onboarding_healthy_count (breakdown of onprobation_count)
     *         - ticket_count
     *         - _children (per-GPU-type aggregation)
     */
    @GET
    @Path("assets/gpuassetstats")
    @Produces("application/json")
    public Response getGpuAssetStats(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context HttpServletResponse response,
            @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("gpuassetstats", null, uriInfo, headers, request);
        try {
            String sql = "SELECT * FROM reparo_gpu_assets_audit";
            List<GpuAssetStats> assetStatsList = DBAccess.query(GpuAssetStats.class, sql);

            EntityResult indexResult = IndexManager.getInstance().find(r.getSource(), "asset*", 999999, true);
            Map<String, Entity> indexMap = new HashMap<>();
            if (indexResult != null && indexResult.getResult() != null) {
                for (Entity e : indexResult.getResult()) {
                    indexMap.put(e.getName(), e);
                }
            }

            int totalAssets = 0;
            int healthySeedetailCount = 0;
            int maintenanceCount = 0;
            int onprobationCount = 0;
            int ticketCount = 0;

            int faultyTicketedCount = 0;
            int faultyNonTicketedCount = 0;
            int onboardingTicketedCount = 0;
            int onboardingHealthyCount = 0;

            class GpuTypeAgg {
                Map<String, Integer> capacityStateCounts = new HashMap<>();
                long availableCoreCount = 0;
                long totalCoreCount = 0;
            }
            Map<String, GpuTypeAgg> typeAggMap = new HashMap<>();

            List<Entity> entities = new ArrayList<>();

            if (assetStatsList != null) {
                for (GpuAssetStats stat : assetStatsList) {
                    totalAssets++;
                    String assetId = stat.getAsset_id();

                    boolean hasTicket = StringUtils.isNotBlank(stat.getTicket_number());
                    if (hasTicket) {
                        ticketCount++;
                    }

                    String capacityState = "n/a";
                    String capacitySubState = "n/a";
                    Entity indexEntity = indexMap.get(assetId);
                    if (indexEntity != null) {
                        String cs = indexEntity.get("capacitystate");
                        if (StringUtils.isNotBlank(cs)) capacityState = cs;

                        String css = indexEntity.get("capacitysubstate");
                        if (StringUtils.isNotBlank(css)) capacitySubState = css;
                    }

                    String healthStatus = stat.getHealth_status();
                    boolean isHealthy = StringUtils.equalsIgnoreCase(healthStatus, "healthy");
                    boolean isSeeDetail = StringUtils.equalsIgnoreCase(healthStatus, "seedetail");
                    boolean isMaintenance = StringUtils.equalsIgnoreCase(healthStatus, "maintenance");

                    boolean isGpuFaulty = (stat.getGpu_lost_count() > 0) && StringUtils.isNotBlank(stat.getFqdn());

                    if (isMaintenance || isGpuFaulty) {
                        maintenanceCount++;
                        if (hasTicket) {
                            faultyTicketedCount++;
                        } else {
                            faultyNonTicketedCount++;
                        }
                    }
                    else if (isHealthy || isSeeDetail) {
                        healthySeedetailCount++;
                    }
                    else {
                        onprobationCount++;
                        if (hasTicket) {
                            onboardingTicketedCount++;
                        } else {
                            onboardingHealthyCount++;
                        }
                    }

                    String gpuType = stat.getGpu_type();
                    if (StringUtils.isNotBlank(gpuType)) {
                        GpuTypeAgg agg = typeAggMap.get(gpuType);
                        if (agg == null) {
                            agg = new GpuTypeAgg();
                            typeAggMap.put(gpuType, agg);
                        }

                        agg.capacityStateCounts.put(capacityState,
                                agg.capacityStateCounts.getOrDefault(capacityState, 0) + 1);

                        boolean isProvisioned = StringUtils.equalsIgnoreCase(capacityState, "provisioned");
                        boolean hasFqdn = StringUtils.isNotBlank(stat.getFqdn());

                        boolean shouldCalculate = isProvisioned || (!isProvisioned && hasFqdn);

                        if (shouldCalculate) {
                            if (isMaintenance) {
                                agg.totalCoreCount += stat.getGpu_total_number();
                                // availableCoreCount += 0
                            } else if (isHealthy || isSeeDetail) {
                                agg.totalCoreCount += stat.getGpu_total_number();
                                long lost = stat.getGpu_lost_count();
                                long available = stat.getGpu_total_number() - lost;
                                if (available < 0) available = 0;
                                agg.availableCoreCount += available;
                            } else {
                                // Other statuses: count = 0, available = 0
                            }
                        }
                    }

                    Entity e = new Entity(null, null, null);
                    e.set("asset_id", stat.getAsset_id());
                    e.set("rack_id", stat.getRack_id());
                    e.set("gpu_type", stat.getGpu_type());
                    e.set("error_message", stat.getError_message());
                    e.set("ticket_number", stat.getTicket_number());
                    e.set("ticket_status", stat.getTicket_status());
                    e.set("fqdn", stat.getFqdn());
                    e.set("audit_time", stat.getAudit_time() != null ? stat.getAudit_time().toString() : "");
                    e.set("health_status", stat.getHealth_status());
                    e.set("gpu_lost_count", String.valueOf(stat.getGpu_lost_count()));
                    e.set("gpu_total_number", String.valueOf(stat.getGpu_total_number()));
                    e.set("capacitystate", capacityState);
                    e.set("capacitysubstate", capacitySubState);

                    entities.add(e);
                }
            }

            EntityResult result = new EntityResult(entities);
            result.setTotalNum(totalAssets);

            Entity metadata = new Entity("metadata", null, null);
            metadata.set("total_assets", String.valueOf(totalAssets));
            metadata.set("healthy_seedetail_count", String.valueOf(healthySeedetailCount));

            double healthyPct = (totalAssets > 0) ? ((double) healthySeedetailCount / totalAssets) * 100.0 : 0.0;
            DecimalFormat df = new DecimalFormat("#.0");
            metadata.set("healthy_seedetail_percentage", df.format(healthyPct));

            metadata.set("maintenance_count", String.valueOf(maintenanceCount));
            metadata.set("faulty_ticketed_count", String.valueOf(faultyTicketedCount));
            metadata.set("faulty_non_ticketed_count", String.valueOf(faultyNonTicketedCount));

            metadata.set("onprobation_count", String.valueOf(onprobationCount));
            metadata.set("onboarding_ticketed_count", String.valueOf(onboardingTicketedCount));
            metadata.set("onboarding_non_ticketed_count", String.valueOf(onboardingHealthyCount));

            metadata.set("ticket_count", String.valueOf(ticketCount));

            JsonArray childrenArray = new JsonArray();
            for (Map.Entry<String, GpuTypeAgg> entry : typeAggMap.entrySet()) {
                String type = entry.getKey();
                GpuTypeAgg agg = entry.getValue();

                JsonObject childObj = new JsonObject();
                childObj.addProperty("gpu_type", type);
                childObj.addProperty("available_core_count", agg.availableCoreCount);

                double availPct = (agg.totalCoreCount > 0) ? ((double) agg.availableCoreCount / agg.totalCoreCount) * 100.0 : 0.0;
                childObj.addProperty("available_core_percentage", df.format(availPct));

                JsonObject capStatsObj = new JsonObject();
                for (Map.Entry<String, Integer> capEntry : agg.capacityStateCounts.entrySet()) {
                    capStatsObj.addProperty(capEntry.getKey(), capEntry.getValue());
                }
                childObj.add("capacity_state_counts", capStatsObj);

                childrenArray.add(childObj);
            }
            metadata.set("_children", childrenArray.toString());

            result.setMetadata(metadata);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);

            return r.finish(callback);

        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get GPU asset stats: " + uriInfo.getPath());
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            return r.finish(callback);
        }
    }

    /**
     * GET GPU report overview with summary statistics.
     *
     * Provides top-level counts derived from `reparo_gpu_assets_audit` such as:
     * total_assets, maintenance_count, healthy_seedetail_count, onprobation_count, ticket_count.
     *
     * @param output   Optional output type: json | html (default).
     * @param callback Optional JSONP callback for the response (optional).
     * @param headers  Raw HTTP headers for the request. Typically include:
     *                 - Content-Type: application/json
     *                 - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request  The HTTP servlet request.
     * @param uriInfo  URI information for the request.
     * @response.representation.200.mediaType application/json
     * @return JSON object with summary statistics for all GPU assets.
     */
    @GET
    @Path("gpureport/overview")
    @Produces("application/json")
    public Response getGpuReportOverview(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("gpureport_overview", null, uriInfo, headers, request);
        try {
            String sql = "SELECT * FROM reparo_gpu_assets_audit";
            List<GpuAssetStats> assetStatsList = DBAccess.query(GpuAssetStats.class, sql);

            int totalAssets = 0;
            int healthySeedetailCount = 0;
            int maintenanceCount = 0;
            int onprobationCount = 0;
            int ticketCount = 0;

            int faultyTicketedCount = 0;
            int faultyNonTicketedCount = 0;
            int onboardingTicketedCount = 0;
            int onboardingNonTicketedCount = 0;

            if (assetStatsList != null) {
                totalAssets = assetStatsList.size();
                for (GpuAssetStats stat : assetStatsList) {
                    boolean hasTicket = StringUtils.isNotBlank(stat.getTicket_number());
                    if (hasTicket) {
                        ticketCount++;
                    }

                    String healthStatus = stat.getHealth_status();
                    boolean isHealthy = StringUtils.equalsIgnoreCase(healthStatus, "healthy");
                    boolean isSeeDetail = StringUtils.equalsIgnoreCase(healthStatus, "seedetail");
                    boolean isMaintenance = StringUtils.equalsIgnoreCase(healthStatus, "maintenance");

                    boolean isGpuFaulty = (stat.getGpu_lost_count() > 0) && StringUtils.isNotBlank(stat.getFqdn());

                    if (isMaintenance || isGpuFaulty) {
                        maintenanceCount++;
                        if (hasTicket) {
                            faultyTicketedCount++;
                        } else {
                            faultyNonTicketedCount++;
                        }
                    }
                    else if (isHealthy || isSeeDetail) {
                        healthySeedetailCount++;
                    }
                    else {
                        onprobationCount++;
                        if (hasTicket) {
                            onboardingTicketedCount++;
                        } else {
                            onboardingNonTicketedCount++;
                        }
                    }
                }
            }

            EntityResult result = new EntityResult();
            Entity metadata = new Entity("stats", null, null);

            metadata.set("total_assets", String.valueOf(totalAssets));
            metadata.set("healthy_seedetail_count", String.valueOf(healthySeedetailCount));

            double healthyPct = (totalAssets > 0) ? ((double) healthySeedetailCount / totalAssets) * 100.0 : 0.0;
            DecimalFormat df = new DecimalFormat("#.0");
            metadata.set("healthy_seedetail_percentage", df.format(healthyPct));

            metadata.set("maintenance_count", String.valueOf(maintenanceCount));
            metadata.set("faulty_ticketed_count", String.valueOf(faultyTicketedCount));
            metadata.set("faulty_non_ticketed_count", String.valueOf(faultyNonTicketedCount));

            metadata.set("onprobation_count", String.valueOf(onprobationCount));
            metadata.set("onboarding_ticketed_count", String.valueOf(onboardingTicketedCount));
            metadata.set("onboarding_non_ticketed_count", String.valueOf(onboardingNonTicketedCount));

            metadata.set("ticket_count", String.valueOf(ticketCount));

            result.setMetadata(metadata);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);

            return r.finish(callback);

        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get GPU report overview: " + uriInfo.getPath());
            return Response.status(PaasStatus.ERROR).entity(e.getMessage()).build();
        }
    }

    /**
     * GET Capacity State statistics for all GPU models.
     *
     * Aggregates capacity state counts for each GPU model (all types). Capacity states
     * are normalized so missing/blank/`n/a` values are grouped under `n/a`.
     *
     * @param output   Optional output type: json | html (default).
     * @param callback Optional JSONP callback for the response (optional).
     * @param headers  Raw HTTP headers for the request. Typically include:
     *                 - Content-Type: application/json
     *                 - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request  The HTTP servlet request.
     * @param uriInfo  URI information for the request.
     * @response.representation.200.mediaType application/json
     * @return JSON object mapping each GPU model to a map of capacity-state -> count.
     */
    @GET
    @Path("gpureport/gpu-type/capacity-state")
    @Produces("application/json")
    public Response getAllGpuCapacityStats(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        return getGpuCapacityStatsInternal(null, output, callback, headers, request, uriInfo);
    }

    /**
     * GET Capacity State statistics for a specific GPU model.
     *
     * Path param {@code gpu-type} selects the GPU model. Aggregation rules:
     * - Use index capacityState when available.
     * - If an asset is missing from index, or capacityState is blank/null or equals `n/a` (case-insensitive),
     *   count it under `n/a`.
     *
     * @param gpuType  Path parameter for GPU model to report on.
     * @param output   Optional output type: json | html (default).
     * @param callback Optional JSONP callback for the response (optional).
     * @param headers  Raw HTTP headers for the request. Typically include:
     *                 - Content-Type: application/json
     *                 - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request  The HTTP servlet request.
     * @param uriInfo  URI information for the request.
     * @response.representation.200.mediaType application/json
     * @return JSON object of capacity-state -> count for the requested GPU model.
     */
    @GET
    @Path("gpureport/{gpu-type}/capacity-state")
    @Produces("application/json")
    public Response getSingleGpuCapacityStats(
            @PathParam("gpu-type") String gpuType,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        return getGpuCapacityStatsInternal(gpuType, output, callback, headers, request, uriInfo);
    }

    private Response getGpuCapacityStatsInternal(String targetGpuType, String output, String callback,
                                                 HttpHeaders headers, HttpServletRequest request, UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("getGpuCapacityStats", null, uriInfo, headers, request);
        try {
            EntityResult indexResult = IndexManager.getInstance().find(r.getSource(), "asset*", 999999, true);
            Map<String, String> indexMap = new HashMap<>();
            if (indexResult != null && indexResult.getResult() != null) {
                for (Entity en : indexResult.getResult()) {
                    String assetId = en.getName();
                    String capState = (String) en.get("capacitystate");
                    indexMap.put(assetId, capState);
                }
            }

            String sql = "SELECT * FROM reparo_gpu_assets_audit";
            List<GpuAssetStats> list = DBAccess.query(GpuAssetStats.class, sql);

            Map<String, Map<String, Integer>> stats = new HashMap<>();

            if (list != null) {
                for (GpuAssetStats gpuAsset : list) {
                    String assetId = gpuAsset.getAsset_id();
                    String gpuType = gpuAsset.getGpu_type();

                    if (StringUtils.isBlank(gpuType)) {
                        continue;
                    }

                    if (StringUtils.isNotBlank(targetGpuType) && !gpuType.equalsIgnoreCase(targetGpuType)) {
                        continue;
                    }

                    String capacityState = indexMap.get(assetId);

                    if (StringUtils.isBlank(capacityState) || "n/a".equalsIgnoreCase(capacityState)) {
                        capacityState = "n/a";
                    }

                    stats.putIfAbsent(gpuType, new HashMap<>());
                    Map<String, Integer> typeStats = stats.get(gpuType);
                    typeStats.put(capacityState, typeStats.getOrDefault(capacityState, 0) + 1);
                }
            }

            JsonObject jsonResponse = new JsonObject();
            if (StringUtils.isNotBlank(targetGpuType)) {
                Map<String, Integer> singleStats = stats.get(targetGpuType);
                if (singleStats == null) {
                    singleStats = new HashMap<>();
                }
                for (Map.Entry<String, Integer> entry : singleStats.entrySet()) {
                    jsonResponse.addProperty(entry.getKey(), entry.getValue());
                }
            } else {
                for (Map.Entry<String, Map<String, Integer>> entry : stats.entrySet()) {
                    JsonObject typeObj = new JsonObject();
                    for (Map.Entry<String, Integer> subEntry : entry.getValue().entrySet()) {
                        typeObj.addProperty(subEntry.getKey(), subEntry.getValue());
                    }
                    jsonResponse.add(entry.getKey(), typeObj);
                }
            }

            return Response.ok(jsonResponse.toString())
                    .header("Content-Type", "application/json")
                    .build();

        } catch (Exception e) {
            LOG.ERROR(this, e, "Gpu Capacity Stats failure: " + uriInfo.getPath());
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            return r.finish(output, callback, null);
        }
    }

    /**
     * GET Availability statistics for all GPU models (aggregated list).
     *
     * @param output   Optional output type: json | html (default).
     * @param callback Optional JSONP callback for the response (optional).
     * @param headers  Raw HTTP headers.
     * @param request  The HTTP servlet request.
     * @param uriInfo  URI information.
     * @return JSON object containing availability stats for all GPU types.
     */
    @GET
    @Path("gpureport/gpu-type/availability")
    @Produces("application/json")
    public Response getAllGpuAvailability(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        return getGpuAvailabilityInternal(null, output, callback, headers, request, uriInfo);
    }

    /**
     * Get GPU availability statistics for a specific GPU type.
     * Calculates available_core_count and available_core_percentage based on capacity state and health status.
     *
     * @param targetGpuType The GPU type to filter by (e.g. 'A100').
     * @param output        Optional output type: json | html (default).
     * @param callback      The JSON callback method (optional).
     * @param headers       HTTP headers.
     * @param request       HTTP servlet request.
     * @param response      HTTP servlet response.
     * @param uriInfo       URI info.
     * @return              JSON response with availability stats for the requested GPU type.
     */
    @GET
    @Path("gpureport/{gpu-type}/availability")
    @Produces("application/json")
    public Response getSingleGpuAvailability(
            @PathParam("gpu-type") String targetGpuType,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context HttpServletResponse response,
            @Context UriInfo uriInfo) {
        return getGpuAvailabilityInternal(targetGpuType, output, callback, headers, request, uriInfo);
    }

    private Response getGpuAvailabilityInternal(String targetGpuType, String output, String callback,
                                                HttpHeaders headers, HttpServletRequest request, UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("getGpuAvailability", null, uriInfo, headers, request);
        try {
            EntityResult indexResult = IndexManager.getInstance().find(r.getSource(), "asset*", 999999, true);
            Map<String, String> capacityMap = new HashMap<>();
            if (indexResult != null && indexResult.getResult() != null) {
                for (Entity en : indexResult.getResult()) {
                    String assetId = en.getName();
                    String capState = (String) en.get("capacitystate");
                    capacityMap.put(assetId, capState);
                }
            }

            String sql = "SELECT asset_id, gpu_type, fqdn, health_status, gpu_lost_count, gpu_total_number FROM reparo_gpu_assets_audit";
            List<GpuAssetStats> assetStatsList = DBAccess.query(GpuAssetStats.class, sql);

            Map<String, long[]> statsAgg = new HashMap<>();

            if (assetStatsList != null) {
                for (GpuAssetStats stat : assetStatsList) {
                    if (stat == null) continue;
                    String gType = stat.getGpu_type();
                    if (StringUtils.isBlank(gType)) continue;

                    if (StringUtils.isNotBlank(targetGpuType) &&
                            !StringUtils.equalsIgnoreCase(targetGpuType, "all") &&
                            !StringUtils.equalsIgnoreCase(targetGpuType, "*")) {
                        if (!StringUtils.equalsIgnoreCase(gType, targetGpuType)) {
                            continue;
                        }
                    }

                    String assetId = stat.getAsset_id();
                    String capacityState = capacityMap.getOrDefault(assetId, "n/a");
                    String healthStatus = stat.getHealth_status();
                    String fqdn = stat.getFqdn();
                    int gpuLost = stat.getGpu_lost_count();
                    int gpuTotal = stat.getGpu_total_number();

                    boolean isProvisioned = StringUtils.equalsIgnoreCase(capacityState, "provisioned");
                    boolean hasFqdn = StringUtils.isNotBlank(fqdn);

                    long availAdd = 0;
                    long totalAdd = 0;
                    boolean includeStats = false;

                    if (isProvisioned || hasFqdn) {
                        if (StringUtils.equalsIgnoreCase(healthStatus, "maintenance")) {
                            availAdd = 0;
                            totalAdd = gpuTotal;
                            includeStats = true;
                        } else if (StringUtils.equalsIgnoreCase(healthStatus, "healthy") ||
                                StringUtils.equalsIgnoreCase(healthStatus, "seedetail")) {
                            availAdd = Math.max(0, gpuTotal - gpuLost);
                            totalAdd = gpuTotal;
                            includeStats = true;
                        }
                    }

                    if (includeStats) {
                        long[] counts = statsAgg.get(gType);
                        if (counts == null) {
                            counts = new long[]{0, 0};
                            statsAgg.put(gType, counts);
                        }
                        counts[0] += availAdd;
                        counts[1] += totalAdd;
                    }
                }
            }

            DecimalFormat df = new DecimalFormat("#.0");

            if (StringUtils.isNotBlank(targetGpuType) &&
                    !StringUtils.equalsIgnoreCase(targetGpuType, "all") &&
                    !StringUtils.equalsIgnoreCase(targetGpuType, "*")) {

                long[] counts = statsAgg.get(targetGpuType);
                long avail = (counts != null) ? counts[0] : 0;
                long total = (counts != null) ? counts[1] : 0;
                double pct = (total > 0) ? ((double) avail / total) * 100.0 : 0.0;

                JsonObject resultJson = new JsonObject();
                resultJson.addProperty("gpu_type", targetGpuType);
                resultJson.addProperty("available_core_count", avail);
                resultJson.addProperty("total_core_count", total);
                resultJson.addProperty("available_core_percentage", df.format(pct));

                return buildJsonResponse(resultJson.toString(), callback);
            } else {
                JsonArray resultArray = new JsonArray();
                for (Map.Entry<String, long[]> entry : statsAgg.entrySet()) {
                    String gType = entry.getKey();
                    long[] counts = entry.getValue();
                    long avail = counts[0];
                    long total = counts[1];
                    double pct = (total > 0) ? ((double) avail / total) * 100.0 : 0.0;

                    JsonObject item = new JsonObject();
                    item.addProperty("gpu_type", gType);
                    item.addProperty("available_core_count", avail);
                    item.addProperty("total_core_count", total);
                    item.addProperty("available_core_percentage", df.format(pct));
                    resultArray.add(item);
                }

                JsonObject root = new JsonObject();
                root.add("result", resultArray);
                return buildJsonResponse(root.toString(), callback);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get GPU availability: " + uriInfo.getPath());
            return Response.status(PaasStatus.ERROR).entity(e.getMessage()).build();
        }
    }

    private Response buildJsonResponse(String jsonString, String callback) {
        if (StringUtils.isNotBlank(callback)) {
            return Response.ok(callback + "(" + jsonString + ")").build();
        }
        return Response.ok(jsonString).build();
    }


    /**
     * GET comprehensive GPU assets information.
     *
     * Returns detailed GPU asset records merged from `reparo_gpu_assets_audit` and index data.
     * Supports field selection via the `fields` query parameter (comma-separated).
     *
     * Filters:
     * - Any query parameter that starts with `filter_` is treated as a filter on a database column.
     * - The column name is the substring after the `filter_` prefix and is matched case-insensitively
     *   against the declared field names of the `GpuAssetStats` class.
     * - Only exact column names are accepted; invalid or non-existent column names will produce a JSON
     *   error response.
     * - Multiple `filter_` parameters are supported and are combined with logical AND when building
     *   the query (e.g. `?filter_asset_id=server123&filter_gpu_type=v100`).
     * - Example usage:
     *     - `?filter_asset_id=server123`
     *     - `?filter_gpu_type=v100&filter_rackid=rack-1`
     *
     * @param uriInfo  URI information for parsing dynamic filter and query params.
     * @param headers  Raw HTTP headers for the request. Typically include:
     *                 - Content-Type: application/json
     *                 - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request  The HTTP servlet request.
     * @param fieldsParam Optional comma-separated list of fields to include (e.g. `asset_id,gpu_type`).
     * @param output   Optional output type: json | html (default).
     * @param callback Optional JSONP callback for the response (optional).
     * @response.representation.200.mediaType application/json
     * @return JSON array of asset objects. Each object includes merged fields; if `fields` is provided,
     *         only those fields will be returned per record.
     */
    @GET
    @Path("gpureport/assetsinfo/")
    @Produces("application/json")
    public Response getGpuAssetsInfo(
            @Context UriInfo uriInfo,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @QueryParam("fields") String fieldsParam,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback) {

        EntityResponse r = new EntityResponse("gpuAssetsInfo", null, uriInfo, headers, request);

        try {
            Set<String> validDbColumns = new HashSet<>();
            for (java.lang.reflect.Field f : GpuAssetStats.class.getDeclaredFields()) {
                validDbColumns.add(f.getName().toLowerCase());
            }

            Map<String, String> dbFilters = new HashMap<>();
            javax.ws.rs.core.MultivaluedMap<String, String> queryParams = uriInfo.getQueryParameters();

            for (String key : queryParams.keySet()) {
                if (key.startsWith("filter_") && key.length() > 7) {
                    String cleanKey = key.substring(7).toLowerCase();
                    String value = queryParams.getFirst(key);


                    if (!validDbColumns.contains(cleanKey)) {
                        JsonObject err = new JsonObject();
                        err.addProperty("error", "Invalid or non-existent filter column: " + cleanKey);
                        return Response.status(Response.Status.BAD_REQUEST)
                                .entity(err.toString())
                                .type("application/json")
                                .build();
                    }
                    dbFilters.put(cleanKey, value);
                }
            }

            StringBuilder sql = new StringBuilder("SELECT * FROM reparo_gpu_assets_audit");
            if (!dbFilters.isEmpty()) {
                sql.append(" WHERE ");
                boolean first = true;
                for (Map.Entry<String, String> entry : dbFilters.entrySet()) {
                    if (!first) sql.append(" AND ");
                    String col = entry.getKey();
                    String val = entry.getValue();
                    String safeVal = val.replace("'", "''");
                    sql.append(col).append(" = '").append(safeVal).append("'");
                    first = false;
                }
            }

            List<GpuAssetStats> dbList = DBAccess.query(GpuAssetStats.class, sql.toString());
            EntityResult indexResult = IndexManager.getInstance().find(r.getSource(), "asset*", 999999, true);
            Map<String, Entity> indexMap = new HashMap<>();
            if (indexResult != null && indexResult.getResult() != null) {
                for (Entity e : indexResult.getResult()) {
                    String name = e.getName();
                    if (name != null) {
                        indexMap.put(name.trim().toLowerCase(), e);
                    }
                }
            }

            Set<String> requestedFields = null;
            if (StringUtils.isNotBlank(fieldsParam)) {
                requestedFields = new HashSet<>();
                for (String f : fieldsParam.split(",")) {
                    if (StringUtils.isNotBlank(f)) {
                        requestedFields.add(f.trim().toLowerCase());
                    }
                }
            }

            JsonArray jsonArray = new JsonArray();
            java.lang.reflect.Field[] fields = GpuAssetStats.class.getDeclaredFields();

            if (dbList != null) {
                for (GpuAssetStats stat : dbList) {
                    JsonObject jsonObj = new JsonObject();
                    String assetId = stat.getAsset_id();

                    for (java.lang.reflect.Field f : fields) {
                        f.setAccessible(true);
                        String fieldName = f.getName();

                        if (requestedFields == null || requestedFields.contains(fieldName.toLowerCase())) {
                            Object val = f.get(stat);
                            if (val != null) {
                                if (val instanceof Number) {
                                    jsonObj.addProperty(fieldName, (Number) val);
                                } else if (val instanceof Boolean) {
                                    jsonObj.addProperty(fieldName, (Boolean) val);
                                } else {
                                    jsonObj.addProperty(fieldName, val.toString());
                                }
                            }
                        }
                    }

                    Entity entity = (assetId != null) ? indexMap.get(assetId.trim().toLowerCase()) : null;

                    if (requestedFields == null || requestedFields.contains("capacitystate")) {
                        String cs = (entity != null) ? (String) entity.get("capacitystate") : null;
                        if (cs != null) jsonObj.addProperty("capacitystate", cs);
                    }

                    if (requestedFields == null || requestedFields.contains("capacitysubstate")) {
                        String css = (entity != null) ? (String) entity.get("capacitysubstate") : null;
                        if (css != null) jsonObj.addProperty("capacitysubstate", css);
                    }

                    jsonArray.add(jsonObj);
                }
            }

            return Response.ok(jsonArray.toString())
                    .header("Content-Type", "application/json")
                    .build();

        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get assets info: " + uriInfo.getPath());
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            return r.finish(output, callback, null);
        }
    }

    /**
     * GET low power GPU racks report.
     *
     * @param output   Optional output type: json | html (default).
     * @param callback Optional JSONP callback for the response (optional).
     * @param headers  Raw HTTP headers.
     * @param request  The HTTP servlet request.
     * @param uriInfo  URI information.
     * @return JSON object containing low power GPU racks report.
     */
    @GET
    @Path("gpureport/lowpowerracks")
    @Produces("application/json")
    public Response getLowPowerGpuRacks(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("LowPowerGPURacks", null, uriInfo, headers, request);
        try {
            int totalNum = 0;
            List<Entity> entities = new ArrayList<>();
            String sql = "SELECT * FROM reparo_gpu_rack_power";
            List<RackPowerReport> gpuRackList = DBAccess.query(RackPowerReport.class, sql);
            if (gpuRackList != null) {
                for (RackPowerReport rack : gpuRackList) {
                    Entity e = new Entity(Entity.ECAM_SERVICE, "Rack", rack.getRack_id());
                    e.set("rack_id", rack.getRack_id());
                    e.set("avg_24hr_watts", rack.getAvg_24hr_watts());
                    e.set("max_24hr_watts", rack.getMax_24hr_watts());
                    e.set("avg_weekly_watts", rack.getAvg_weekly_watts());
                    e.set("max_weekly_watts", rack.getMax_weekly_watts());
                    entities.add(e);
                    totalNum++;

                    // check if power date is stale (not updated for > 24hr)
                    Date now = new Date();
                    Date updateTime = rack.getUpdate_time();
                    long diff = now.getTime() - updateTime.getTime();
                    if (diff > 24 * 60 * 60 * 1000) {
                        LOG.WARN(this, "Power data for GPU rack " + rack.getRack_id() + " is stale (last update: " + updateTime + ")");
                    }
                }
            }
            EntityResult result = new EntityResult(entities);
            result.setTotalNum(totalNum);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
            return r.finish(callback);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get low power GPU racks: " + uriInfo.getPath());
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            return r.finish(callback);
        }
    }

    /**
     * GET idle power racks report.
     *
     * @param output   Optional output type: json | html (default).
     * @param callback Optional JSONP callback for the response (optional).
     * @param headers  Raw HTTP headers.
     * @param request  The HTTP servlet request.
     * @param uriInfo  URI information.
     * @return JSON object containing idle power racks report.
     */
    @GET
    @Path("idlepowerracks")
    @Produces("application/json")
    public Response getIdlePowerRacks(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("IdlePowerRacks", null, uriInfo, headers, request);

        try {
            int totalNum = 0;
            List<Entity> entities = new ArrayList<>();
            String sql = "SELECT * FROM reparo_idle_rack_power";
            List<RackPowerReport> gpuRackList = DBAccess.query(RackPowerReport.class, sql);
            if (gpuRackList != null) {
                for (RackPowerReport rack : gpuRackList) {
                    Entity e = new Entity(Entity.ECAM_SERVICE, "Rack", rack.getRack_id());
                    e.set("rack_id", rack.getRack_id());
                    e.set("platform", rack.getPlatform());
                    e.set("sku", rack.getSku());
                    e.set("rack_onboarded", rack.getRack_onboarded());
                    e.set("avg_24hr_watts", rack.getAvg_24hr_watts());
                    e.set("max_24hr_watts", rack.getMax_24hr_watts());
                    e.set("avg_weekly_watts", rack.getAvg_weekly_watts());
                    e.set("max_weekly_watts", rack.getMax_weekly_watts());
                    e.set("assets_total", rack.getAssets_total());
                    e.set("assets_used", rack.getAssets_used());
                    e.set("assets_free", rack.getAssets_free());
                    e.set("assets_provisioned", rack.getAssets_provisioned());
                    e.set("assets_allocated", rack.getAssets_allocated());
                    e.set("assets_warmcache", rack.getAssets_warmcache());
                    e.set("assets_coldcache", rack.getAssets_coldcache());
                    entities.add(e);
                    totalNum++;

                    // check if power date is stale (not updated for > 24hr)
                    Date now = new Date();
                    Date updateTime = rack.getUpdate_time();
                    long diff = now.getTime() - updateTime.getTime();
                    if (diff > 24 * 60 * 60 * 1000) {
                        LOG.WARN(this, "Power data for idle rack " + rack.getRack_id() + " is stale (last update: " + updateTime + ")");
                    }
                }
            }
            EntityResult result = new EntityResult(entities);
            result.setTotalNum(totalNum);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
            return r.finish(callback);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get idle power racks report: " + uriInfo.getPath());
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            return r.finish(callback);
        }
    }

    /**
     * Servers rendering via the in-memory typeahead query index lookup of type server and
     * an scan based on the type (i.e. SACHECK).
     *
     * @param type   Server type to search: * | Faulty
     * @param page   Optional page to display output: /dashboard/inst.jsp (default)
     * @param filter   Servers to filter on in ui (optional).
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("servers/{type}")
    @Produces("application/json")
    public Response searchServers(
        @PathParam("type") final String type,
        @QueryParam("page") String page,
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("searchServers",
            "server*" + type, uriInfo, headers, request);
        r.setFilter(filter);

        String opage;
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        } else {
            opage = "/dashboard/" + ("*".equals(type) ? "servers.jsp" : "decommed".equals(type) ? "decommed.jsp" : "sacheck.jsp");
        }

        if("*".equals(type) && StringUtils.containsIgnoreCase(filter, "computetype:=C3hypervisor")) {
        	opage = "/dashboard/hypervisors.jsp";
        }
        try {
            Validate.notEmpty(type, "The search type may not be empty.");

            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, opage);
            }

            EntityResult result = IndexManager.getInstance().find(r.getSource(),
                "server*" + ("*".equals(type) ? "" : type), 999999, true);
            if (result != null) {
            	Servers.serverExtensions(r.getSource(), result);
                Entity e = new Entity("metrics", null, null);
                e.set("totalcount",  String.valueOf(result.getTotalNum()));

                addMap(result, e, "computeProfiles", StateConstants.COMPUTETYPE, true, false);
                addMap(result, e, "osProfiles", StateConstants.OSPROFILE, false, true);
                addMap(result, e, "cosProfiles", StateConstants.CLASS_OF_SERVICE, false, true);
                addMap(result, e, "healthStatus", StateConstants.HEALTHSTATUS, true, false);
                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                    if("*".equals(type) && StringUtils.containsIgnoreCase(filter, "computetype:=C3hypervisor")) {
                    	EntityResult result0 = (EntityResult)CacheManager.getInstance().get("C3hypervisor.query.result");
                    	if(result0==null || result0.getTotalNum()==0) {
                    		Servers.serverExtensionsWithPing(r.getSource(), result);
                    		if(result!=null || result.getTotalNum()>0) {
                    			CacheManager.getInstance().set("C3hypervisor.query.result", result, CacheManager.REPORT_TIMEOUT);
                    		}
                    	}else {
                    		result = result0;
                    	}
                    }
                    result.setMetadata(e);
                    r.setResult(result);
                } else if (StringUtils.isBlank(filter) && "decommed".equals(type)) {
                    result.setMetadata(e);
                    r.setResult(result);
                } else {
                    EntityResult emptyResult = new EntityResult();
                    List<Entity> entityList = new ArrayList<Entity>();
                    emptyResult.setResult(entityList);
                    emptyResult.setMetadata(e);
                    emptyResult.setIndexTime(result.getIndexTime());
                    r.setResult(emptyResult);
                }
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Server search failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }

        return r.finish(output, callback, opage);
    }

    /**
     * Instances rendering via the in-memory typeahead query index lookup of type instance and
     * an scan based on the type (i.e. SACHECK).
     *
     * @param type   Instance type to search: * | SACHECK
     * @param filter   Instances to filter on in ui (optional).
     * @param page   Optional page to display output: /dashboard/inst.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("instances/{type}")
    @Produces("application/json")
    public Response searchInstances(
        @PathParam("type") final String type,
        @QueryParam("page") String page,
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("searchInstances",
            "inst*" + type, uriInfo, headers, request);
        r.setFilter(filter);

        String opage = "/dashboard/" + ("*".equals(type) ? "inst.jsp" : "isacheck.jsp");
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(type, "The search type may not be empty.");
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, opage);
            }

            EntityResult result = IndexManager.getInstance().find(r.getSource(),
                "inst*" + ("*".equals(type) ? "" : type), 999999, true);
            if (result != null) {
                Servers.serverExtensions(r.getSource(), result);
                r.setResult(result);
            }
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Instance search failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }
        return r.finish(output, callback, opage);
    }

    /**
     * VM rendering via the in-memory typeahead query index lookup of type VM and
     * an scan based on the type (i.e. SACHECK).
     *
     * @param type   Server type to search: * | Faulty
     * @param filter   Servers to filter on in ui (optional).
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("vms/{type}")
    @Produces("application/json")
    public Response searchVMs(
        @PathParam("type") String type,
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("searchVMs",
            "vm*" + type, uriInfo, headers, request);
        r.setFilter(filter);

        final String page = "/dashboard/" + ("*".equals(type) ? "vms.jsp" : "reclaim".equals(type) ? "vmreclaim.jsp" :"vsacheck.jsp");

        if ("noncompliant".equals(type)) {
            filter = "compliant:=false";
            type = "*";
        }
        if ("reclaim".equals(type)) {
            type = "*";
            filter = "assetstatus:=decommed,adminnotes:*ceilometer";
        }
        try {
            Validate.notEmpty(type, "The search type may not be empty.");

            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, page);
            }

            EntityResult result = IndexManager.getInstance().find(r.getSource(),
                "vm*" + ("*".equals(type) ? "" : type), 999999, true);
            if (result != null) {
                Entity e = new Entity("metrics", null, null);
                e.set("totalcount",  String.valueOf(result.getTotalNum()));
                e.set("compliant",  String.valueOf(result.countEntities(StateConstants.COMPLIANT, "true")));
                e.set("nonCompliant",  String.valueOf(result.countEntities(StateConstants.COMPLIANT, "false")));
                e.set("unknown",  String.valueOf(result.countEntities(StateConstants.COMPLIANT, "unknown")));
                addMap(result, e, "assetProfiles", StateConstants.ASSETSTATUS, true, false);
                addMap(result, e, "osProfiles", StateConstants.OSPROFILE, false, true);
                addMap(result, e, "cosProfiles", StateConstants.CLASS_OF_SERVICE, false, true);

                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                    result.setMetadata(e);
                    Servers.serverExtensions(r.getSource(), result);
                    r.setResult(result);
                } else {
                    EntityResult emptyResult = new EntityResult();
                    List<Entity> entityList = new ArrayList<Entity>();
                    emptyResult.setResult(entityList);
                    emptyResult.setMetadata(e);
                    emptyResult.setIndexTime(result.getIndexTime());
                    r.setResult(emptyResult);
                }
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "VM search failure: " + uriInfo.getPath());
            return r.finish(output, callback, page);
        }

        return r.finish(output, callback, page);
    }


	/**
	 * Retrieve all the servers that is configured for reboot self service.
	 *
	 * @param user
	 *            the user to pick his servers: * | LDAP account (only to admin
	 *            session)
	 * @param filter
	 *            Servers to filter on in ui (optional).
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param response
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("rebootable_hvs/{user}")
	@Produces("application/json")
	public Response searchRebootableHvs(@PathParam("user") String user, @QueryParam("filter") String filter,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("rebootable_hvs", "hv*" + user, uriInfo, headers, request);
		r.setFilter(filter);

		final String page = "/dashboard/rebootselfservice.jsp";

		boolean isAdmin = "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN));

		if (!isAdmin)
			user = "*";
		else{
			if (!"*".equals(user)) //admin is doing mock
				isAdmin = false;
		}
		try {
			Validate.notEmpty(user, "The search user may not be empty.");

			if ("*".equals(user)) {
				String loginUser = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
				if (StringUtils.isBlank(loginUser)) {
					r.getStatus().setStatusCode(PaasStatus.NOTFOUND);
					r.getStatus().setMessage("You need to login.");
					return r.finish(output, callback, page);
				}
				user = loginUser;
			}

			if (!IndexManager.getInstance().hasIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("The search index is currently offline.");
				return r.finish(output, callback, page);

			}

			boolean isUserAllowed = false;

			List<String> userDls = AuthManager.getInstance().getGroups(user);

			LOG.DEBUG(this, user + " DL: " + StringUtils.join(userDls, ","));

			Collection<String> dls = RebootSelfServiceManager.getInstance().getTenantDLMap().values();

			LOG.DEBUG(this, user + " allowed DL: " + StringUtils.join(dls, ","));

			if (dls.contains(user))
				isUserAllowed = true;

			for (String group : userDls) {
				if (dls.contains(group)) {
					isUserAllowed = true;
				}
			}

			if (!isUserAllowed) {
				r.getStatus().setStatusCode(PaasStatus.NOTFOUND);
				r.getStatus().setMessage("The given user " + user + " is not allowed to use reboot self service");
				return r.finish(output, callback, page);
			}

			EntityResult filtered = new EntityResult(new ArrayList<Entity>());

			RebootSelfServiceManager.CacheSession session =
					RebootSelfServiceManager.getInstance().startCacheSession(r);

			if (session == null){
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("The search index has internal issues.");
				return r.finish(output, callback, page);
			}

			try{
				EntityResult result = RebootSelfServiceManager.getInstance().getRebootableServers(r, session);
				if (result.getResult().size() > 0) {
					//filter out HVs which is not related.
					LOG.INFO(this, String.format("found %d servers", result.getResult().size()));
					for (Entity en : result.getResult()) {
						RebootSelfServiceManager.getInstance().updateVMInfo(session, en);
						boolean ownVMs = RebootSelfServiceManager.getInstance().updateRebootPermission(session, en, user, userDls, isAdmin);
						if(ownVMs){ //filter out HVs which is not related.

							filtered.appendResult(en);
						}
					}
				}

				if(filtered.getResult().isEmpty()){
					r.getStatus().setMessage("No result found.");
				}

				filtered.setIndexTime(result.getIndexTime());
				r.setResult(filtered);
				r.getStatus().setStatusCode(PaasStatus.OK);

			} finally{
				session.close();
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "rebootable HV search failure: " + uriInfo.getPath());
			return r.finish(output, callback, page);
		}

		return r.finish(output, callback, page);
	}

	/**
     * Retrieve all VMs and Servers that appear down according to the discovery index.
     *
     * @param filter   Servers to filter on in ui (optional).
     * @param output   Optional output type: json | html (default)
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
    @Path("downserversandvms")
    @Produces("application/json")
    public Response searchDownServersAndVMs(
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("downserversandvms", null, uriInfo, headers, request);
        r.setFilter(filter);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.DISCOVERY_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The discovery index is currently offline.");
                return r.finish(output, callback, "/dashboard/downserversandvms.jsp");
            }

            DiscoveryIndex sindex = (DiscoveryIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.DISCOVERY_INDEX);
            int vmCount = 0;
            int serverCount = 0;
            int kvmCount = 0;
            HashSet<Entity> results = new HashSet<Entity>();
            if (sindex != null && sindex.getList() != null) {
            	for (Entity entity : sindex.getList()) {
            		if (IndexManager.SERVER.equals(entity.getType())) {
            			if ("false".equals(entity.get(StateConstants.PINGSTATUS))) {
                            serverCount++;
                            Servers.serverExtensions(r.getSource(), entity);
            				results.add(entity);
            			}
            		} else if (IndexManager.VM.equals(entity.getType())) {
            			if ("false".equals(entity.get(StateConstants.PINGSTATUS))) {
                            vmCount++;
                            Servers.serverExtensions(r.getSource(), entity);
            				results.add(entity);
            			}
            		} else if (IndexManager.KVM.equals(entity.getType())) {
            			if ("false".equals(entity.get(StateConstants.PINGSTATUS))) {
                            kvmCount++;
                            Servers.serverExtensions(r.getSource(), entity);
            				results.add(entity);
            			}
            		}
            	}
            }
            EntityResult result = new EntityResult(new ArrayList<Entity>(results));
            if (StringUtils.isNotBlank(filter)) {
                result = result.applyFilter(filter, false);
            }
            if (sindex != null) {
                result.setIndexTime(sindex.getIndexTime());
            }

            Entity e = new Entity("metrics", null, null);
        	e.set("totalcount", String.valueOf(results.size()));
        	e.set("servercount", String.valueOf(serverCount));
        	e.set("vmcount", String.valueOf(vmCount));
        	e.set("kvmcount", String.valueOf(kvmCount));

            result.setMetadata(e);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from discovery index: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/downserversandvms.jsp");
        }

        return r.finish(output, callback, "/dashboard/downserversandvms.jsp");
    }

    /**
     * Retrieve all diagnostics details from the diagnostics index.
     *
     * @param filter   Diagnostics to filter on in ui (optional).
     * @param output   Optional output type: json | html (default)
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
    @Path("assetdiagnostics")
    @Produces("application/json")
    public Response assetdiagnostics(
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("assetdiagnostics", null, uriInfo, headers, request);
        r.setFilter(filter);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.DIAGNOSTICS_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The diagnostics index is currently offline.");
                return r.finish(output, callback, "/dashboard/assetdiagnostics.jsp");
            }

            DiagnosticsIndex sindex = (DiagnosticsIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.DIAGNOSTICS_INDEX);
            EntityResult result = sindex.getEntities();
            if (result != null) {
                Entity e = new Entity("metrics", null, null);
                e.set("totalcount",  String.valueOf(result.getTotalNum()));
                int healthy = result.countEntities(StateConstants.STATUS, "Healthy");
                e.set("healthy",  String.valueOf(healthy));
                e.set("unhealthy",  String.valueOf(result.getTotalNum() - healthy));
                int ok = result.countEntities("modelstatus", "OK");
                e.set("modelok",  String.valueOf(ok));
                e.set("modelerror",  String.valueOf(result.getTotalNum() - ok));
                ok = result.countEntities("networkstatus", "OK");
                e.set("networkok",  String.valueOf(ok));
                e.set("networkerror",  String.valueOf(result.getTotalNum() - ok));
                addMap(result, e, "lomMethods", "method", true, false);
                addMap(result, e, "lomStatuses", "status", true, false);

                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                    result.setMetadata(e);
                    Servers.serverExtensions(r.getSource(), result);
                    r.setResult(result);
                } else {
                    EntityResult emptyResult = new EntityResult();
                    List<Entity> entityList = new ArrayList<Entity>();
                    emptyResult.setResult(entityList);
                    emptyResult.setMetadata(e);
                    emptyResult.setIndexTime(result.getIndexTime());
                    r.setResult(emptyResult);
                }
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from diagnostics index: " +
                uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/assetdiagnostics.jsp");
        }

        return r.finish(output, callback, "/dashboard/assetdiagnostics.jsp");
    }

    
    /**
     * Retrieve all VCenters from the discovery index.
     *
     * @param output   Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("vcenters")
    @Produces("application/json")
    public Response searchVCenters(
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("vcenters", null, uriInfo, headers, request);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.DISCOVERY_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The discovery index is currently offline.");
                return r.finish(output, callback, "/dashboard/vcenters.jsp");
            }

            HashSet<Entity> results = new HashSet<Entity>();
            DiscoveryIndex sindex = (DiscoveryIndex) IndexManager.getInstance().getIndex(r.getSource(), IndexManager.DISCOVERY_INDEX);
            if (sindex != null && sindex.getList() != null) {
            	for (Entity entity : sindex.getList()) {
            		if ("VCenter".equals(entity.getType())) {
            			results.add(entity);
            		}
            	}
            }

            EntityResult result = new EntityResult();
            if (sindex != null) {
                result.setIndexTime(sindex.getIndexTime());
            }
            result.setResult(new ArrayList<Entity>(results));
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from discovery index: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/vcenters.jsp");
        }

        return r.finish(output, callback, "/dashboard/vcenters.jsp");
    }

    */
    /**
     * Retrieve all servers in a VCenter.
     *
     * @param output   Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param name Path parameter: name
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("vcenter/{name}")
    @Produces("application/json")
    public Response searchVCenter(
        @PathParam("name") final String name,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("vcenter", null, uriInfo, headers, request);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The typeahead index is currently offline.");
                return r.finish(output, callback, "/dashboard/vcenter.jsp");
            }

            EntityResult result = IndexManager.getInstance().find(r.getSource(),
                "server*", 999999, true);
            if (result != null) {
                List<Entity> entities = result.getResult();
                List<Entity> serversInVCenter = new ArrayList<Entity>();
                for (Entity server : entities) {
            	    if (name.equals(server.get(StateConstants.MANAGER))) {
            		    Servers.serverExtensions(r.getSource(), server);
            		    serversInVCenter.add(server);
            	    }
                }

                Entity metadata = new Entity("vcenter", null, name);
                metadata.set("vcenter", name);

                EntityResult er = new EntityResult();
                er.setMetadata(metadata);
                er.setResult(serversInVCenter);

                r.setResult(er);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from typeahead index: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/vcenter.jsp");
        }

        return r.finish(output, callback, "/dashboard/vcenter.jsp");
    }
	*/
    /**
     * Retrieve all sunset apps.
     *
     * @param page   Optional page to display output: /dashboard/sunsetapps.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("sunsetapps")
    @Produces("application/json")
    public Response sunsetapps(
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("sunsetapps", null, uriInfo, headers, request);
        String opage = "/dashboard/sunsetapps.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The typeahead index is currently offline.");
                return r.finish(output, callback, opage);
            }

            int sunsetCount = 0;
            int decommedCount = 0;
            List<Entity> results = new ArrayList<Entity>();
            SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX);
            if (sindex != null && sindex.getList() != null) {
            	for (Entity entity : sindex.getList()) {
            		if (IndexManager.APPLICATION.equals(entity.getType())) {
            			String status = entity.get(StateConstants.STATUS);
            			if ("sunset".equalsIgnoreCase(status)) {
            				sunsetCount++;
            				results.add(entity);
            			} else if ("decommed".equalsIgnoreCase(status)) {
            				decommedCount++;
            				results.add(entity);
            			}
            		}
            	}
            }

            Entity metadata = new Entity("sunsetmetrics", null, null);
            metadata.set("totalcount", String.valueOf(sunsetCount + decommedCount));
        	metadata.set("sunsetcount", String.valueOf(sunsetCount));
        	metadata.set("decommedcount", String.valueOf(decommedCount));

            EntityResult result = new EntityResult(new ArrayList<Entity>(results));
            if (sindex != null) {
                result.setIndexTime(sindex.getIndexTime());
            }
            result.setMetadata(metadata);
            result.setResult(results);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from typeahead index: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }
        return r.finish(output, callback, opage);
    }

    /**
     * Retrieve all ESX servers according to the discovery index.
     *
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("esx")
    @Produces("application/json")
    public Response esxservers(
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("esxservers", null, uriInfo, headers, request);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.DISCOVERY_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The discovery index is currently offline.");
                return r.finish(output, callback, "/dashboard/esxservers.jsp");
            }

            int rootCount = 0;
            int serverDownCount = 0;
            int loginFailedCount = 0;
            int naCount = 0;
            DiscoveryIndex sindex = (DiscoveryIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.DISCOVERY_INDEX);
            HashSet<Entity> results = new HashSet<Entity>();
            if (sindex != null && sindex.getList() != null) {
            	for (Entity entity : sindex.getList()) {
            		if (IndexManager.SERVER.equals(entity.getType())) {
            			if (StateConstants.COMPUTETYPE_ESX.equalsIgnoreCase(entity.get(StateConstants.COMPUTETYPE))) {
            				if ("root".equalsIgnoreCase(entity.get(StateConstants.SSH))) {
            					rootCount++;
            				} else if ("Server down".equalsIgnoreCase(entity.get(StateConstants.SSH))) {
            					serverDownCount++;
            				} else if ("Login failed".equalsIgnoreCase(entity.get(StateConstants.SSH))) {
            					loginFailedCount++;
            				} else if ("n/a".equalsIgnoreCase(entity.get(StateConstants.SSH))) {
            					naCount++;
            				}
            				results.add(entity);
            			}
            		}
            	}
            }

            Entity metadata = new Entity("esxmetrics", null, null);
            metadata.set("totalCount", String.valueOf(rootCount + serverDownCount + loginFailedCount + naCount));
        	metadata.set("rootCount", String.valueOf(rootCount));
        	metadata.set("serverDownCount", String.valueOf(serverDownCount));
        	metadata.set("loginFailedCount", String.valueOf(loginFailedCount));
        	metadata.set("naCount", String.valueOf(naCount));

            EntityResult result = new EntityResult(new ArrayList<Entity>(results));
            if (sindex != null) {
                result.setIndexTime(sindex.getIndexTime());
            }
            result.setMetadata(metadata);
            result.setResult(new ArrayList<Entity>(results));
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from discovery index: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/esxservers.jsp");
        }

        return r.finish(output, callback, "/dashboard/esxservers.jsp");
    }
*/
    /**
     * Retrieve all Unprovisioned assets according to the typeahead index.
     *
     * @param filter   Diagnostics to filter on in ui (optional).
     * @param output   Optional output type: json | html (default)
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
    @Path("unprovisioned")
    @Produces("application/json")
    public Response unprovisionedassets(
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("unprovisionedassets", null, uriInfo, headers, request);
        r.setFilter(filter);
        try {
            SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX);
            if (sindex == null || sindex.getList() == null) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The typeahead index is currently offline.");
                return r.finish(output, callback, "/dashboard/unprovisioned.jsp");
            }
            List<Entity> results = new ArrayList<Entity>();
            Map<String, String> rackAZMap = RackAZMapUtil.getOrLoadRackAZMap();
            for (Entity s : sindex.getList()) {
                if (IndexManager.ASSET.equals(s.getType())) {
                    if ("Used".equalsIgnoreCase(s.get(StateConstants.STATE))) {
                        continue;
                    }
                    if(StringUtils.equalsIgnoreCase(output, "csv")) {
                    	s.remove(StateConstants.JOB_ID);
                    	s.remove(StateConstants.JOB_STATUS);
                    	s.remove(StateConstants.JOB_DATE);
                    	s.remove(StateConstants.JOB_TICKET);
                    	s.remove(StateConstants.FAULT);
                    	s.remove(StateConstants.FAULTACTION);
                    	s.remove(StateConstants.FAULTCODE);
                    	try {
	                    	String azFromMap = rackAZMap.get(s.get(StateConstants.RACKID));
	                        s.set("availabilityzone", azFromMap != null ? azFromMap : "");
                    	}catch(Exception ignore) {}
                    }
                    results.add(s);
                }
            }
            EntityResult result = new EntityResult(new ArrayList<Entity>(results));
            if (StringUtils.isNotBlank(filter)) {
                result = result.applyFilter(filter, false);
            }
            result.setIndexTime(sindex.getIndexTime());
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from typeahead index: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/unprovisioned.jsp");
        }

        return r.finish(output, callback, "/dashboard/unprovisioned.jsp");
    }

    /**
     * Retrieve all coldCache or warmCache assets according to the typeahead index.
     *
     * @param cacheType   coldaCache or warmCache
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("cache")
    @Produces("application/json")
    public Response cacheassets(
            @QueryParam("filter") String filter,
            @QueryParam("cacheType") String cacheType,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("cacheassets", null, uriInfo, headers, request);
        r.setFilter(filter);
        try {
            SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX);
            if (sindex == null || sindex.getList() == null) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The typeahead index is currently offline.");
                return r.finish("json");
            }
            List<Entity> results = new ArrayList<Entity>();
            for (Entity s : sindex.getList()) {
                if (IndexManager.ASSET.equals(s.getType())) {
                    if (!(cacheType.equalsIgnoreCase(s.get(StateConstants.CAPACITY_STATE)))) {
                        continue;
                    }
                    results.add(s);
                }
            }
            EntityResult result = new EntityResult(new ArrayList<Entity>(results));
            if (StringUtils.isNotBlank(filter)) {
                result = result.applyFilter(filter, false);
            }
            result.setIndexTime(sindex.getIndexTime());
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from typeahead index: " + uriInfo.getPath());
            return r.finish("json", callback, null);
        }

        return r.finish("json", callback, null);
    }

    /**
     * Retrieve all KVMs from the typeahead index.
     *
     * @param type   Server type to search: * | Faulty
     * @param output   Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param filter Optional query parameter: filter
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("kvms/{type}")
    @Produces("application/json")
    public Response searchKVMs(
        @PathParam("type") String type,
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("searchKVMs",
            "kvm*" + type, uriInfo, headers, request);
        r.setFilter(filter);

        try {
            Validate.notEmpty(type, "The search type may not be empty.");
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The typeahead index is currently offline.");
                return r.finish(output, callback, "/dashboard/kvms.jsp");
            }

            EntityResult result = IndexManager.getInstance().find(r.getSource(),
                "kvm*" + ("*".equals(type) ? "" : type), 999999, true);
            if (result != null) {
                Entity e = new Entity("metrics", null, null);
                e.set("totalcount",  String.valueOf(result.getTotalNum()));
                addMap(result, e, "cosProfiles", StateConstants.CLASS_OF_SERVICE, false, true);

                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                    result.setMetadata(e);
                    Servers.serverExtensions(r.getSource(), result);
                    r.setResult(result);
                } else {
                    EntityResult emptyResult = new EntityResult();
                    List<Entity> entityList = new ArrayList<Entity>();
                    emptyResult.setResult(entityList);
                    emptyResult.setMetadata(e);
                    emptyResult.setIndexTime(result.getIndexTime());
                    r.setResult(emptyResult);
                }
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "KVM search failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/kvms.jsp");
        }
        return r.finish(output, callback, "/dashboard/kvms.jsp");
    }
*/
    private static void addMap(final EntityResult result, final Entity metric,
        String name, String attribute, boolean incEmpty, boolean split) {
        Map<String, Integer> map = result.getMap(attribute, incEmpty, split);
        if (map != null) {
            TreeSet<String> sorted = new TreeSet<String>(map.keySet());
            for (String key : sorted) {
                Entity entity = new Entity(Entity.INDEX_SERVICE, name, metric.getName());
                entity.set("name", key);
                entity.set("count", String.valueOf(map.get(key)));
                metric.addChild(name, entity);
            }
        }
    }

    /**
     * Retrieve all Altus provisioned VMs and show the vms status and how many can be reclaimable
     *
     * @param filter   Servers to filter on in ui (optional).
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("altusvms")
    @Produces("application/json")
    public Response searchaltusvms(
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("searchaltusvms", null, uriInfo, headers, request);
        r.setFilter(filter);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.ALTUS_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The altus index is currently offline.");
                return r.finish(output, callback, "/dashboard/altusvms.jsp");
            }

            AltusIndex sindex = (AltusIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.ALTUS_INDEX);
            int pingableCount = 0;
            int nonpingableCount = 0;
            int reclaimableCount = 0;
            int daysdown = 0;
            if (sindex != null && sindex.getEntities() != null && sindex.getEntities().getTotalNum() > 0) {
            	for (Entity entity : sindex.getEntities().getResult()) {
            		Boolean reclaim = false;
            		if ("true".equals(entity.get(StateConstants.PINGSTATUS))) {
            			pingableCount++;
            		} else if ("false".equals(entity.get(StateConstants.PINGSTATUS))) {
            			nonpingableCount++;
            			if (entity.contains(StateConstants.DAYS_DOWN)) {
            				daysdown = Integer.parseInt(entity.get(StateConstants.DAYS_DOWN));
            				if (daysdown >= 3) {
            					reclaimableCount++;
            					reclaim = true;
            				}
            			}
            		}
            		entity.set("reclaim",  reclaim.toString());
            	}
            } else {
            	r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The altus index is currently offline.");
                return r.finish(output, callback, "/dashboard/altusvms.jsp");
            }

            EntityResult entities = sindex.getEntities();
            List<Entity> results = entities.getResult();
            EntityResult result = new EntityResult(new ArrayList<Entity>(results));
            if (StringUtils.isNotBlank(filter)) {
                result = result.applyFilter(filter, false);
            }
            if (sindex != null) {
                result.setIndexTime(sindex.getIndexTime());
            }

            Entity e = new Entity("altusvms", null, null);
            e.set("totalcount", String.valueOf(results.size()));
            e.set("pingable", String.valueOf(pingableCount));
            e.set("nonpingable", String.valueOf(nonpingableCount));
            e.set("reclaimable", String.valueOf(reclaimableCount));
            result.setMetadata(e);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from altus index: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/altusvms.jsp");
        }

        return r.finish(output, callback, "/dashboard/altusvms.jsp");
    }
*/
    /**
     * Get lomstatus summary
     *
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("dashboard/lomstatus/summary")
    @Produces("application/json")
    public Response getLomStatusDashboardSummary(
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
        Map<String, Object> result = new HashMap<>();
        List<IPMIOperationAudit> auditList = IPMIStatusAccess.getIpmiAuditLog();
        List<Map<String, Object>> convertedAuditList = new ArrayList<>();
        Calendar c = Calendar.getInstance();
        if (auditList != null) {
            for (IPMIOperationAudit audit : auditList) {
                Map<String, Object> map = new HashMap<>();
                map.put("status", audit.getStatus());
                map.put("lom_ip", audit.getLom_ip());
                map.put("account", audit.getAccount());
                c.setTimeInMillis(audit.getOperation_date().getTime());
                String day = DateUtil.day(c);
                map.put("operation_date", day);
                convertedAuditList.add(map);
            }
        }
        result.put("auditList", convertedAuditList);
        // IPMI status counts
        long cloudmgrTotal = 0, cloudmgrSuccess = 0, cloudmgrPassFail = 0, cloudmgrCreFail = 0, cloudmgrSenFail = 0, cloudmgrTimeout = 0;
        long consoleTotal = 0, consoleSuccess = 0, consolePassFail = 0, consoleCreFail = 0, consoleSenFail = 0, consoleTimeout = 0;
        long rootTotal = 0, rootSuccess = 0, rootPassFail = 0, rootCreFail = 0, rootSenFail = 0, rootTimeout = 0;

        List<IPMIStatus> sList = IPMIStatusAccess.getAllByMajorAccount();

        if (sList != null && !sList.isEmpty()) {
            for (IPMIStatus s : sList) {
                switch (s.getStatus()) {
                    case 0: case 1:
                        if ("cloudmgr".equalsIgnoreCase(s.getAccount())) { cloudmgrSuccess++; cloudmgrTotal++; }
                        else if ("root".equalsIgnoreCase(s.getAccount())) { rootSuccess++; rootTotal++; }
                        else { consoleSuccess++; consoleTotal++; }
                        break;
                    case -1:
                        if ("cloudmgr".equalsIgnoreCase(s.getAccount())) { cloudmgrPassFail++; cloudmgrTotal++; }
                        else if ("root".equalsIgnoreCase(s.getAccount())) { rootPassFail++; rootTotal++; }
                        else { consolePassFail++; consoleTotal++; }
                        break;
                    case -2:
                        if ("cloudmgr".equalsIgnoreCase(s.getAccount())) { cloudmgrCreFail++; cloudmgrTotal++; }
                        else if ("root".equalsIgnoreCase(s.getAccount())) { rootCreFail++; rootTotal++; }
                        else { consoleCreFail++; consoleTotal++; }
                        break;
                    case -3:
                        if ("cloudmgr".equalsIgnoreCase(s.getAccount())) { cloudmgrSenFail++; cloudmgrTotal++; }
                        else if ("root".equalsIgnoreCase(s.getAccount())) { rootSenFail++; rootTotal++; }
                        else { consoleSenFail++; consoleTotal++; }
                        break;
                    case -9:
                        if ("cloudmgr".equalsIgnoreCase(s.getAccount())) { cloudmgrTimeout++; cloudmgrTotal++; }
                        else if ("root".equalsIgnoreCase(s.getAccount())) { rootTimeout++; rootTotal++; }
                        else { consoleTimeout++; consoleTotal++; }
                        break;
                    default:
                        if ("cloudmgr".equalsIgnoreCase(s.getAccount())) { cloudmgrSuccess++; cloudmgrTotal++; }
                        else if ("root".equalsIgnoreCase(s.getAccount())) { rootSuccess++; rootTotal++; }
                        else { consoleSuccess++; consoleTotal++; }
                }
            }
        }
        Map<String, Object> cloudmgrMap = new HashMap<>();
        cloudmgrMap.put("total", cloudmgrTotal);
        cloudmgrMap.put("success", cloudmgrSuccess);
        cloudmgrMap.put("passFail", cloudmgrPassFail);
        cloudmgrMap.put("creFail", cloudmgrCreFail);
        cloudmgrMap.put("senFail", cloudmgrSenFail);
        cloudmgrMap.put("timeout", cloudmgrTimeout);

        Map<String, Object> consoleMap = new HashMap<>();
        consoleMap.put("total", consoleTotal);
        consoleMap.put("success", consoleSuccess);
        consoleMap.put("passFail", consolePassFail);
        consoleMap.put("creFail", consoleCreFail);
        consoleMap.put("senFail", consoleSenFail);
        consoleMap.put("timeout", consoleTimeout);

        Map<String, Object> rootMap = new HashMap<>();
        rootMap.put("total", rootTotal);
        rootMap.put("success", rootSuccess);
        rootMap.put("passFail", rootPassFail);
        rootMap.put("creFail", rootCreFail);
        rootMap.put("senFail", rootSenFail);
        rootMap.put("timeout", rootTimeout);

        result.put("cloudmgr", cloudmgrMap);
        result.put("console", consoleMap);
        result.put("root", rootMap);

        // Filter options
        ArrayList<String> rackIdList = new ArrayList<>();
        ArrayList<String> cosList = new ArrayList<>();
        ArrayList<String> rrList = new ArrayList<>();
        ArrayList<String> computeTypeList = new ArrayList<>();
        SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex("", IndexManager.TYPEAHEAD_INDEX);
        if (sindex != null && sindex.getList() != null) {
            for (Entity entity : sindex.getList()) {
                if (IndexManager.RACK.equals(entity.getType())) {
                    rackIdList.add(entity.get(StateConstants.RACKID));
                } else if (IndexManager.ASSET.equals(entity.getType())) {
                    String cos = entity.get(StateConstants.CLASS_OF_SERVICE);
                    if (!cosList.contains(cos)) cosList.add(cos);
                    String rr = entity.get(StateConstants.RESERVED_RESOURCE);
                    if (!rrList.contains(rr)) rrList.add(rr);
                    String ct = entity.get(StateConstants.COMPUTETYPE);
                    if (!computeTypeList.contains(ct)) computeTypeList.add(ct);
                }
            }
        }
        Collections.sort(rackIdList);
        result.put("rackIdList", rackIdList);
        result.put("cosList", cosList);
        result.put("rrList", rrList);
        result.put("computeTypeList", computeTypeList);

        // SKU list
        SKUHelper helper = new SKUHelper();
        List<Entity> entities = new ArrayList<>();
        try {
            entities = helper.getAllSkuList();
        } catch (Exception e) {
            entities = new ArrayList<>();
        }
        List<Map<String, String>> skuList = new ArrayList<>();
        for (Entity sku : entities) {
            if (sku != null && sku.get(StateConstants.BIOS_VERSIONS) != null) {
                try {
                    String version = JSONObject.fromObject(sku.get(StateConstants.BIOS_VERSIONS)).get("latestversion").toString();
                    Map<String, String> skuMap = new HashMap<>();
                    skuMap.put("name", StringUtils.defaultString(sku.getName()));
                    skuMap.put("latestBiosVersion", version);
                    skuList.add(skuMap);
                } catch (Exception ignore) {}
            }
        }
        result.put("skuList", skuList);

        return Response.ok(result).build();
    }

    /**
     * Retrieve a summary of jobs that have run in the recent 2 days.
     *
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request  HTTP servlet request context
     * @param uriInfo  URI context
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("jobdesign/summary")
    @Produces("application/json")
    public Response getJobSummary(
            @DefaultValue("cluster") @QueryParam("scope") String scope,
            @DefaultValue("false") @QueryParam("localOnly") boolean localOnly,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("jobdesign_summary", null, uriInfo, headers, request);
        try {
            List<Entity> jobSummary;
            List<String> failedPeers = new ArrayList<>();
            if (localOnly || StringUtils.equalsIgnoreCase(scope, "local")) {
                jobSummary = JobsManager.getInstance().getJobSummary();
            } else {
                jobSummary = getClusterJobSummary(failedPeers);
            }

            EntityResult result = new EntityResult(localOnly ? jobSummary : limitJobSummary(jobSummary, 20));
            result.setMetadata("scope", localOnly ? "local" : StringUtils.defaultIfBlank(scope, "cluster"));
            result.setMetadata("failedPeerCount", String.valueOf(failedPeers.size()));
            if (!failedPeers.isEmpty()) {
                result.setMetadata("failedPeers", StringUtils.join(failedPeers, ","));
            }
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get job summary: " + uriInfo.getPath());
            return r.finish(callback);
        }
        return r.finish(callback);
    }

    private List<Entity> getClusterJobSummary(List<String> failedPeers) throws Exception {
        Map<String, Integer> summaryByJob = new HashMap<>();
        mergeJobSummary(summaryByJob, JobsManager.getInstance().getJobSummary());

        PeersManager peersManager = PeersManager.getInstance();
        if (peersManager == null) {
            return toSortedJobSummary(summaryByJob);
        }

        for (String peer : peersManager.getActivePeers()) {
            if (peersManager.isLocalhost(peer)) {
                continue;
            }

            try {
                String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
                String response = NetworkUtil.perform(
                        "http://" + peer + ":8080/reparo/search/jobdesign/summary?localOnly=true",
                        null,
                        NetworkUtil.OpType.GET,
                        null,
                    null,
                    null,
                    null,
                        tfToken,
                    null,
                        NetworkUtil.CHECK_TIMEOUT,
                        true);
                mergeJobSummary(summaryByJob, parseJobSummaryResponse(response));
            } catch (Exception e) {
                failedPeers.add(peer);
                LOG.WARN(this, "Failed to retrieve job summary from peer " + peer + ": " + e.getMessage());
            }
        }

        return toSortedJobSummary(summaryByJob);
    }

    private List<Entity> parseJobSummaryResponse(String response) {
        List<Entity> entities = new ArrayList<>();
        if (StringUtils.isBlank(response)) {
            return entities;
        }

        JSONObject root = JSONObject.fromObject(response);
        if (!root.containsKey("result")) {
            return entities;
        }

        JSONObject resultObject = root.getJSONObject("result");
        if (!resultObject.containsKey("result")) {
            return entities;
        }

        JSONArray resultArray = resultObject.getJSONArray("result");
        for (int i = 0; i < resultArray.size(); i++) {
            JSONObject item = resultArray.getJSONObject(i);
            Entity entity = new Entity(
                    StringUtils.defaultIfBlank(item.optString("_service"), item.optString("service", "jobSummary")),
                    StringUtils.defaultIfBlank(item.optString("_type"), item.optString("type", "jobSummary")),
                    StringUtils.defaultIfBlank(item.optString("_name"), item.optString("name")));
            entity.set("count", item.optString("count", "0"));
            entities.add(entity);
        }
        return entities;
    }

    private void mergeJobSummary(Map<String, Integer> summaryByJob, List<Entity> jobSummary) {
        if (jobSummary == null) {
            return;
        }

        for (Entity jobEntity : jobSummary) {
            if (jobEntity == null || StringUtils.isBlank(jobEntity.getName())) {
                continue;
            }

            int count;
            try {
                count = Integer.parseInt(StringUtils.defaultIfBlank(jobEntity.get("count"), "0"));
            } catch (Exception ignore) {
                continue;
            }

            if (summaryByJob.containsKey(jobEntity.getName())) {
                summaryByJob.put(jobEntity.getName(), summaryByJob.get(jobEntity.getName()) + count);
            } else {
                summaryByJob.put(jobEntity.getName(), count);
            }
        }
    }

    private List<Entity> toSortedJobSummary(Map<String, Integer> summaryByJob) {
        List<Entity> entities = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : summaryByJob.entrySet()) {
            Entity entity = new Entity("jobSummary", "jobSummary", entry.getKey());
            entity.set("count", String.valueOf(entry.getValue()));
            entities.add(entity);
        }

        Collections.sort(entities, new Comparator<Entity>() {
            @Override
            public int compare(Entity o1, Entity o2) {
                return Integer.valueOf(o2.get("count")).compareTo(Integer.valueOf(o1.get("count")));
            }
        });
        return entities;
    }

    private List<Entity> limitJobSummary(List<Entity> jobSummary, int limit) {
        List<Entity> summaryList = new ArrayList<>();
        if (jobSummary == null || limit <= 0) {
            return summaryList;
        }

        int topSummary = Math.min(jobSummary.size(), limit);
        for (int i = 0; i < topSummary; i++) {
            summaryList.add(jobSummary.get(i));
        }
        return summaryList;
    }

    /**
     * Retrieve the job description for a specific job.
     *
     * @param job      The job name to retrieve the description for
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request  HTTP servlet request context
     * @param uriInfo  URI context
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("jobdesc")
    @Produces("application/json")
    public Response getJobDescription(
            @QueryParam("job") String job,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("jobdesc", job, uriInfo, headers, request);
        try {
            Map<String, Entity> jobmap = JobsManager.getInstance().getDescribeMap();
            if (StringUtils.isBlank(job) || !jobmap.containsKey(job)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Job not found");
                return r.finish(callback);
            }
            Entity describe = jobmap.get(job);
            EntityResult result = new EntityResult();
            result.setResult(describe);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get job description: " + uriInfo.getPath());
            return r.finish(callback);
        }
        return r.finish(callback);
    }




//
//    /**
//     * Retrieve all c3 unpingable VMs and show the vms status and how many can be reclaimable
//     *
//     * @param filter   Servers to filter on in ui (optional).
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("c3unpingablevms")
//    @Produces("application/json")
//    public Response c3unpingablevms(
//        @QueryParam("filter") String filter,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//    	EntityResponse r = new EntityResponse("c3unpingablevms", null, uriInfo, headers, request);
//    	try {
//    		List<Entity> result = new ArrayList<Entity> ();
//    		Set<VMRecord> records = UnpingableC3VMRecordsManager.getActiveVMRecords();
//    		//for activity messages
//    		MessagingIndex mindex = (MessagingIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance()
//    	    		.getMaster(), IndexManager.MESSAGING_INDEX);
//    		EntityResult unpingablesharkResult = new EntityResult();
//    		if (mindex != null) {
//    			List<Entity> allMessList = mindex.getList();
//    			unpingablesharkResult = mindex.find("unpingablevmshark", 0, allMessList.size());
//    		}
//
//    		ExecutorService executor = PaasContext.newFixedThreadPool(20, 300000);
//
//    		for (VMRecord rec: records) {
//    			Entity entity = new Entity(Entity.REPORTS_SERVICE, "unpingableVMs", rec.getUuid());
//    			entity.set(StateConstants.ASSETID, rec.getAssetid());
//    			entity.set(StateConstants.IP, rec.getIp());
//    			entity.set(StateConstants.SERVERNAME, rec.getHypervisor());
//    			entity.set(StateConstants.KVMFQDN, rec.getFqdn());
//    			entity.set(StateConstants.STATE, rec.getState());
//    			entity.set("reason", rec.getReason());
//    			entity.set("lastaction", rec.getLastAction());
//    			entity.set("noofdays", Integer.toString(rec.getDaysDown()));
//    			entity.set("createdon", rec.getCreatedDate());
//    			entity.set("lastupdated", rec.getUpdatedDate());
//    			try {
//    				if (rec.getIp() != null) {
//    					Runnable worker = new Search.BuildMessageDetails(entity, rec.getIp(), unpingablesharkResult);
//    					executor.execute(worker);
//    				}
//    			} catch (Exception e) {
//    				LOG.INFO(this, "Failed to create future task for ip - " + rec.getIp());
//    			}
//
//    			result.add(entity);
//    		}
//    		executor.shutdown();
//    		try {
//    			executor.awaitTermination(450, TimeUnit.SECONDS);
//    		} catch (Exception ie) {
//    			LOG.DEBUG(this, "Error occured while getting interfaces list for assets in a rack");
//    		}
//    		EntityResult entityresult = new EntityResult(new ArrayList <Entity> (result));
//    		r.setResult(entityresult);
//    		r.getStatus().setStatusCode(PaasStatus.OK);
//    	} catch (Exception e) {
//    		LOG.ERROR(this, e, "Failure reading unpingablevms from db: " + uriInfo.getPath());
//    		return r.finish(output, callback, "/dashboard/c3unpingablevms.jsp");
//    	}
//    	return r.finish(output, callback, "/dashboard/c3unpingablevms.jsp");
//    }

    class BuildMessageDetails implements Runnable {
    	private Entity entity;
    	private String ip;
    	private EntityResult unpingableActivityResult;

    	public BuildMessageDetails(Entity e, final String ip, EntityResult unpingableActivityResult) {
    		this.entity = e;
    		this.ip = ip;
    		this.unpingableActivityResult = unpingableActivityResult;
    	}

    	public void run() {
    		List<Entity> serverActivityList = new ArrayList<Entity>();
    		if (unpingableActivityResult != null && unpingableActivityResult.getTotalNum() > 0) {
	    		for (Entity e : unpingableActivityResult.getResult()) {
	    			if (e.contains("message") && e.get("message").contains(ip)) {
	    				serverActivityList.add(e);
	    			}
	    		}
    		}
    		if (serverActivityList != null && serverActivityList.size() > 0) {
    			entity.addChildren("messages", serverActivityList);
        		entity.set("msgset", "true");
    		}
    	}
    }
}


