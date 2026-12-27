package com.ebay.cloud.reparo.api;

import java.util.List;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.FormParam;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Service login
 */
@Path ("/login")
public class Login {

    /**
     * Return the IAFToken and set cookies on successful login.
     *
     * @param username  The userid of the user logging in
     * @param password  The password of the user logging in
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("{username}")
    @Produces("application/json")
    public Response login(
        @PathParam("username") final String username,
        @FormParam("password") String password,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        PaasResponse r = new PaasResponse("login", username, uriInfo, headers, request);
        try {
            Validate.notEmpty(username, "username may not be empty");
            Validate.notEmpty(password, "password may not be empty");
            String iaftoken=null;
    		String keystoken=null;
    		if (StringUtils.startsWith(username, "_")  && PaasContext.getBooleanProperty("auth.reparoapi.ldap.enable", false)){
    			iaftoken = Authenticate.authenticate(null, username, password, false, false);
    		}
    		keystoken = Authenticate.authenticateByKeystone(null, username, password, true, true);
    		if (iaftoken != null) {
    			r.setIAFToken(iaftoken);
    		}
    		if (keystoken != null) {
    			r.setKeystoneToken(keystoken);
    		}

    		if (keystoken!=null || iaftoken!=null ){
    			r.getStatus().setStatusCode(PaasStatus.OK);
    		} else {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    			r.getStatus().setMessage("Login failed, invalid username or password");
    		}
        } catch (Exception e) {
            LOG.ERROR(this, e, "Login failure: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }

    /**
     * Return the groups associated with a user.
     *
     * @param username  The userid of the user being queried for groups
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("groups/{username}")
    @Produces("application/json")
    public Response groups(
        @PathParam("username") final String username,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        PaasResponse r = new PaasResponse("groups", username, uriInfo, headers, request);
        try {
            Validate.notEmpty(username, "username may not be empty");
            final List<String> groups = AuthManager.getInstance().getGroups(username);
            if (groups != null) {
                r.setGroups(StringUtils.join(groups, ','));
                r.getStatus().setStatusCode(PaasStatus.OK);
            } else {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("No groups associated with user or lookup failed.");
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Groups lookup failure: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }

    /**
     * Return 200 or 500 based on whether the user is in the administrative group.
     *
     * @param username  The userid of the user being queried for groups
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
    @Path("isadmin/{username}")
    @Produces("application/json")
    public Response isadmin(
        @PathParam("username") final String username,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        PaasResponse r = new PaasResponse("isadmin", username, uriInfo, headers, request);
        try {
            Validate.notEmpty(username, "username may not be empty");
            final List<String> groups = AuthManager.getInstance().getGroups(username);
            if (AuthManager.getInstance().isAdmin(username)) {
                r.getStatus().setStatusCode(PaasStatus.OK);
            } else {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("User is not a member of an administrative group.");
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Is admin lookup failure: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }

//    /**
//     * Return 200 or 500 based on whether the iaftoken is valid.
//     *
//     * @param iaftoken  The iaftoken to validate.
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("isvalid/{iaftoken}")
//    @Produces("application/json")
//    public Response isvalid(
//        @PathParam("iaftoken") final String iaftoken,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//        PaasResponse r = new PaasResponse("isvalid", iaftoken, uriInfo, headers, request);
//        try {
//            Validate.notEmpty(iaftoken, "iaftoken may not be empty");
//            String user = Authenticate.validateIAFToken(iaftoken);
//            if (user != null) {
//                r.setUser(user);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            } else {
//                r.getStatus().setStatusCode(PaasStatus.ERROR);
//                r.getStatus().setMessage("IAFToken is not valid.");
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Validate IAF token failure: " + uriInfo.getPath());
//            return r.finish(callback, e);
//        }
//        return r.finish(callback);
//    }
}

