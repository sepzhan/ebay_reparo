<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="java.net.URLEncoder,java.net.URLDecoder" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%
if (pageContext.getAttribute("app") != null) {
    Entity capp = (Entity)pageContext.getAttribute("app");
    Entity appHealth = (Entity)pageContext.getAttribute("health");
    String sunsetreason = "User initiated";
    if (appHealth != null) {
        if (appHealth.contains("sunsetReason")) {
            sunsetreason = appHealth.get("sunsetReason"); 
        }               
    }
    String cappid = (String)pageContext.getAttribute("appid");
    if (StringUtils.isBlank(cappid)) {
        cappid = "app1";
    }
    String capppath;
    if (capp.contains(StateConstants.APPSERVICE_ID)) {
        capppath = capp.get(StateConstants.APPSERVICE_ID);
    } else {
        capppath = URLEncoder.encode(capp.getName(), "UTF-8");
    }
%>
        <div class="navcog">
        <ul class="nav nav-list">
        <li class="dropdown" id="DD<%=cappid%>">
        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#DD<%=cappid%>"><i class="icon-cog"></i> <b class="caret"></b></a>
        <ul class="dropdown-menu">
            <li><a target="_blank" href="<%=StateServer.getInstance().getCMPAASLink(capppath, capp.get(StateConstants.ENVIRONMENT_ID))%>">CMPaaS</a></li>
            <% if (!StringUtils.isBlank(capp.get(StateConstants.ODB_ID))) { %>
                <li><a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=capp.get(StateConstants.ODB_ID)%>">CMS Browser</a></li>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) &&
                (StateConstants.MANAGEDBY_PaaS.equals(capp.get(StateConstants.MANAGEDBY)) || StateConstants.MANAGEDBY_Reparo.equals(capp.get(StateConstants.MANAGEDBY)))) { %>
                <li><a data-toggle="modal" href="#decomapp" onclick="return confirm('Remove the application service and all service instances associated with this application?');" href="/reparo/applicationServices/decommission/<%=capppath%>">Decommission Pool</a></li>
                <li><a href="/reparo/applicationServices/flexupview/<%=capppath%>">Flexup Pool</a></li>
            <% } %>
            <li><a href="/reparo/applicationServices/health/<%=capppath%>">Health &amp; Topology</a></li>
            <li><a href="/reparo/jobs/<%=capppath%>">Jobs</a></li>
            <% if (!StringUtils.isBlank(capp.get(StateConstants.ODB_ID))) { %>
                <li><a target=_blank href="<%=PaasContext.getProperty("odb.rest.uri")%>/search.do?query=<%=capp.get(StateConstants.ODB_ID)%>">ODB Browser</a></li>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) && 
                (StateConstants.MANAGEDBY_PaaS.equals(capp.get(StateConstants.MANAGEDBY)) || StateConstants.MANAGEDBY_Reparo.equals(capp.get(StateConstants.MANAGEDBY))) &&
                (appHealth != null) &&
                ("QA".equalsIgnoreCase(capp.get(StateConstants.CLASS_OF_SERVICE)) || 
                 "Infrastructure".equalsIgnoreCase(capp.get(StateConstants.CLASS_OF_SERVICE)) || 
                 "Sandbox".equalsIgnoreCase(capp.get(StateConstants.CLASS_OF_SERVICE)))) { %>
            	 <li><a href="#" onClick="markSunset()">Sunset (Decommission) App</a></li>
            <% } else { %>
            	 <li class="disabled">Sunset App</li>
            <% } %>	 
        </ul></li></ul></div>

        <div class="modal fade hide" id="decomapp">
	        <div class="modal-header">
	        <a class="close" data-dismiss="modal">&times;</a>
	        <h3>Delete Compute</h3>
	        </div>       
	        <form id="fm-form" method="GET" action="/reparo/applicationServices/decommission/<%=capppath%>">
	        <div class="modal-body">       
	        <label>
	       		<b>Reason</b><br/>
	        	<input id="reason" type="text" class="input-xxlarge" name="reason" value="" required>
	        </label>   
	        </div>
	        <div class="modal-footer">
	        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
	        <input class="btn btn-primary" type="submit" value="Decom App">
	        </div>
	        </form>
        </div>
	        
        <script type="text/javascript">
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
        
        function markSunset() {
            SS.call("applicationServices/sunset?output=json",
            {   
        		'serviceid': '<%=URLDecoder.decode(capppath, "UTF-8")%>',
                'reason': '<%= sunsetreason %>'
            },
            updateCB);
        }
    </script>
<% } %>
