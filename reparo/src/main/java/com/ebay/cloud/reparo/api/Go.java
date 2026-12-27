package com.ebay.cloud.reparo.api;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.helpers.SiteOverview;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ServletUtils;

/**
 * Go (jump) APIs
 */
@Path("/go")
public class Go {

	/**
	 * Go to the "appropriate" page for the {id}
	 *
	 * @param id
	 *            The id of the asset, rack, fqdn or ip to jump to.
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo
	 * @param output Optional output type: json | html (default)
	 * @param response Request parameter
	 * @param request The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("{id}")
	@Produces("application/json")
	public Response go(@PathParam("id") final String id, @QueryParam("output") String output, @Context HttpHeaders headers,
					   @Context HttpServletResponse response, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("go", id, uriInfo, headers, request);
		try {
			IndexManager indexManager = IndexManager.getInstance();
			if (!StringUtils.isBlank(id)) {
				String q = id.trim().replaceAll(" +", " ").toLowerCase();
				while (q.endsWith(".") || q.endsWith(",")) {
					q = q.substring(0, q.length() - 1);
				}

				String targetUrl = null;
				for (String source : PaasContext.getListProperty("indexer.sources")) {
					EntityResult result = indexManager.find(source, q, 50, true);
					if (result != null && result.getResult() != null && result.getTotalNum() > 0) {
						for (Entity e : result.getResult()) {
							if (IndexManager.RACK.equals(e.getType())) {
								ServletUtils.setCookie(response, PaasContext.SOURCE, URLEncoder.encode(source, "UTF-8"), 1);
								targetUrl = "/racks/" + URLEncoder.encode(e.getName(), "UTF-8");
								break;
							} else if (IndexManager.ASSET.equals(e.getType())) {
								ServletUtils.setCookie(response, PaasContext.SOURCE, URLEncoder.encode(source, "UTF-8"), 1);
								targetUrl = "/assets/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
										+ URLEncoder.encode(e.getName(), "UTF-8");
								break;
							} else if (IndexManager.VM.equals(e.getType()) || IndexManager.KVM.equals(e.getType())
									|| IndexManager.SERVER.equals(e.getType())) {
								ServletUtils.setCookie(response, PaasContext.SOURCE, URLEncoder.encode(source, "UTF-8"), 1);
								targetUrl = "/assets/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
										+ URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8");
								break;
							} else if (IndexManager.APPLICATION.equals(e.getType())) {
								ServletUtils.setCookie(response, PaasContext.SOURCE, URLEncoder.encode(source, "UTF-8"), 1);
								targetUrl = "/applicationServices/details/" + e.get(StateConstants.APPSERVICE_ID);
								break;
							}
						}
					}
					if (targetUrl != null) break;
				}

				if (targetUrl == null) {
					if (Validator.isFQDN(q) || Validator.isIPAddress(q)) {
						String assetid = StateServer.getInstance().findAsset(q);
						if (Validator.isAsset(assetid)) {
							q = assetid;
						}
					}
					try {
						if (StringUtils.isNotBlank(q) && SnowClient.isSnowSCTicket(q.toUpperCase()) && IndexManager.getInstance().hasIndex(r.getSource(), IndexManager.TICKETS_INDEX)) {
							EntityResult tResult = IndexManager.getInstance().tickets(r.getSource());
							for (Entity e : tResult.getResult()) {
								try {
									String assetid = e.getName();
									String sctaskid = e.get("sctask_number");
									if (StringUtils.equalsIgnoreCase(q, sctaskid) && Validator.isAsset(assetid)) {
										q = assetid;
										break;
									}
									String wfincid = e.get("wfinc_number");
									if (StringUtils.equalsIgnoreCase(q, wfincid) && Validator.isAsset(assetid)) {
										q = assetid;
										break;
									}
									String tid = e.get("id");
									if (StringUtils.equalsIgnoreCase(q, tid) && Validator.isAsset(assetid)) {
										q = assetid;
										break;
									}
									String l1taskid = e.get("l1task_number");
									if (StringUtils.equalsIgnoreCase(q, l1taskid) && Validator.isAsset(assetid)) {
										q = assetid;
										break;
									}
								} catch (Exception ignore) {
								}
							}
						}
					} catch (Exception ignore) {
					}

					q = q.toUpperCase();
					if (Validator.isAsset(q)) {
						String rack = StateServer.getInstance().rackOnAsset(q);
						if (StringUtils.isNotBlank(rack)) {
							targetUrl = "/assets/" + URLEncoder.encode(rack, "UTF-8") + "/" + URLEncoder.encode(q, "UTF-8");
						}
					} else if (Validator.isRack(q)) {
						targetUrl = "/racks/" + URLEncoder.encode(q, "UTF-8");
					} else if (Validator.isLocation(q)) {
						targetUrl = "/racks/" + URLEncoder.encode(Validator.getRack(q), "UTF-8");
					} else if (Validator.isView(q)) {
						targetUrl = "/opsview/details/" + q.substring(4) + "/*";
					} else {
						EntityResult result = null;
						try {
							result = StateServer.getInstance().getAssetFromSerial(q, StateServer.SOURCE.DEFAULT);
						} catch (Exception ignore) {
						}
						try {
							if (result == null || result.getTotalNum() == 0) {
								result = StateServer.getInstance().getAssetFromTag(q, StateServer.SOURCE.DEFAULT);
							}
						} catch (Exception ignore) {
						}

						if (result != null && result.getTotalNum() > 0) {
							Entity asset = result.getSingle();
							q = asset.getName().toUpperCase();
							if (Validator.isAsset(q)) {
								String rack = StateServer.getInstance().rackOnAsset(q);
								if (StringUtils.isNotBlank(rack)) {
									targetUrl = "/assets/" + URLEncoder.encode(rack, "UTF-8") + "/" + URLEncoder.encode(q, "UTF-8");
								}
							}
						}
					}
				}

				if (targetUrl != null) {
					if ("json".equalsIgnoreCase(output)) {
						EntityResult result = new EntityResult();
						Entity e = new Entity("go", id, null);
						e.set("targetUrl", targetUrl);
						result.setResult(e);
						r.setResult(result);
						r.getStatus().setStatusCode(PaasStatus.OK);
						return r.finish("json", null, null);
					} else {
						return r.redirect(targetUrl, true);
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Go failure: " + uriInfo.getPath());
			return r.finish(output, null, "/dashboard/index.jsp", e);
		}

		try {
			IndexManager indexManager = IndexManager.getInstance();
			if (!indexManager.hasIndex(indexManager.getMaster(), IndexManager.TYPEAHEAD_INDEX)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("The search index is currently offline.");
				return r.finish(output, null, "/dashboard/index.jsp");
			}
			EntityResult result = new EntityResult();
			Entity e = new Entity("overview", null, null);
			SearchIndex sindex = (SearchIndex) indexManager.getIndex(indexManager.getMaster(),
					IndexManager.TYPEAHEAD_INDEX);
			if (sindex != null) {
				result.setIndexTime(sindex.getIndexTime());
			}

			SiteOverview.indexOverview(indexManager.getMaster(), e, false);
			SiteOverview.reportOverview(indexManager.getMaster(), e);

			result.setResult(e);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("The item being searched for could not be located.");
			return r.finish(output, null, "/dashboard/index.jsp");
		} catch (Exception ioe) {
			LOG.WARN(this, "Failure sending redirect response: " + ioe.getMessage());
			return r.finish(output, null, "/dashboard/index.jsp", ioe);
		}
	}
}

