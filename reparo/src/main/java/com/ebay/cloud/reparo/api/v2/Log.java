package com.ebay.cloud.reparo.api.v2;

import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;

import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.ebay.cloud.reparo.util.ServletUtils;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;

@Path("/v2/log")
public class Log {

	// buildPeerEntity already applies its own per-peer HTTP timeout; this bounds
	// the pool so a growing peer fleet can't spawn unbounded threads.
	private static final int MAX_GREPALL_THREADS = 32;
	private static final int PER_PEER_TIMEOUT_MS = 20000;
	// Authoritative total-request deadline: bounds wall time regardless of peer
	// count/queueing, unlike waiting future-by-future in submission order.
	private static final int OVERALL_GREPALL_DEADLINE_SECONDS = 25;

	private static final String STATUS_SUCCESS = "SUCCESS";
	private static final String STATUS_TIMEOUT = "TIMEOUT";
	private static final String STATUS_HTTP_ERROR = "HTTP_ERROR";
	private static final String STATUS_EXECUTION_ERROR = "EXECUTION_ERROR";

	@GET
	@Path("/grepall")
	@Produces(MediaType.APPLICATION_JSON)
	public Response grepLogs(@QueryParam("arg") String arg,
	                         @QueryParam("selectordays") String days,
	                         @Context HttpServletRequest request,
	                         @Context HttpHeaders headers) {
		EntityResponse response = new EntityResponse("GrepLogs", "GrepLogs", null, headers, request);
		if (!response.hasPermission(request, true)) {
			return response.finish("json", null, null);
		}

		try {
			List<Entity> entities = new ArrayList<>();
			if (arg != null && !arg.isEmpty()) {
				List<String> activePeers = PeersManager.getInstance().getActivePeers();
				if (activePeers != null && !activePeers.isEmpty()) {
					String authCookie = ServletUtils.getCookie(request, LoginUtil.AUTH_COOKIE_NAME);
					entities = fanOutToPeers(activePeers, arg, days, authCookie);
				}
			}

			EntityResult result = new EntityResult();
			result.setResult(entities);
			response.setResult(result);
			response.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			response.getStatus().setStatusCode(PaasStatus.ERROR);
			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		return response.finish("json", null, null);
	}

	/**
	 * Fans a grep query out to every active peer concurrently, bounded by an
	 * authoritative overall deadline: CompletableFuture.allOf(...).get(timeout)
	 * is one blocking wait with one timeout for the WHOLE batch (Java 8 has no
	 * orTimeout()/completeOnTimeout() - those are Java 9+), as opposed to a
	 * per-future wait whose total can exceed the stated deadline once there
	 * are more peers than MAX_GREPALL_THREADS.
	 *
	 * Note: CompletableFuture.cancel() does not interrupt the underlying running
	 * task (unlike Future.cancel(true) on a plain ExecutorService submission) -
	 * a straggling peer call keeps running in the background after we stop
	 * waiting on it here, bounded by its own PER_PEER_TIMEOUT_MS via
	 * NetworkUtil.callDirect's SO_TIMEOUT. The response to the caller is
	 * unaffected; only how long the abandoned background thread takes to wind
	 * down differs from a raw Future's cancel(true).
	 */
	private List<Entity> fanOutToPeers(List<String> activePeers, String arg, String days, String authCookie) {
		List<Entity> entities = new ArrayList<>();
		int threadCount = Math.min(activePeers.size(), MAX_GREPALL_THREADS);
		ExecutorService executor = PaasContext.newFixedThreadPool(threadCount, 30 * 1000);

		try {
			Map<CompletableFuture<Entity>, String> futureToPeer = new HashMap<>();
			for (final String peer : activePeers) {
				CompletableFuture<Entity> future = CompletableFuture.supplyAsync(new Supplier<Entity>() {
					@Override
					public Entity get() {
						return buildPeerEntity(peer, arg, days, authCookie);
					}
				}, executor);
				futureToPeer.put(future, peer);
			}

			CompletableFuture<Void> allDone = CompletableFuture.allOf(
					futureToPeer.keySet().toArray(new CompletableFuture[0]));
			try {
				allDone.get(OVERALL_GREPALL_DEADLINE_SECONDS, TimeUnit.SECONDS);
			} catch (TimeoutException te) {
				// Expected when one or more peers haven't responded yet - the
				// per-peer isDone() check below reports those explicitly.
			} catch (InterruptedException ie) {
				Thread.currentThread().interrupt();
			} catch (ExecutionException ee) {
				// buildPeerEntity never throws, so this path is only reachable
				// via a genuine bug - fall through, handled per-future below.
			}

			for (Map.Entry<CompletableFuture<Entity>, String> entry : futureToPeer.entrySet()) {
				CompletableFuture<Entity> future = entry.getKey();
				String peer = entry.getValue();
				if (!future.isDone()) {
					future.cancel(true);
					String reason = "overall grepall deadline of " + OVERALL_GREPALL_DEADLINE_SECONDS + "s exceeded";
					logPeerFailure(peer, reason, null);
					entities.add(peerEntity(peer, STATUS_TIMEOUT, null, reason, null));
					continue;
				}
				try {
					entities.add(future.join());
				} catch (Exception e) {
					LOG.ERROR(this, e, "Unexpected failure building peer grep entity");
				}
			}
		} finally {
			executor.shutdown();
		}
		return entities;
	}

	private Entity buildPeerEntity(String peer, String arg, String days, String authCookie) {
		long start = System.currentTimeMillis();
		try {
			URL url = new URL("http://" + peer + ":8080/reparo/search/grep/"
					+ URLEncoder.encode(arg, "UTF-8") + "?days=" + days);
			String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
			NetworkResponse resp = NetworkUtil.callDirect(url, null, OpType.GET, null, null, null, null,
					tfToken, authCookie, PER_PEER_TIMEOUT_MS);
			long elapsedMillis = System.currentTimeMillis() - start;

			if (resp == null) {
				String reason = "no response within " + PER_PEER_TIMEOUT_MS + "ms";
				logPeerFailure(peer, reason, elapsedMillis);
				return peerEntity(peer, STATUS_TIMEOUT, elapsedMillis, reason, null);
			}
			if (resp.getStatusCode() < 200 || resp.getStatusCode() >= 300) {
				String reason = "HTTP " + resp.getStatusCode();
				logPeerFailure(peer, reason, elapsedMillis);
				return peerEntity(peer, STATUS_HTTP_ERROR, elapsedMillis, reason, resp.getBody());
			}
			String body = resp.getBody();
			// Logged unconditionally (not just on failure) so real per-peer
			// response sizes can be mined from reparo.log to size buffers from
			// data - see Search.grep()'s matching "grep result size" log line.
			LOG.INFO(this, "grepall peer success: peer=" + peer
					+ " responseChars=" + (body != null ? body.length() : 0)
					+ " elapsedMillis=" + elapsedMillis);
			return peerEntity(peer, STATUS_SUCCESS, elapsedMillis, null, body);
		} catch (Exception e) {
			long elapsedMillis = System.currentTimeMillis() - start;
			logPeerFailure(peer, e.getMessage(), elapsedMillis, e);
			return peerEntity(peer, STATUS_EXECUTION_ERROR, elapsedMillis, e.getMessage(), null);
		}
	}

	/**
	 * Single source of truth for "a peer failed" - every failure branch above
	 * feeds the same reason string into both the client-facing error and the
	 * server-side log line, so the two can never drift out of sync.
	 */
	private void logPeerFailure(String peer, String reason, Long elapsedMillis) {
		LOG.ERROR(this, peerFailureMessage(peer, reason, elapsedMillis));
	}

	private void logPeerFailure(String peer, String reason, Long elapsedMillis, Throwable cause) {
		LOG.ERROR(this, cause, peerFailureMessage(peer, reason, elapsedMillis));
	}

	private String peerFailureMessage(String peer, String reason, Long elapsedMillis) {
		return "Failed to retrieve grep results from peer=" + peer + ": " + reason
				+ (elapsedMillis != null ? " (elapsedMillis=" + elapsedMillis + ")" : "");
	}

	/**
	 * Single place that knows how a peer outcome is shaped as an Entity -
	 * reused by every branch above instead of each one building its own.
	 */
	private Entity peerEntity(String peer, String status, Long elapsedMillis, String error, String grepResult) {
		Entity entity = new Entity("PeerLog", "PeerLog", peer);
		entity.set("status", status);
		if (elapsedMillis != null) {
			entity.set("elapsedMillis", Long.toString(elapsedMillis));
		}
		if (error != null) {
			entity.set("error", error);
		}
		if (grepResult != null) {
			entity.set("grepResult", grepResult);
		} else if (error != null) {
			entity.set("grepResult", error);
		}
		return entity;
	}
}
