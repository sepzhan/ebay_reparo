package com.ebay.cloud.reparo.api;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.FormParam;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.POST;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import com.sun.syndication.feed.WireFeed;
import com.sun.syndication.feed.synd.SyndContent;
import com.sun.syndication.feed.synd.SyndContentImpl;
import com.sun.syndication.feed.synd.SyndEntry;
import com.sun.syndication.feed.synd.SyndEntryImpl;
import com.sun.syndication.feed.synd.SyndFeed;
import com.sun.syndication.feed.synd.SyndFeedImpl;
import com.sun.syndication.feed.synd.SyndPerson;
import com.sun.syndication.feed.synd.SyndPersonImpl;
import com.sun.syndication.io.SyndFeedOutput;

import java.io.StringWriter;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.MessagingIndex;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.messaging.MessagingUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ServletUtils;

/**
 * Messaging APIs
 */
@Path ("/messaging")
public class Messaging {

    /**
     * Messaging recent activity query.
     *
     * @param filters   The filters to apply to the messaging list.
     * @param skip   The number of items to skip (paging)     
     * @param limit   The number of items to return (paging)
     * @param page   Optional page to display output: /dashboard/messaging.jsp (default)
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
    @Path("find/{filters}")
    @Produces("application/json")
    public Response messaging(
        @PathParam("filters") final String filters,
        @DefaultValue("0") @QueryParam("skip") int skip,
        @DefaultValue("50") @QueryParam("limit") int limit,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("messaging", "ActivityLog", uriInfo, headers, request);
        r.setFilter(filters);
        String opage = "/dashboard/messaging.jsp";
        if (!StringUtils.isBlank(page) && 
            (page.startsWith("/dashboard") || page.startsWith("/opsview"))) {
            opage = page;
        }

        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.MESSAGING_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The messaging index is currently offline.");
                return r.finish(output, callback, opage);
            }

            MessagingIndex mindex = (MessagingIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.MESSAGING_INDEX);
    
            r.setResult(mindex.find(filters, skip, limit));
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }

        return r.finish(output, callback, opage);
    }

    /**
     * Feedlist rendering via the in-memory messaging query index lookup of each
     * cookie value.
     *
     * @param skip   The number of items to skip (paging)     
     * @param limit  The number of items to return (paging)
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
    @Path("feedlist")
    @Produces("application/json")
    public Response feedlist(
        @DefaultValue("0") @QueryParam("skip") int skip,
        @DefaultValue("50") @QueryParam("limit") int limit,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("feedlist", null, uriInfo, headers, request);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.MESSAGING_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The messaging index is currently offline.");
                return r.finish(output, callback, "/dashboard/feedlist.jsp");
            }

            MessagingIndex mindex = (MessagingIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.MESSAGING_INDEX);
            String fl = ServletUtils.getCookie(request, "fl-reparo");
            if (!StringUtils.isBlank(fl)) {
                StringBuffer filters = new StringBuffer();
                fl = URLDecoder.decode(fl, "UTF-8");
                for (String item : StringUtils.split(fl, '^')) {
                    String[] parts = StringUtils.split(item, '=');
                    if (parts.length == 2) {
                        String part = URLDecoder.decode(parts[0], "UTF-8");
                        part = part.trim().replaceAll(" +", " ");
                        filters.append(part).append(' ');
                    }
                }

                if (filters.length() > 0) {
                    r.setFilter(filters.toString().trim());
                    r.setResult(mindex.find(filters.toString(), skip, limit));
                }
            }
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Savelist failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/feedlist.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/feedlist.jsp");
    }

    /**
     * Add an activity message to an entity.
     *
     * @param id  The id of the entity to append to.
     * @param type  The type of the entity.
     * @param category  The category the message is associated with.
     * @param message  The message to send.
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
    @Path("send")
    @Produces("application/json")
    public Response send(
        @FormParam("id") String id,
        @FormParam("type") String type,
        @FormParam("category") String category,
        @FormParam("message") String message,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        PaasResponse r = new PaasResponse("send", id, uriInfo, headers, request);
        r.setLabel(id);
        try {
            Validate.notEmpty(id, "The id may not be empty.");
            Validate.notEmpty(type, "The type may not be empty.");
            Validate.notEmpty(category, "The category may not be empty.");
            Validate.notEmpty(message, "The message may not be empty.");

            MessagingManager.CATEGORY mcategory = MessagingManager.getCategory(category);
            MessagingManager.TYPE mtype = MessagingManager.getType(type);
            Validate.isTrue(mcategory != null, "The category provided is not valid.");
            Validate.isTrue(mtype != null, "The type provided is not valid.");
            if (!r.hasPermission(request, false)) {
                return r.finish(null, callback, null);
            }

            MessagingManager.getInstance().send(mcategory, mtype, id,
                message, r.getUser());
            r.getStatus().setMessage("Message sent to " + id +
                " indexing will reflect this change shortly.");
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Message send failure: " + uriInfo.getPath());
            return r.finish(null, callback, null, e);
        }

        return r.finish(null, callback, null);
    }

    /**
     * Query the messaging service and return data as an RSS feed.
     *
     * @param filters   The filters to apply to the messaging list.
     * @param skip   The number of items to skip (paging)     
     * @param limit   The number of items to return (paging)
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
    @Path("rss/{filters}")
    @Produces("application/xml")
    public Response rss(
        @PathParam("filters") final String filters,
        @DefaultValue("0") @QueryParam("skip") int skip,
        @DefaultValue("50") @QueryParam("limit") int limit,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("rss", "ActivityLog", uriInfo, headers, request);
        r.setFilter(filters);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.MESSAGING_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The messaging index is currently offline.");
                return r.finish(output, callback, "/dashboard/messaging.jsp");
            }

            MessagingIndex mindex = (MessagingIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.MESSAGING_INDEX);
    
            EntityResult result = mindex.find(filters, skip, limit);
            String home = PaasContext.getProperty("reparo.uri");

            SyndPerson author = new SyndPersonImpl();
            author.setEmail("DL-eBay-Cloud-Remediation@corp.ebay.com");
            author.setName("Cloud Remediation");

            SyndFeed feed = new SyndFeedImpl();
            feed.setFeedType("rss_2.0");
            feed.setTitle("Reparo feed: " + filters);
            feed.setDescription("eBay Reparo");
            feed.setAuthors(Collections.singletonList(author));
            feed.setLink(home);
            feed.setPublishedDate(new Date());

            if (result != null && result.getResult() != null) {
                for (Entity e : result.getResult()) {
                    String msg = e.get("message");

                    SyndEntry entry = new SyndEntryImpl();
                    entry.setTitle(MessagingUtil.title(msg));
                    entry.setLink(MessagingUtil.link(msg));
                    SyndContent description = new SyndContentImpl(  );
                    description.setValue(MessagingUtil.format(msg));
                    description.setType("text/html");
                    entry.setDescription(description);
                    entry.setPublishedDate(DateUtil.parse(e.get("date")));
                    entry.setAuthors(Collections.singletonList(author));
                    feed.getEntries().add(entry);
                }
            }

            StringWriter writer = new StringWriter();
            SyndFeedOutput sfoutput = new SyndFeedOutput();
            sfoutput.output(feed, writer);
            return Response.status(Status.fromStatusCode(PaasStatus.OK))
                .type(MediaType.APPLICATION_XML)
                .entity(writer.toString()).build();
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish("xml", null, null, e);
        }
    }
}

