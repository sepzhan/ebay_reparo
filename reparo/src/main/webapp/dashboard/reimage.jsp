<%@page import="java.util.List" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobConstants" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.LOG" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity asset = result.getSingle();
    Entity server = asset.getSingleChild("phy_server");
    boolean pingStatus = false;
    String serverType = "";
	if ("esxserver".equals(server.get(StateConstants.TYPE))) {
        serverType = StateConstants.OSPROFILE_TYPE_HYPERVISOR;
    } else if ("VM".equalsIgnoreCase(server.get(StateConstants.TYPE))) {
        serverType = StateConstants.OSPROFILE_TYPE_VM;
        pingStatus = NetworkUtil.ping(server.get("asset_node_server_ip"));
    } else {
        serverType = StateConstants.OSPROFILE_TYPE_BAREMETAL;  
        pingStatus = NetworkUtil.ping(asset.get(StateConstants.LOMIP));
    }
%>
    <br style="clear:both"/>
    
    <form method="POST" action="/reparo/servers/reimageserver/<%=server.get("fqdn")%>?rackid=<%=asset.get("rackid")%>&assetid=<%=asset.getName()%>">

    <% if ("VM".equalsIgnoreCase(server.get(StateConstants.TYPE)) && 
            (!"SACHECK".equalsIgnoreCase(server.get(StateConstants.ADMINSTATUS)) || !"Healthy".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)))) {
    	if (!pingStatus) {
     	%>
       		<div class="box-header alert-error">
                ESX Ping failed. Make sure ESX is reachable for reimage to be available.
        	</div>
    	<% } else { %> 
    		<div class="box-header alert-error">
                Asset has to be "Healthy" and VM has to be in "SACHECK" to reimage
        	</div>
       <% } %> 
     <% } else if ("esxserver".equalsIgnoreCase(server.get(StateConstants.TYPE))){ %>   
  	    <div class="box-header alert-error">
             Reimage is not supported for hypervisor. Currently we support only Baremetal and vm.
        </div>
     <% } else if (!pingStatus) { %>
     	<div class="box-header alert-error">
            LOM has to be "pingable" to reimage the bare metal and it appears to be down
        </div>
     <% } else if (StateConstants.OSPROFILE_TYPE_BAREMETAL.equalsIgnoreCase(serverType) && 
         (!"SACHECK".equalsIgnoreCase(server.get(StateConstants.ADMINSTATUS)) || 
          !"Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)))) { %>   
     	<div class="box-header alert-error">
            Asset has to be in "Maintenance" or node server should be in SACHECK to reimage
        </div>
     <% } %> 
    <h3>Re-image Server</h3><br/>
    <table border=0 cellpadding="2" cellspacing="2">
    <tr><td nowrap><b>FQDN	</b></td><td><span id="appfqdn"><%=server.get("fqdn")%></span></td></tr>
    <tr><td nowrap><b>IP	</b></td><td><span ><%=server.get("ipaddress")%></span><input name="appip" type="hidden" value="<%=server.get("ipaddress")%>" /></td></tr>
    <tr><td nowrap><b>Current Image:	</b></td><td><span id="currentImg"><%=server.get("oscomputeprofile")%> - <%=server.get("oscomputeversion")%></span></td>
    <tr><td nowrap><b>New Image Profile Name</b></td>
    <td><select name="profileName" id="profileName" size="10" style="width:400px;">
    <%
        List<Entity> osProfiles = server.getChildren("osprofiles");
    	
    	boolean profileExistsInList = false;
    	boolean showBlessed = false;
    	boolean blessedExist = false;
    	int blessedCount = 0;
    	int count = 0;
        if (osProfiles != null && osProfiles.size() > 0) {
            //loop through the profiles and find if the current profile exists in the list of osprofiles. Also check if the blessed os profile exists or not
            for (Entity osProfile : osProfiles) {              
                if (server.get("oscomputeprofile")!= null && osProfile.get("_name") != null && server.get("oscomputeprofile").equalsIgnoreCase(osProfile.get("_name"))) {
                    if (server.get("oscomputeversion").equalsIgnoreCase(osProfile.get("version"))) {
                        profileExistsInList = true;
                    }  
                    blessedCount = count;
                    blessedExist = true;
                }
                count ++;
            }
            
            //Now loop through each profile and populate the select box
            int profileSkip = 0;
            for (Entity osProfile : osProfiles) {
                if (StringUtils.isNotBlank(serverType) && serverType.equalsIgnoreCase(osProfile.get("profile_type"))) {
                    //If the profile doesnt exist in the list, show it first as current
                    if (!profileExistsInList) {
                        profileExistsInList = true;
                        if (blessedExist) { 
                   %> 
    					<option value="<%=server.get("oscomputeprofile")%> <%=server.get("oscomputeversion")%>"><%=server.get("oscomputeprofile")%> - <%=server.get("oscomputeversion")%> (Current)</option>
    					<% } else { %>
    						<option value="<%=server.get("oscomputeprofile")%> <%=server.get("oscomputeversion")%>" selected="selected"><%=server.get("oscomputeprofile")%> - <%=server.get("oscomputeversion")%> (Current)</option>
    					<% } %>
    				<% } %>
    				<% if (blessedExist && !showBlessed) { 
    				    showBlessed = true;
    				%>
    					<option value="<%=osProfiles.get(blessedCount).get("_name")%> <%=osProfiles.get(blessedCount).get("version")%>" selected="selected"><%=osProfiles.get(blessedCount).get("_name")%> - <%=osProfiles.get(blessedCount).get("version")%> (Blessed)</option>
    				<% } %>
    				
    				<% if (blessedExist && profileSkip == blessedCount) { 
    				    profileSkip ++;
						continue;
    				} %>
    				
    			    <option value="<%=osProfile.get("_name")%> <%=osProfile.get("version")%>"><%=osProfile.get("_name")%> - <%=osProfile.get("version")%></option>
    			<% } %>
     		<% profileSkip ++; 
     		} %>
     <% } %>
    </select></td>
    <% if (!("VM".equalsIgnoreCase(server.get(StateConstants.TYPE))) && !("esxserver".equals(server.get(StateConstants.TYPE)))) {%>   
     <tr><td nowrap><b>Raid Options</b></td><td>
            <select id="raidoption" class="span6" name="raidoption">
            	<option value="">no change</option>
            	<option value="raid0">raid0</option>
            	<option value="raid1">raid1</option>
            	<option value="raid5">raid5</option>
            	<option value="raid10" selected="selected">raid10</option>
            </select>
     </td></tr>
     <% } %>
     <% if (((StateConstants.OSPROFILE_TYPE_BAREMETAL.equalsIgnoreCase(serverType) && 
            ("Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)) || 
             "SACHECK".equalsIgnoreCase(server.get(StateConstants.ADMINSTATUS)))) 
     	|| (StateConstants.OSPROFILE_TYPE_VM.equalsIgnoreCase(serverType) && 
            "SACHECK".equalsIgnoreCase(server.get(StateConstants.ADMINSTATUS)) && 
            "Healthy".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)))) &&
        (pingStatus)){%>
     	
    		<tr><td></td><td><input class="btn btn-primary" type="submit" value="Confirm Re-image"></td></tr>
    <% } %>
    </table>
    </form>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
