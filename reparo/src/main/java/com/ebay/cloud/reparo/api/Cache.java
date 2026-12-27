//package com.ebay.cloud.reparo.api;
//
//import java.util.ArrayList;
//import java.util.List;
//
//import javax.servlet.http.HttpServletRequest;
//import javax.servlet.http.HttpServletResponse;
//import javax.ws.rs.GET;
//import javax.ws.rs.POST;
//import javax.ws.rs.Path;
//import javax.ws.rs.PathParam;
//import javax.ws.rs.Produces;
//import javax.ws.rs.core.Context;
//import javax.ws.rs.core.HttpHeaders;
//import javax.ws.rs.core.Response;
//import javax.ws.rs.core.UriInfo;
//import javax.ws.rs.core.Response.Status;
//
//import com.ebay.cloud.reparo.api.data.EntityResponse;
//import com.ebay.cloud.reparo.cache.CacheManager;
//import com.ebay.cloud.reparo.config.PaasContext;
//import com.ebay.cloud.reparo.timer.RollingTimer;
//
//import net.sf.json.JSONObject;
//
//@Path("/cache")
//public class Cache {
//	private static final class Timers {
//		public static final RollingTimer API = RollingTimer.getTimer("Reparo.Cache.Management.Requests",
//				"All cahce requests");
//	}
//
//	@GET
//	@Path("/get/{key}")
//	@Produces("application/json")
//	public Response getCachedValue(@PathParam("key") String key, @Context final HttpHeaders headers,
//			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
//			throws Exception {
//		EntityResponse r = new EntityResponse("clearCacheMap", null, uriInfo, headers, request);
//		if (!r.hasPermission(request, true)) {
//			return generateResponse(Status.UNAUTHORIZED, "UNAUTHORIZED");
//		}
//
//		RollingTimer rt = Timers.API.copy();
//		rt.start();
//		try {
//			if (!getAllowedKeys().contains(key)) {
//				return generateResponse(Status.BAD_REQUEST, "Key name not found: " + key);
//			}
//
//			try {
//				Object value = CacheManager.getInstance().get(key);
//				if (value == null) {
//					return generateResponse(Status.BAD_REQUEST, "No value found: " + key);
//				}
//				return generateResponse(Status.OK, value);
//			} catch (Exception e) {
//				return generateResponse(Status.INTERNAL_SERVER_ERROR, e.getMessage());
//			}
//
//		} catch (Exception e) {
//			return generateResponse(Status.INTERNAL_SERVER_ERROR, e.getMessage());
//		}
//	}
//
//	@POST
//	@Path("/set/{key}/{value}/{timeoutInSecond}")
//	@Produces("application/json")
//	public Response cacheValue(@PathParam("key") String key, @PathParam("value") String value,
//			@PathParam("timeoutInSecond") String timeoutInSecond, @Context final HttpHeaders headers,
//			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context final UriInfo uriInfo)
//			throws Exception {
//		EntityResponse r = new EntityResponse("clearCacheMap", null, uriInfo, headers, request);
//		if (!r.hasPermission(request, true)) {
//			return generateResponse(Status.UNAUTHORIZED, "UNAUTHORIZED");
//		}
//
//		RollingTimer rt = Timers.API.copy();
//		rt.start();
//
//		try {
//			if (!getAllowedKeys().contains(key)) {
//				return generateResponse(Status.BAD_REQUEST, "Key name not found: " + key);
//			}
//			try {
//				CacheManager.getInstance().set(key, value, Integer.valueOf(timeoutInSecond));
//				return generateResponse(Status.OK, CacheManager.getInstance().get(key));
//			} catch (Exception e) {
//				return generateResponse(Status.INTERNAL_SERVER_ERROR, e.getMessage());
//			}
//		} catch (Exception e) {
//			return generateResponse(Status.INTERNAL_SERVER_ERROR, e.getMessage());
//		}
//	}
//
//	private List<String> getAllowedKeys() {
//		List<String> list = PaasContext.getListProperty("reparo.cache.query.allowed.keys");
//		if (list == null) {
//			list = new ArrayList<>();
//			list.add("offboard.vm.decomm.disable");
//		}
//		return list;
//	}
//
//	private Response generateResponse(Status status, Object result) {
//		JSONObject json = new JSONObject();
//		json.put("status", status.toString());
//		json.put("result", result);
//		return Response.status(status).entity(json.toString()).build();
//	}
//}
