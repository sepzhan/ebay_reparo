<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.helpers.ServiceHealth" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="apps" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062665,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    <b>No application services found/indexed.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    String ftype = null;
    boolean filter = false;
    if (!StringUtils.isBlank(it.getFilter())) {
        filter = true;
        ftype = it.getFilter();
    }
    %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
        <td style="text-align:center"><b>Applications</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=metaData.get("totalcount")%></h4></div></td>


    <% if (metaData.getChildren("managedBy") != null) { 
        for (Entity managedByEntity : metaData.getChildren("managedBy")) {
    %>
            <td style="text-align:center"><b><%=managedByEntity.get("name")%></b><br/><div class="btn btn-small" onclick="filterContent('managedby:=<%=managedByEntity.get("name")%>');"><h4><%=managedByEntity.get("count")%></h4></div></td>
    <%
        }
    }
    %>
    
    
    
        <td style="text-align:center"><b>CMPaaS Deploy</b><br/><div class="btn btn-small btn-info" onclick="filterContent('manifest:=true');"><h4><%=metaData.get("cmpaas")%></h4></div></td>
    </tr><tr>
        <td style="text-align:center"><b>Production</b><br/><div class="btn btn-small" onclick="filterContent('classOfService:=Production');"><h4><%=metaData.get("production")%></h4></div></td>
        <td style="text-align:center"><b>Pre-Production</b><br/><div class="btn btn-small" onclick="filterContent('classOfService:=&quot;Pre-Production&quot;');"><h4><%=metaData.get("pre-prod")%></h4></div></td>
        <td style="text-align:center"><b>QA</b><br/><div class="btn btn-small" onclick="filterContent('classOfService:=QA');"><h4><%=metaData.get("qa")%></h4></div></td>
        <td style="text-align:center"><b>Infrastructure</b><br/><div class="btn btn-small" onclick="filterContent('classOfService:=Infrastructure');"><h4><%=metaData.get("infrastructure")%></h4></div></td>
        <td style="text-align:center"><b>Sandbox</b><br/><div class="btn btn-small" onclick="filterContent('classOfService:=Sandbox');"><h4><%=metaData.get("sandbox")%></h4></div></td>
    </tr></tbody></table>
<% if (filter) { %>
    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>App</th><th width="5%">Health</th>
    <th>COS</th><th>Status</th><th>ManagedBy</th><th>Nugget</th>
    <th>Arch</th><th>Deployer</th><th>LastDeploy</th>
    <th>Instances</th></tr></thead>
    <tbody>
    <% 
    StateServer stateServer = StateServer.getInstance();
    for (Entity entity : result.getResult()) { 
        String hstatus = entity.get(StateConstants.HEALTHSTATUS);
        String appsvcId = entity.get(StateConstants.APPSERVICE_ID);
        String health = "<a href='/reparo/applicationServices/health/"+appsvcId+"'>";
        if (StringUtils.isBlank(hstatus) || ServiceHealth.HEALTHY.equals(hstatus)) {
            hstatus = "Healthy";
            health += "<i class='icon-heart'></i> <span class='alert-success'>";
        } else if("Sunset".equals(hstatus)) {
            health += "<i class='icon-remove'></i> <span style='background:#faa732'>";
        } else if (hstatus.startsWith(ServiceHealth.DOWN_MULTIMANIFEST)) {
            health += "<i class='icon-share'></i> <span style='color:#c09853;background:#fcf8e3'>";
        } else {
            health += "<i class='icon-warning-sign'></i> <span class='alert-error'>";
        }
        health += hstatus + "</span></a>";

        boolean hide = false;
        if (filter && (appsvcId == null)) {
            hide = true;
        }

        String capppath;
        if (entity.contains(StateConstants.APPSERVICE_ID)) {
            capppath = entity.get(StateConstants.APPSERVICE_ID);
        } else {
            capppath = URLEncoder.encode(entity.getName(), "UTF-8");
        }
    %>
        <tr valign=top <%=(hide ? "style=\"display:none\"" : "")%>><td nowrap>
            <a href="/reparo/applicationServices/details/<%=entity.get(StateConstants.APPSERVICE_ID)%>"><%=ServletUtils.formatString(entity.getName(), 24, true)%></a>
        </td>
        <td nowrap><%=health%></td>
        <td><%=entity.get(StateConstants.CLASS_OF_SERVICE)%></td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.STATUS))%></td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.MANAGEDBY))%></td>
        <td><%=ServletUtils.formatString(entity.get(StateConstants.NUGGET), 20, true)%></td>
        <td><%=entity.get(StateConstants.ARCHITECTURE)%></td>
        <td>
        <% if ("true".equals(entity.get(StateConstants.MANIFEST))) { %>
            <a target="_blank" href="<%=StateServer.getInstance().getCMPAASLink(capppath, entity.get(StateConstants.ENVIRONMENT_ID))%>">CMPaaS</a>
        <% } %>
        </td>
        <td style="text-align:right">
            <% if ("true".equals(entity.get(StateConstants.MANIFEST))) { %>
                <%=entity.get(StateConstants.LASTDEPLOY)%>
            <% } %>
        </td>
        <td style="text-align:right"><a href="/reparo/serviceInstances/<%=entity.get(StateConstants.APPSERVICE_ID)%>"><%=entity.get("size")%></a></td></tr>
    <% } %>
    </tbody></table>
    <% } else { %>
    <div class="selectFilter">
        <p class="info"> Select a filter above to display the results</p>
    </div>
 	<% } %>
    <small>* QA Applications are targeted for sunset if they have 
    r1 architecture and have had no deploys for 180 days.</small>
<% } %>
</div>
<script type="text/javascript">
function filterContent(value) {
	if (value.indexOf("all") >=0 ) {
		window.location.href = "/reparo/applicationServices?filter=all";
	} else {
		window.location.href = "/reparo/applicationServices?filter="+value;    		
	}	
}
$("#dTable").tablesorter();
</script>
<%@include file="../apifooter.jsp"%>
