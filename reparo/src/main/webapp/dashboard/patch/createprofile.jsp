<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="createprofile" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Create/Update a Patch Profile
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        pageContext.setAttribute("hostMap", PatchingDao.getProfileHostsMapping());
		%>
        <div class="box-table"><div class="content-inner">
        
        <form method="POST" action="/reparo/patch/createpatchprofile"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Operation</b></td><td>
            <select id="action" name="action">
            <option value="-1">--select operation--</option>
            <option value="create">Create profile</option>
            <option value="update">Update profile</option>
            </select>
            </td></tr>   
        <tr valign=top><td><b>Input Source</b></td><td>
            <select id="source" name="source">
            <option value="cmsquery">CMS</option>
            <option value="hostlist">List of fqdns</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>Allowed Users</b></td><td>
            <input id="accesslist" type="text" name="accesslist" class="input-xlarge" placeholder="DL-eBay-c3-cre-paf,DL-eBay-Cloud-Remediation" required>
        	    </td></tr>
        <tr valign=top><td><b>Hosts or CMS Query </b>
        <a rel="popover"  data-content="Accepts CMS query OR hosts that are new-line/comma/space separated"><i class="icon-question-sign"></i></a>
        </td><td>
            <textarea id="hosts" name="hosts" class="span10" rows="15" placeholder="ApplicationService[@resourceId=&quot;mypatchtest-app:ENVjfmuiwpvfj82516&quot;].serviceInstances.runsOn{@label} &#10;&#10; OR &#10;&#10; lvs1b02c-bq21.stratus.phx.ebay.com,chd9b02c-bb21.stratus.phx.ebay.com" style="width: 500px;"></textarea>
            </td></tr>
        </table>
        
        <div style="display:none;" id="createconditional">
  		<br/><b>Profile &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
  		<input id="pname" type="text" name="pname" value="" placeholder="Enter profile name">
  		</div>
  		
  		<div style="display:none;" id="updateconditional">
        <table border=0 cellpadding=2 cellspacing=2>
  		<tr valign=top><td><b>Profile &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b></td><td>
        		<select id="pid" name="pid" onChange="populateHosts(this);">
        		<option value="-1">--select profile id--</option>
        		<% List<Entity> profileList = PatchingDao.getGenericProfiles();
        		for (Entity er: profileList) { %>
            		<option value="<%=er.get("profileid")%>"><%=er.get("profileid")%></option>
        		<% } %>
        		</select>
        		</td></tr>
        	</table>
        	</div>

        <br/><br/>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
        
        <% if (result != null) {
	        int status = it.getStatus().getStatusCode();
			if(status == 200){ %>
					<br>
					<h4><%=it.getStatus().getMessage() %></h4>
			<% } %>
		<% } %>

    </div>
</div>

<script type="text/javascript">
	$('#action').on('change', function () {
		if (this.value == 'create') {
		    	$("#createconditional").show();
		    	var hosts = document.getElementById('hosts');
		    	hosts.value = '';
		} else {
	    		$("#createconditional").hide();
		}
	});
	
	$('#action').on('change', function () {
		if (this.value == 'update') {
		    $("#updateconditional").show();
		} else {
		    $("#updateconditional").hide();
		}
	});
	
	//function to populate hosts based on the run_id selected
	function populateHosts(selectObj){
		var optionSelected = selectObj.options[selectObj.selectedIndex].value;
		var hosts = document.getElementById('hosts');
		if (optionSelected == "-1"){
			hosts.value = '';
			return;
		}
		<%HashMap<String, String> hostmap = (HashMap<String,String>)pageContext.getAttribute("hostMap"); 
		for (Map.Entry<String,String> entry : hostmap.entrySet()){
			String id = entry.getKey(); %>
			if (optionSelected == "<%=id%>"){
				<%String hostlist = hostmap.get(id); %>
				hosts.value = '<%=hostlist%>';
		    }
	    <% } %>
	}
	
	function validateForm() {
		if($('#accesslist').val() == '') {
			alert('Please enter the allowed users.');
			return false;
		}		
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>